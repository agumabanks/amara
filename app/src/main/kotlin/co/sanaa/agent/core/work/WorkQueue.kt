package co.sanaa.agent.core.work

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Room-style persistent priority work queue backed by SQLite.
 * 
 * Rules:
 * - Dedupe on dedupeKey (re-propose refreshes value, never duplicates)
 * - Per-domain cap: 25 items, plus at most five reserved trusted customer replies
 * - Default TTL: 48h if no deadline
 * - Stale work is worse than no work
 */
class WorkQueue(private val context: Context) : SQLiteOpenHelper(context, "amara_work_queue.db", null, 1), java.io.Closeable {

    private val evaluation = co.sanaa.agent.core.EvaluationJournal(context)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS work_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                dedupe_key TEXT NOT NULL UNIQUE,
                domain TEXT NOT NULL,
                kind TEXT NOT NULL,
                payload TEXT DEFAULT '{}',
                base_value_kes REAL NOT NULL,
                deadline INTEGER,
                urgency_half_life_hours REAL NOT NULL,
                estimated_screen_seconds INTEGER NOT NULL,
                requires TEXT DEFAULT '',
                risk_tier TEXT DEFAULT 'LOW',
                created_at INTEGER NOT NULL,
                attempt INTEGER DEFAULT 0,
                status TEXT DEFAULT 'PENDING',
                in_flight_until INTEGER,
                not_before INTEGER DEFAULT 0
            )
        """)
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_work_status ON work_items(status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_work_dedupe ON work_items(dedupe_key)")
        DailyPostingStore.createTables(db)
        InboundAdmissionBacklog.createTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        // Additive tables keep v1 readable by the existing APK if a rollback is needed.
        if(!db.isReadOnly) {
            DailyPostingStore.createTables(db)
            InboundAdmissionBacklog.createTables(db)
        }
    }

    fun boundPayload(key: String): org.json.JSONObject? = readableDatabase.rawQuery(
        "SELECT payload FROM work_items WHERE dedupe_key=?", arrayOf(key),
    ).use { if(it.moveToFirst()) org.json.JSONObject(it.getString(0)) else null }

    /** Read-only latest batch key/status per saved destination, including completed jobs. */
    fun groupPromotionRequestDetails(): Map<String, Pair<String,String>> = readableDatabase.rawQuery(
        "SELECT dedupe_key,status,payload FROM work_items WHERE kind='WA_BROADCAST' ORDER BY created_at DESC,id DESC", null
    ).use { rows -> buildMap {
        while(rows.moveToNext()) {
            val payload=runCatching { org.json.JSONObject(rows.getString(2)) }.getOrNull() ?: continue
            val id=payload.optString("group_id")
            if(id.isNotBlank() && payload.optBoolean("owner_group_batch") && !containsKey(id))
                put(id, rows.getString(0) to rows.getString(1))
        }
    } }

    fun groupPromotionRequests(): Map<String,String> = groupPromotionRequestDetails().mapValues { it.value.second }

    /** Owner admission has separately checked the exact no-dispatch receipt and absent effect. */
    internal fun retryUnsentOwnerGroup(key:String,groupId:String,at:Long):Boolean {
        val raw=readableDatabase.rawQuery("SELECT payload FROM work_items WHERE dedupe_key=? AND kind='WA_BROADCAST' AND status='COMPLETED'",
            arrayOf(key)).use { if(it.moveToFirst())it.getString(0) else null } ?: return false
        val payload=org.json.JSONObject(raw)
        if(!key.startsWith("owner-group-batch:") || payload.optString("group_id")!=groupId ||
            !payload.optBoolean("owner_group_batch") || !payload.optBoolean("owner_command"))return false
        return writableDatabase.compileStatement("UPDATE work_items SET status='PENDING',not_before=?,attempt=attempt+1,in_flight_until=NULL WHERE dedupe_key=? AND kind='WA_BROADCAST' AND domain='WHATSAPP' AND status='COMPLETED' AND payload=? AND (SELECT COUNT(*) FROM work_items WHERE domain='WHATSAPP' AND status='PENDING')<25").use {
            it.bindLong(1,at);it.bindString(2,key);it.bindString(3,raw);it.executeUpdateDelete()==1
        }
    }

    /** First verified execution binds a reply to its shop permanently. */
    fun bindInboundScope(key:String,scope:String):Boolean {
        if(key.isBlank() || scope.isBlank())return false
        val db=writableDatabase
        db.beginTransaction()
        try {
            val raw=db.rawQuery("SELECT payload FROM work_items WHERE dedupe_key=? AND kind='WA_REPLY_INBOUND'",arrayOf(key))
                .use { if(it.moveToFirst())it.getString(0) else null } ?: return false
            val payload=org.json.JSONObject(raw)
            if(!payload.optBoolean("inbound"))return false
            val existing=payload.optString("shop_scope")
            if(existing.isNotBlank() && existing!=scope)return false
            payload.put("shop_scope",scope)
            val changed=db.compileStatement("UPDATE work_items SET payload=? WHERE dedupe_key=? AND payload=?").use {
                it.bindString(1,payload.toString());it.bindString(2,key);it.bindString(3,raw);it.executeUpdateDelete()==1 }
            if(changed)db.setTransactionSuccessful()
            return changed
        } finally { db.endTransaction() }
    }

    fun sourceHealthBlockers(): List<String> = context.getSharedPreferences("work_source_health",Context.MODE_PRIVATE).all
        .filterKeys { it.startsWith("failure:") }.values.mapNotNull { raw ->
            runCatching { org.json.JSONObject(raw as String) }.getOrNull()?.let {
                "${it.optString("source")} discovery unavailable (${it.optString("error_class")}); last checked ${it.optLong("at")}. No successful discovery claimed."
            }
        }
    fun sourceFailed(source: String, error: Exception) {
        val data=org.json.JSONObject().put("source",source).put("error_class",error.javaClass.simpleName).put("at",System.currentTimeMillis())
        context.getSharedPreferences("work_source_health",Context.MODE_PRIVATE).edit().putString("failure:$source",data.toString()).commit()
        evaluation.record("work_source_failed",fields=data)
    }
    fun sourceRecovered(source: String) {
        val prefs=context.getSharedPreferences("work_source_health",Context.MODE_PRIVATE)
        if(prefs.contains("failure:$source")) {
            prefs.edit().remove("failure:$source").commit()
            evaluation.record("work_source_recovered",fields=org.json.JSONObject().put("source",source))
        }
    }

    /** Remove old-shop promotions from runnable work without deleting dispatch evidence. */
    @Synchronized
    fun quarantineOtherShopAds(scope: String): Int {
        require(scope.isNotBlank())
        val db = writableDatabase
        var count = 0
        db.beginTransaction()
        try {
            val rows = db.rawQuery("SELECT dedupe_key,payload FROM work_items WHERE status='PENDING' AND kind IN ('WA_BROADCAST','TIKTOK_POST_PUBLISH','TIKTOK_STORY_PUBLISH','YOUTUBE_SHORT_PUBLISH','INSTAGRAM_PUBLISH')", null).use { c ->
                buildList { while(c.moveToNext()) add(c.getString(0) to c.getString(1)) }
            }
            for ((key, raw) in rows) {
                val payload = org.json.JSONObject(raw)
                if (!ShopPlanning.conflicts(payload, scope)) continue
                payload.put("review_reason", "Shop changed; old-shop promotion quarantined. Inspect any existing receipt before reuse.")
                    .put("quarantined_for_scope", scope).put("review_at", System.currentTimeMillis())
                db.execSQL("UPDATE work_items SET status='NEEDS_REVIEW',payload=? WHERE dedupe_key=? AND status='PENDING'", arrayOf(payload.toString(),key))
                count++
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        if (count > 0) evaluation.record("shop_ads_quarantined", fields = org.json.JSONObject().put("count",count).put("active_scope",scope))
        return count
    }

    /**
     * Add a work item to the queue.
     * Returns: DEDUPED if already exists (value refreshed), ACCEPTED if new, REJECTED_CAP if domain full.
     */
    enum class OfferResult { DEDUPED, ACCEPTED, REJECTED_CAP, DEFERRED_CAP }

    fun hasReadyCustomerOrPost(now: Long = System.currentTimeMillis(),
        kindAllowed: (WorkKind) -> Boolean = { true }): Boolean = readableDatabase.rawQuery(
        "SELECT DISTINCT kind FROM work_items WHERE status='PENDING' AND kind IN ('WA_REPLY_INBOUND','WA_FOLLOWUP','TIKTOK_POST_PUBLISH','YOUTUBE_SHORT_PUBLISH','WA_BROADCAST') AND not_before<=? AND (deadline IS NULL OR deadline>=?)",
        arrayOf(now.toString(),now.toString()),
    ).use { cursor ->
        var ready = false
        val held = co.sanaa.agent.actions.WhatsAppSessionGuard.held(context)
        while (cursor.moveToNext()) {
            val kind = WorkKind.valueOf(cursor.getString(0))
            if ((!held || kind !in regularWhatsAppKinds) && kindAllowed(kind)) ready = true
        }
        ready
    }

    /** A closed scheduled item is an audit tombstone and must never be replayed. */
    fun isOwnerClosed(dedupeKey: String): Boolean = readableDatabase.rawQuery(
        "SELECT status FROM work_items WHERE dedupe_key = ?", arrayOf(dedupeKey),
    ).use { cursor -> cursor.moveToFirst() && cursor.getString(0) == "OWNER_CLOSED" }

    @Synchronized
    fun isSettledTikTokOpportunity(key: String): Boolean = key.startsWith("tiktok-due-") &&
        readableDatabase.rawQuery("SELECT 1 FROM work_items WHERE dedupe_key=? AND kind='TIKTOK_POST_PUBLISH' AND status IN ('COMPLETED','OWNER_CLOSED')", arrayOf(key))
            .use { it.moveToFirst() }

    /** Let the schedule move past an interrupted preparation whose key has no effect receipt.
     * Leave the original review row in place so it cannot run again. */
    @Synchronized
    internal fun canAdvancePastTikTokHandoff(key: String, hasEffect: (String) -> Boolean): Boolean {
        if (!key.startsWith("tiktok-due-")) return false
        val interrupted = readableDatabase.rawQuery(
            "SELECT payload FROM work_items WHERE dedupe_key=? AND kind='TIKTOK_POST_PUBLISH' AND status='NEEDS_REVIEW'",
            arrayOf(key),
        ).use { rows ->
            rows.moveToFirst() && runCatching {
                val payload = org.json.JSONObject(rows.getString(0))
                payload.optString("review_reason") == IncomingReplyCheckpoint.REVIEW_REASON ||
                    payload.optString("quarantined_for_scope").isNotBlank()
            }.getOrDefault(false)
        }
        return interrupted && !hasEffect(key)
    }

    /** An expired fixed interval opportunity is never catch-up debt. Keep its row
     * and bound payload for review. A live claim or unconfirmed dispatch requires
     * its existing recovery path. */
    @Synchronized
    internal fun expireFixedTikTokOpportunity(
        key: String,
        intervalMinutes: Long,
        now: Long,
        hasUnconfirmedDispatch: (String) -> Boolean,
    ): Boolean {
        val expiresAt = TikTokCadence.fixedOpportunityExpiresAt(key, intervalMinutes) ?: return false
        if (now < expiresAt || hasUnconfirmedDispatch(key)) return false
        val state = readableDatabase.rawQuery(
            "SELECT kind,status,payload,in_flight_until FROM work_items WHERE dedupe_key=?",
            arrayOf(key),
        ).use { rows ->
            if (!rows.moveToFirst()) return true
            if (rows.getString(0) != WorkKind.TIKTOK_POST_PUBLISH.name) return false
            val status = rows.getString(1)
            if (status == "NEEDS_REVIEW") return true
            if (status != "PENDING" && (status != "IN_FLIGHT" || rows.isNull(3) || rows.getLong(3) >= now))
                return false
            status to rows.getString(2)
        }
        val payload = runCatching { org.json.JSONObject(state.second) }.getOrNull() ?: return false
        payload.put("review_reason", "Fixed TikTok opportunity expired after four posting intervals; no unconfirmed dispatch found")
            .put("review_at", now)
        val retired = writableDatabase.compileStatement(
            "UPDATE work_items SET status='NEEDS_REVIEW',payload=?,in_flight_until=NULL WHERE dedupe_key=? AND status=? AND (in_flight_until IS NULL OR in_flight_until<?)",
        ).use {
            it.bindString(1, payload.toString())
            it.bindString(2, key)
            it.bindString(3, state.first)
            it.bindLong(4, now)
            it.executeUpdateDelete() == 1
        }
        if (retired) evaluation.record("tiktok_fixed_opportunity_expired", key, org.json.JSONObject()
            .put("expired_at", expiresAt).put("prior_status", state.first).put("new_dispatch_attempted", false))
        return retired
    }

    /** A settled occurrence remains immutable. This only authorizes a separate
     * read-only schedule check; the executor still requires original receipts. */
    enum class SettledGroupSchedule { COMPLETED, OWNER_CLOSED, UNCLAIMED_CANCELLATION }

    fun settledGroupSchedule(key: String, groupId: String, target: String): Boolean =
        groupScheduleDisposition(key, groupId, target) != null

    @Synchronized
    fun groupScheduleDisposition(key: String, groupId: String, target: String): SettledGroupSchedule? =
        readableDatabase.rawQuery("SELECT status,payload,attempt FROM work_items WHERE dedupe_key=? AND kind='WA_BROADCAST'",
            arrayOf(key)).use { rows ->
            if(!rows.moveToFirst()) return@use null
            val payload=org.json.JSONObject(rows.getString(1))
            if(payload.optString("group_id")!=groupId || payload.optString("group_target")!=target ||
                payload.optBoolean("read_only") || payload.optBoolean("recovery_check")) return@use null
            when {
                rows.getString(0) == "COMPLETED" -> SettledGroupSchedule.COMPLETED
                rows.getString(0) != "OWNER_CLOSED" ||
                    payload.optString("owner_disposition") != "cancelled_before_claim" -> null
                rows.getInt(2) == 0 -> SettledGroupSchedule.UNCLAIMED_CANCELLATION
                else -> SettledGroupSchedule.OWNER_CLOSED
            }
        }

    /** Notifications may repeat the whole conversation. A receipt by itself does
     * not prove admission, especially after interruption between the two writes. */
    @Synchronized
    internal fun retainsInbound(key: String): Boolean {
        val db = readableDatabase
        return db.rawQuery("SELECT 1 FROM work_items WHERE dedupe_key=? AND kind='WA_REPLY_INBOUND'",
            arrayOf(key)).use { it.moveToFirst() } || InboundAdmissionBacklog.contains(db, key)
    }

    @Synchronized
    fun offer(item: WorkItem): OfferResult {
        val db = writableDatabase
        // A replay must not compact newer work before its own tombstone is checked.
        val alreadyKnown = db.rawQuery("SELECT 1 FROM work_items WHERE dedupe_key = ?", arrayOf(item.dedupeKey))
            .use { it.moveToFirst() }
        if (alreadyKnown) return OfferResult.DEDUPED
        if (InboundAdmissionBacklog.contains(db, item.dedupeKey)) return OfferResult.DEFERRED_CAP
        if (item.kind == WorkKind.WA_REPLY_INBOUND && item.payload.optBoolean("inbound") &&
            (item.payload.optBoolean("trusted_whatsapp_notification") || item.payload.optBoolean("verified_origin_screen"))) {
            co.sanaa.agent.core.WhatsAppIntakeStore(context).use { it.retainWorkReference(item) }
        }
        val publication = runCatching { PublicationObservation.fields(item) }.getOrNull()
        evaluation.record("offered", item.dedupeKey, org.json.JSONObject().put("kind", item.kind.name)
            .put("publication",publication)
            .put("observed_at", item.payload.optLong("inbound_observed_at"))
            .put("eligible_at", item.payload.optLong("owner_takeover_at")))

        // Periodic sources describe the latest opportunity, not a debt that must be
        // replayed once for every missed time bucket. Keep at most one pending item
        // for these kinds so an idle/owner-active phone cannot later burst-post or
        // spend hours executing stale observations.
        if (item.kind == WorkKind.YOUTUBE_SHORT_PUBLISH && untouchedOriginalShort(item.dedupeKey,item.payload,item.attempt)) {
            // Interval catalogue proposals are opportunities, not a debt of uploads.
            // Exact untouched payload only: exports, daily slots, owner requests,
            // prepared media and attempts keep their existing receipt keys.
            val obsolete=mutableListOf<String>()
            db.rawQuery("SELECT dedupe_key,payload,attempt FROM work_items WHERE status='PENDING' AND kind='YOUTUBE_SHORT_PUBLISH'",null).use { c ->
                while(c.moveToNext()) {
                    val payload=org.json.JSONObject(c.getString(1))
                    if(untouchedOriginalShort(c.getString(0),payload,c.getInt(2)) &&
                        payload.optString("youtube_channel").equals(item.payload.optString("youtube_channel"),true) &&
                        payload.optString("shop_scope")==item.payload.optString("shop_scope")) obsolete.add(c.getString(0))
                }
            }
            obsolete.forEach { key -> db.execSQL("UPDATE work_items SET status='COMPLETED' WHERE dedupe_key=? AND status='PENDING' AND attempt=0",arrayOf(key)) }
            if(obsolete.isNotEmpty()) evaluation.record("original_shorts_backlog_superseded",fields=org.json.JSONObject()
                .put("count",obsolete.size).put("dispatch_attempted",false).put("delivery_claimed",false))
        }
        if (item.kind in setOf(WorkKind.TIKTOK_COMMENT_REPLY, WorkKind.MARKET_ANALYSIS)) {
            // Retention only: a manual social check receives no owner_command
            // override of thermal, hours, circuit breakers or dispatch policy.
            fun family(payload: org.json.JSONObject): String? = if (payload.optBoolean("owner_command") ||
                payload.optBoolean("owner_canary") ||
                (item.kind==WorkKind.TIKTOK_COMMENT_REPLY && payload.optBoolean("manual_social_check"))) null else when(item.kind) {
                WorkKind.TIKTOK_COMMENT_REPLY -> if(payload.optString("notification_id").isNotBlank() || payload.optString("community_post").isNotBlank()) null else "routine"
                else -> if(payload.optBoolean("manager_orders")) "manager_orders" else "market_review"
            }
            val bucket=family(item.payload)
            if(bucket!=null) {
                val ids=mutableListOf<Long>()
                db.rawQuery("SELECT id,payload FROM work_items WHERE status='PENDING' AND kind=? AND dedupe_key!=?",arrayOf(item.kind.name,item.dedupeKey)).use { c ->
                    while(c.moveToNext()) if(family(org.json.JSONObject(c.getString(1)))==bucket) ids.add(c.getLong(0))
                }
                ids.forEach { db.delete("work_items","id=?",arrayOf(it.toString())) }
            }
        } else if (item.kind in SINGLE_PENDING_KINDS) {
            // Periodic buckets may replace only untouched periodic work. Owner
            // requests and prepared/retried posts retain their exact receipt key.
            val disposable = db.rawQuery(
                "SELECT id,payload,attempt FROM work_items WHERE status='PENDING' AND kind=? AND dedupe_key!=?",
                arrayOf(item.kind.name, item.dedupeKey),
            ).use { rows -> buildList {
                while (rows.moveToNext()) {
                    val payload = org.json.JSONObject(rows.getString(1))
                    fun scanFamily(p:org.json.JSONObject):String = when {
                        p.optString("unfinished_whatsapp_source").isNotBlank() -> "unfinished_whatsapp"
                        p.optBoolean("client_coverage_scan") -> "client_coverage"
                        else -> "other_health"
                    }
                    val sameFamily=item.kind!=WorkKind.INTERNAL_HEALTH_CHECK || scanFamily(payload)==scanFamily(item.payload)
                    if (sameFamily && !payload.optBoolean("owner_command") && !payload.optBoolean("owner_canary") &&
                        payload.optString("promote_campaign_id").isBlank() &&
                        payload.optString("listing_id").isBlank() && rows.getInt(2) == 0) add(rows.getLong(0))
                }
            } }
            disposable.forEach { db.delete("work_items", "id=?", arrayOf(it.toString())) }
        }
        // Distinct inbound messages are distinct obligations. A later question or
        // manager instruction is not evidence that an earlier one was answered.
        // Exact notification replays are handled by the durable key above.

        // Check for existing
        val existing = db.rawQuery("SELECT id, status FROM work_items WHERE dedupe_key = ?", arrayOf(item.dedupeKey))
        val exists = existing.moveToFirst()
        val existingStatus = if (exists) existing.getString(1) else null
        existing.close()

        if (exists) {
            // A completed bucket key is a short-lived tombstone. Keeping it
            // prevents periodic sources from rerunning on every heartbeat.
            if (existingStatus == "COMPLETED") return OfferResult.DEDUPED
            // Refresh value and update timestamp
            db.execSQL(
                "UPDATE work_items SET base_value_kes = ?, created_at = ? WHERE dedupe_key = ?",
                arrayOf(item.baseValueKes.toString(), System.currentTimeMillis().toString(), item.dedupeKey)
            )
            return OfferResult.DEDUPED
        }

        // Check domain cap
        val domainCount = db.rawQuery(
            "SELECT COUNT(*) FROM work_items WHERE domain = ? AND status = 'PENDING'",
            arrayOf(item.domain.name)
        )
        val count = if (domainCount.moveToFirst()) domainCount.getInt(0) else 0
        domainCount.close()

        if (count >= 25 && !reservedInboundCapacity(db, item, count)) {
            if (InboundAdmissionBacklog.eligible(item)) {
                InboundAdmissionBacklog.save(db, item)
                evaluation.record("inbound_admission_deferred", item.dedupeKey,
                    org.json.JSONObject().put("original_observed_at", item.payload.optLong("inbound_observed_at")))
                return OfferResult.DEFERRED_CAP
            }
            evaluation.record("rejected_capacity", item.dedupeKey)
            return OfferResult.REJECTED_CAP
        }

        // Insert new item
        db.execSQL(
            """INSERT INTO work_items 
               (dedupe_key, domain, kind, payload, base_value_kes, deadline, urgency_half_life_hours,
                estimated_screen_seconds, requires, risk_tier, created_at, attempt, not_before, status)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING')""",
            arrayOf(
                item.dedupeKey, item.domain.name, item.kind.name, item.payload.toString(),
                item.baseValueKes.toString(), item.deadline?.toString(), item.urgencyHalfLifeHours.toString(),
                item.estimatedScreenSeconds.toString(), item.requires.joinToString(","),
                item.riskTier.name, System.currentTimeMillis().toString(), item.attempt.toString(),
                maxOf(WhatsAppReplyTiming.preparationAt(item.payload),
                    if(item.kind==WorkKind.TIKTOK_COMMENT_REPLY) item.payload.optLong("community_not_before",0L) else 0L).toString()
            )
        )
        evaluation.record("accepted", item.dedupeKey)
        return OfferResult.ACCEPTED
    }

    /** Five bounded reply slots prevent deferred promotions from occupying every
     * admission slot. Existing inbound overflow stays FIFO; no work is evicted. */
    private fun reservedInboundCapacity(db: SQLiteDatabase, item: WorkItem, pending: Int): Boolean {
        if (!InboundAdmissionBacklog.eligible(item) || pending >= 30) return false
        // Manager digests use the same kind but must not consume customer reservations.
        val replies = db.rawQuery("""SELECT COUNT(*) FROM work_items WHERE domain='WHATSAPP' AND kind='WA_REPLY_INBOUND'
            AND status='PENDING' AND instr(payload,'"inbound":true')>0 AND instr(payload,'"manager_report":true')=0""", null)
            .use { it.moveToFirst(); it.getInt(0) }
        return replies < 5
    }

    /** Admission only for never-dispatched overflow. Existing review/closed rows
     * win, expired input stays visible for review, and no receipt is changed. */
    @Synchronized
    fun admitDeferredWhatsApp(now: Long = System.currentTimeMillis()): Int {
        val db = writableDatabase
        var admitted = 0
        db.beginTransaction()
        try {
            for ((key, item) in InboundAdmissionBacklog.waiting(db)) {
                val known = db.rawQuery("SELECT 1 FROM work_items WHERE dedupe_key=?", arrayOf(key)).use { it.moveToFirst() }
                if (known) { InboundAdmissionBacklog.remove(db, key); continue }
                if (item == null || !InboundAdmissionBacklog.eligible(item)) {
                    InboundAdmissionBacklog.hold(db, key, "Stored inbound data could not be validated; no reply queued")
                    continue
                }
                val originalAt = item.payload.optLong("inbound_message_at").takeIf { it > 0 } ?: item.createdAt
                if (item.createdAt < now - 48L * 3_600_000 || originalAt < now - 48L * 3_600_000 ||
                    (item.deadline != null && item.deadline < now)) {
                    InboundAdmissionBacklog.hold(db, key, "Incoming message is over 48 hours old or its deadline expired; review without assuming a fresh request")
                    continue
                }
                val pending = db.rawQuery("SELECT COUNT(*) FROM work_items WHERE domain='WHATSAPP' AND status='PENDING'", null).use { it.moveToFirst();it.getInt(0) }
                if (pending >= 25 && !reservedInboundCapacity(db, item, pending)) break
                InboundAdmissionBacklog.remove(db, key)
                check(offer(item) == OfferResult.ACCEPTED) { "Deferred inbound admission changed unexpectedly" }
                db.execSQL("UPDATE work_items SET created_at=? WHERE dedupe_key=?", arrayOf<Any>(item.createdAt, key))
                evaluation.record("inbound_admission_restored", key,
                    org.json.JSONObject().put("original_observed_at", item.payload.optLong("inbound_observed_at")))
                admitted++
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return admitted
    }

    /** Apply current owner hours to unclaimed work without clearing review holds or cooldowns. */
    @Synchronized
    fun refreshPendingChannelHours(whatsAppAlwaysOn: Boolean, tikTokAlwaysOn: Boolean): Int {
        val updates = mutableListOf<Pair<String, String>>()
        writableDatabase.rawQuery("SELECT dedupe_key,kind,payload FROM work_items WHERE status='PENDING' AND kind IN ('WA_REPLY_INBOUND','TIKTOK_POST_PUBLISH','TIKTOK_COMMENT_REPLY','TIKTOK_STORY_PUBLISH','TIKTOK_ANALYTICS_CHECK')", null).use { c ->
            while (c.moveToNext()) {
                val payload = runCatching { org.json.JSONObject(c.getString(2)) }.getOrNull() ?: continue
                if (payload.optBoolean("owner_command") || payload.optBoolean("owner_canary")) continue
                val allowed = if (c.getString(1) == "WA_REPLY_INBOUND") whatsAppAlwaysOn else tikTokAlwaysOn
                if (payload.optBoolean("owner_always_on", false) != allowed) {
                    payload.put("owner_always_on", allowed)
                    updates.add(c.getString(0) to payload.toString())
                }
            }
        }
        updates.forEach { (key, payload) ->
            writableDatabase.execSQL("UPDATE work_items SET payload=? WHERE dedupe_key=? AND status='PENDING'", arrayOf(payload, key))
        }
        return updates.size
    }

    /** Release only owner-requested TikTok work delayed by a repaired breaker. */
    @Synchronized
    fun releaseOwnerTikTokDeferrals(now: Long = System.currentTimeMillis()): List<String> {
        val keys = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT dedupe_key,payload FROM work_items WHERE status='PENDING' AND not_before>? AND kind IN ('TIKTOK_POST_PUBLISH','TIKTOK_COMMENT_REPLY')",
            arrayOf(now.toString()),
        ).use { rows ->
            while (rows.moveToNext()) {
                val payload = runCatching { org.json.JSONObject(rows.getString(1)) }.getOrNull() ?: continue
                if (payload.optBoolean("owner_command", false)) keys += rows.getString(0)
            }
        }
        keys.forEach { key ->
            writableDatabase.execSQL(
                "UPDATE work_items SET not_before=? WHERE dedupe_key=? AND status='PENDING'",
                arrayOf(now.toString(), key),
            )
        }
        return keys
    }

    data class MediaCleanupReference(val key: String, val kind: String, val status: String, val payload: String)

    @Synchronized
    fun <T> withMediaCleanupReferences(block: (List<MediaCleanupReference>) -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val rows = db.rawQuery("SELECT dedupe_key,kind,status,payload FROM work_items", null).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        check((0..3).none { cursor.isNull(it) }) { "Incomplete work queue reference" }
                        val key = cursor.getString(0)
                        check(key.isNotBlank()) { "Invalid work queue reference" }
                        WorkKind.valueOf(cursor.getString(1))
                        val payload = cursor.getString(3)
                        org.json.JSONObject(payload)
                        add(MediaCleanupReference(key, cursor.getString(1), cursor.getString(2), payload))
                    }
                }
            }
            return block(rows).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    /** Inspection only: a verified acknowledgement is not proof the underlying
     * customer request or manager handoff was resolved. No queue rows change. */
    fun replyEffectAudit(find: (String) -> co.sanaa.agent.core.SideEffectTransaction?): org.json.JSONArray {
        val result = org.json.JSONArray()
        readableDatabase.rawQuery("SELECT dedupe_key,payload FROM work_items WHERE kind='WA_REPLY_INBOUND' AND status='NEEDS_REVIEW' ORDER BY created_at DESC LIMIT 1000", null).use { c ->
            while (c.moveToNext()) {
                val key = c.getString(0)
                val payload = org.json.JSONObject(c.getString(1))
                if (!payload.optBoolean("inbound") || payload.optBoolean("manager_report")) continue
                val scope = payload.optString("shop_scope")
                val effect = if (scope.isNotBlank()) find("$scope:$key") else null
                val bound = effect?.takeIf { it.capability == co.sanaa.agent.core.CapabilityIds.REPLY_WHATSAPP }
                result.put(org.json.JSONObject().put("key", co.sanaa.agent.core.ContentHashing.hash(key))
                    .put("shop_bound", scope.isNotBlank()).put("effect_state", bound?.state?.name ?: "NO_BOUND_REPLY_EFFECT")
                    .put("local_reply_verified", bound?.state == co.sanaa.agent.core.SideEffectState.VERIFIED)
                    .put("owner_resolution_inferred", false).put("requires_thread_review", true))
            }
        }
        return result
    }

    fun evaluationSnapshot(): org.json.JSONArray {
        val rows = org.json.JSONArray()
        readableDatabase.rawQuery("SELECT dedupe_key,kind,status,payload,not_before,created_at,deadline,attempt FROM work_items WHERE status!='COMPLETED'", null).use { c ->
            while(c.moveToNext()) {
                val payload=org.json.JSONObject(c.getString(3))
                rows.put(org.json.JSONObject().put("key",co.sanaa.agent.core.ContentHashing.hash(c.getString(0)))
                    .put("kind",c.getString(1)).put("queue_status",c.getString(2))
                    .put("observed_at",payload.optLong("inbound_observed_at"))
                    .put("message_at",payload.optLong("inbound_message_at"))
                    .put("group_id_hash", payload.optString("group_id").takeIf(String::isNotBlank)
                        ?.let(co.sanaa.agent.core.ContentHashing::hash) ?: org.json.JSONObject.NULL)
                    .put("read_only", payload.optBoolean("read_only") || payload.optBoolean("recovery_check"))
                    .put("provider_retry_not_before", payload.optLong("provider_retry_not_before"))
                    .put("review_reason",co.sanaa.agent.core.Redactor.redact(payload.optString("review_reason")).take(600))
                    .put("owner_disposition",payload.optString("owner_disposition"))
                    .put("not_before",c.getLong(4)).put("created_at",c.getLong(5))
                    .put("deadline",if(c.isNull(6)) org.json.JSONObject.NULL else c.getLong(6))
                    .put("attempt",c.getInt(7)))
            }
        }
        return rows
    }

    /** Read-only checkpoint; never claims work or bypasses its eligibility time. */
    fun hasReadyIncomingReply(now: Long = System.currentTimeMillis(),
        excludeKinds: Set<WorkKind> = emptySet(), excludeKeys: Set<String> = emptySet(),
        afterCreatedAt: Long? = null): Boolean =
        peekBest(now, excludeKinds = excludeKinds + WorkKind.entries.filter { it != WorkKind.WA_REPLY_INBOUND }.toSet(),
            excludeKeys = excludeKeys,
            createdAfterAt = afterCreatedAt)?.let { it.kind == WorkKind.WA_REPLY_INBOUND &&
            it.payload.optBoolean("inbound") && !it.payload.optBoolean("manager_report") } == true

    /** Freshly admitted customer work interrupts group preparation. Older
     * enquiries remain pending and precede optional research, without indefinitely
     * blocking due group promotions or their read-only delivery checks. Admission
     * restoration preserves created_at, so overflow is never made fresh here. */
    fun hasPriorityIncomingReply(now: Long = System.currentTimeMillis(),
        excludeKinds: Set<WorkKind> = emptySet(), excludeKeys: Set<String> = emptySet(),
        afterCreatedAt: Long? = null): Boolean = hasReadyIncomingReply(now, excludeKinds, excludeKeys,
        afterCreatedAt = maxOf(afterCreatedAt ?: Long.MIN_VALUE, now - INCOMING_PRIORITY_MILLIS - 1L))

    fun nextWakeDelayMillis(now: Long): Long = readableDatabase.rawQuery(
        "SELECT MIN(not_before) FROM work_items WHERE status = 'PENDING' AND not_before > ?",
        arrayOf(now.toString()),
    ).use { cursor ->
        if (cursor.moveToFirst() && !cursor.isNull(0))
            (cursor.getLong(0) - now).coerceIn(1L, 30_000L)
        else 30_000L
    }

    /**
     * Get the best pending work item (highest score) that is eligible to run now.
     * Returns null if nothing is available.
     */
    @Synchronized
    fun peekBest(
        now: Long,
        excludeKinds: Set<WorkKind> = emptySet(),
        excludeKeys: Set<String> = emptySet(),
        successRate: (WorkKind) -> Double = { 0.5 },
        timeFactor: (WorkKind) -> Double = { 1.0 },
        createdAfterAt: Long? = null,
    ): WorkItem? {
        val db = readableDatabase
        val notBefore = now
        val notInFlight = now

        // Park WhatsApp before SQL ranking and LIMIT. A held reply must not
        // interrupt unrelated work or be consumed as a completed occurrence.
        val held = co.sanaa.agent.actions.WhatsAppSessionGuard.held(context)
        val domainExclude = if (held) " AND domain != 'WHATSAPP'" else ""
        val unavailable = if (held) excludeKinds + regularWhatsAppKinds else excludeKinds
        val kindExclude = if (unavailable.isNotEmpty()) {
            " AND kind NOT IN (${unavailable.joinToString(",") { "'${it.name}'" }})"
        } else ""

        val keyExclude = if (excludeKeys.isEmpty()) "" else " AND dedupe_key NOT IN (${excludeKeys.joinToString(",") { "?" }})"
        val createdAfter = if (createdAfterAt == null) "" else " AND created_at > ?"
        val cursor = db.rawQuery(
            """SELECT id, dedupe_key, domain, kind, payload, base_value_kes, deadline,
                      urgency_half_life_hours, estimated_screen_seconds, requires, risk_tier,
                      created_at, attempt
               FROM work_items
               WHERE (status = 'PENDING' OR (status = 'IN_FLIGHT' AND in_flight_until < ?))
                 AND (not_before = 0 OR not_before <= ?)
                 AND (in_flight_until IS NULL OR in_flight_until < ?)
                 AND (deadline IS NULL OR deadline >= ?)
                 $domainExclude
                 $kindExclude
                 $keyExclude
                 $createdAfter
               ORDER BY CASE WHEN kind = 'WA_BROADCAST' AND instr(payload,'"owner_fresh_status":true')>0 AND instr(payload,'"owner_command":true')>0 THEN -1 WHEN kind = 'WA_REPLY_INBOUND' AND instr(payload,'"inbound":true')>0 AND instr(payload,'"manager_report":true')=0 AND created_at>=? THEN 0 WHEN kind='WA_REPLY_INBOUND' AND instr(payload,'"inbound":true')=0 AND instr(payload,'"manager_report":true')=0 THEN 1 WHEN kind='WA_BROADCAST' AND instr(payload,'"owner_group_batch":true')>0 AND instr(payload,'"owner_command":true')>0 THEN 2 WHEN kind='WA_BROADCAST' AND ((instr(payload,'"group_id":')>0 AND instr(payload,'"group_target":')>0) OR (instr(payload,'"status_media":true')>0 AND instr(payload,'"owner_command":true')=0)) AND instr(payload,'"recovery_check":true')=0 AND instr(payload,'"read_only":true')=0 THEN 3 WHEN kind='WA_REPLY_INBOUND' AND instr(payload,'"manager_report":true')=0 THEN 4 WHEN kind='WA_REPLY_INBOUND' THEN 5 WHEN kind IN ('TIKTOK_POST_PUBLISH','TIKTOK_STORY_PUBLISH','INSTAGRAM_PUBLISH','YOUTUBE_SHORT_PUBLISH','WA_BROADCAST') AND instr(payload,'"recovery_check":true')=0 AND instr(payload,'"read_only":true')=0 THEN 6 WHEN kind='WA_BROADCAST' THEN 7 WHEN kind = 'WA_FOLLOWUP' THEN 8 ELSE 9 END, CASE WHEN kind IN ('WA_REPLY_INBOUND','TIKTOK_POST_PUBLISH','YOUTUBE_SHORT_PUBLISH','WA_BROADCAST') THEN 0 ELSE base_value_kes END DESC, created_at ASC
               LIMIT 50""",
            (listOf(notInFlight.toString(), notBefore.toString(), notInFlight.toString(), now.toString()) + excludeKeys +
                listOfNotNull(createdAfterAt?.toString()) + (now - INCOMING_PRIORITY_MILLIS).toString()).toTypedArray()
        )

        val items = mutableListOf<WorkItem>()
        while (cursor.moveToNext()) {
            val item = WorkItem(
                dedupeKey = cursor.getString(1),
                domain = Domain.valueOf(cursor.getString(2)),
                kind = WorkKind.valueOf(cursor.getString(3)),
                payload = runCatching { org.json.JSONObject(cursor.getString(4)) }.getOrDefault(org.json.JSONObject()),
                baseValueKes = cursor.getDouble(5),
                deadline = if (cursor.isNull(6)) null else cursor.getLong(6),
                urgencyHalfLifeHours = cursor.getDouble(7),
                estimatedScreenSeconds = cursor.getInt(8),
                requires = cursor.getString(9).split(",").filter { it.isNotBlank() }.map { Capability.valueOf(it) }.toSet(),
                riskTier = RiskTier.valueOf(cursor.getString(10)),
                createdAt = cursor.getLong(11),
                attempt = cursor.getInt(12),
            )
            if (!item.isExpired) items.add(MarketWorkRequirements.normalize(item))
        }
        cursor.close()

        // Score and return best
        val context = ScoringContext(
            now = now,
            successRate = successRate,
            hoursSinceDomainTouched = { 0.0 },
            todFactor = timeFactor,
        )
        val customerReplies=items.filter {it.kind==WorkKind.WA_REPLY_INBOUND && it.payload.optBoolean("inbound") && !it.payload.optBoolean("manager_report")}
        val replies = customerReplies.ifEmpty {items.filter { it.kind == WorkKind.WA_REPLY_INBOUND && !it.payload.optBoolean("manager_report") }}
        fun firstReply(candidates: List<WorkItem>): WorkItem? {
            val first = candidates.minByOrNull { it.createdAt } ?: return null
            val origin = first.payload.optString("conversation_identity")
            // Notification callbacks can arrive out of order. Preserve FIFO within
            // this eligible priority class, without promoting older overflow rows.
            return if (origin.isBlank()) first else candidates.filter {
                it.payload.optString("conversation_identity") == origin
            }.minByOrNull { it.payload.optLong("inbound_message_at").takeIf { at -> at > 0 } ?: it.createdAt }
        }
        // Match the pre-claim and rendering checks. Selecting Status again while a
        // newer inquiry waits would spin until the session expires.
        items.filter(IncomingReplyCheckpoint::ownerStatus).minByOrNull { it.createdAt }?.let { status ->
            // The newer customer may be outside the first 50 rows.
            val newer = peekBest(now, excludeKinds + WorkKind.entries.filter { it != WorkKind.WA_REPLY_INBOUND },
                excludeKeys, createdAfterAt = status.createdAt)
            return newer?.takeIf { it.payload.optBoolean("inbound") && !it.payload.optBoolean("manager_report") } ?: status
        }
        firstReply(replies.filter { !it.payload.optBoolean("inbound") ||
            it.createdAt >= now - INCOMING_PRIORITY_MILLIS })?.let { return it }
        items.filter { it.kind == WorkKind.WA_BROADCAST && it.payload.optBoolean("owner_group_batch") &&
            it.payload.optBoolean("owner_command") && it.payload.optString("group_id").isNotBlank() &&
            it.payload.optString("group_target").isNotBlank() }.minByOrNull { it.createdAt }?.let { return it }
        fun recovery(item:WorkItem) = item.payload.optBoolean("recovery_check") || item.payload.optBoolean("read_only")
        fun publication(item:WorkItem) = IncomingReplyCheckpoint.promotional(item)
        // Due WhatsApp promotions progress ahead of old intake backlog. Recovery
        // checks can use a backlog turn only when no real publication is ready;
        // they must never displace a ready ad in this or another channel.
        if(replies.isNotEmpty()) {
            items.filter { (IncomingReplyCheckpoint.group(it) || IncomingReplyCheckpoint.scheduledStatus(it)) && !recovery(it) }
                .minByOrNull { it.createdAt }?.let { return it }
            if(items.none {publication(it) && !recovery(it)})
                items.filter {IncomingReplyCheckpoint.group(it) && recovery(it)}
                    .minByOrNull { it.createdAt }?.let { return it }
        }
        firstReply(replies)?.let { return it }
        // Explicit owner proof requests run after customer replies and before routine promotions.
        items.filter { it.kind == WorkKind.TIKTOK_COMMENT_REPLY &&
            it.dedupeKey.startsWith("owner-community-proof:") && it.payload.optBoolean("manual_social_check") &&
            it.payload.optBoolean("owner_always_on") }.minByOrNull { it.createdAt }?.let { return it }
        // Other publication lanes retain their existing reply-first behaviour.
        items.filter { it.kind in setOf(WorkKind.TIKTOK_POST_PUBLISH, WorkKind.YOUTUBE_SHORT_PUBLISH) ||
            (it.kind == WorkKind.WA_BROADCAST && (it.payload.optBoolean("status_media") ||
                it.payload.optString("group_id").isNotBlank() && it.payload.optString("group_target").isNotBlank()) &&
                !it.payload.optBoolean("recovery_check") && !it.payload.optBoolean("read_only")) }
            .minByOrNull { it.createdAt }?.let { return it }
        items.filter { it.kind == WorkKind.WA_FOLLOWUP }.minByOrNull { it.createdAt }?.let { return it }
        return items.maxByOrNull { WorkScorer.score(it, context) }
    }

    /**
     * Simple scoring for queue ordering. Full scoring is in WorkScorer.
     */
    /**
     * Mark an item as in-flight (leased for execution).
     * Returns true if successfully claimed.
     */
    @Synchronized
    fun markInFlight(dedupeKey: String, leaseMs: Long = 300_000): Boolean {
        val db = writableDatabase
        val statement = db.compileStatement(
            "UPDATE work_items SET status = 'IN_FLIGHT', in_flight_until = ? WHERE dedupe_key = ? AND (status = 'PENDING' OR (status = 'IN_FLIGHT' AND in_flight_until < ?))",
        )
        statement.bindLong(1, System.currentTimeMillis() + leaseMs)
        statement.bindString(2, dedupeKey)
        statement.bindLong(3, System.currentTimeMillis())
        val claimed = statement.use { it.executeUpdateDelete() == 1 }
        if (claimed) evaluation.record("started", dedupeKey)
        return claimed
    }

    /** Return the same proven pre-dispatch occurrence to pending; no attempt,
     * payload, content identity or owner schedule is reset. */
    @Synchronized fun releaseForIncomingReply(result: WorkResult, hasEffect: (String) -> Boolean): Boolean {
        if (!IncomingReplyCheckpoint.valid(result) || hasEffect(result.item.dedupeKey)) return false
        return writableDatabase.compileStatement("UPDATE work_items SET status='PENDING',in_flight_until=NULL WHERE dedupe_key=? AND status='IN_FLIGHT' AND in_flight_until>=?").use {
            it.bindString(1, result.item.dedupeKey); it.bindLong(2, System.currentTimeMillis()); it.executeUpdateDelete() == 1
        }
    }

    /** Expired leases are retained evidence, not currently executing work. */
    fun activeClaimCount(now: Long = System.currentTimeMillis()): Int = readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM work_items WHERE status='IN_FLIGHT' AND (in_flight_until IS NULL OR in_flight_until>=?)",
        arrayOf(now.toString())).use{it.moveToFirst();it.getInt(0)}

    /** Bind randomized post content durably before any external action. */
    @Synchronized
    fun bindTikTokPayload(dedupeKey: String, payload: org.json.JSONObject): Boolean =
        writableDatabase.compileStatement(
            "UPDATE work_items SET payload = ? WHERE dedupe_key = ? AND kind = 'TIKTOK_POST_PUBLISH' AND status = 'IN_FLIGHT'",
        ).use { statement ->
            statement.bindString(1, payload.toString())
            statement.bindString(2, dedupeKey)
            statement.executeUpdateDelete() == 1
        }

    @Synchronized
    fun bindShortsPayload(dedupeKey:String,payload:org.json.JSONObject):Boolean = writableDatabase.compileStatement(
        "UPDATE work_items SET payload=? WHERE dedupe_key=? AND kind='YOUTUBE_SHORT_PUBLISH' AND status='IN_FLIGHT'"
    ).use { it.bindString(1,payload.toString());it.bindString(2,dedupeKey);it.executeUpdateDelete()==1 }

    @Synchronized
    fun bindGroupPayload(dedupeKey: String, payload: org.json.JSONObject): Boolean =
        writableDatabase.compileStatement(
            "UPDATE work_items SET payload = ? WHERE dedupe_key = ? AND kind = 'WA_BROADCAST' AND status = 'IN_FLIGHT'",
        ).use {
            it.bindString(1, payload.toString())
            it.bindString(2, dedupeKey)
            it.executeUpdateDelete() == 1
        }

    /** Bind before dispatch; retries may reuse but never replace a persisted follow-up draft. */
    @Synchronized
    fun bindFollowUpPayload(dedupeKey: String, payload: org.json.JSONObject): Boolean {
        val message=payload.optString("message")
        if(message.isBlank()) return false
        val old=readableDatabase.rawQuery(
            "SELECT payload FROM work_items WHERE dedupe_key=? AND kind='WA_FOLLOWUP' AND status='IN_FLIGHT'",
            arrayOf(dedupeKey)).use { if(it.moveToFirst()) org.json.JSONObject(it.getString(0)) else null } ?: return false
        val existing=old.optString("message")
        if(existing.isNotBlank()) return existing==message
        old.put("message",message)
        return writableDatabase.compileStatement(
            "UPDATE work_items SET payload=? WHERE dedupe_key=? AND kind='WA_FOLLOWUP' AND status='IN_FLIGHT'").use {
            it.bindString(1,old.toString());it.bindString(2,dedupeKey);it.executeUpdateDelete()==1
        }
    }

    /** Policy parking preserves original job identity and cannot be released by retry code. */
    @Synchronized fun parkYouTubePolicy(reason: String): Int {
        require(reason in setOf("POLICY_STATE_DETECTED", "POLICY_STATE_UNKNOWN"))
        val rows = writableDatabase.rawQuery("SELECT dedupe_key,payload FROM work_items WHERE kind='YOUTUBE_SHORT_PUBLISH' AND status IN ('PENDING','IN_FLIGHT')",null).use { c ->
            buildList { while(c.moveToNext()) add(c.getString(0) to org.json.JSONObject(c.getString(1))) }
        }
        for ((key,payload) in rows) {
            payload.put("policy_block_reason",reason)
            writableDatabase.execSQL("UPDATE work_items SET status='BLOCKED_POLICY',payload=?,in_flight_until=NULL WHERE dedupe_key=? AND status IN ('PENDING','IN_FLIGHT')",arrayOf(payload.toString(),key))
            evaluation.record("policy_parked",key,org.json.JSONObject().put("reason_code",reason))
        }
        return rows.size
    }
    fun isPolicyParked(key: String): Boolean = readableDatabase.rawQuery(
        "SELECT 1 FROM work_items WHERE dedupe_key=? AND status='BLOCKED_POLICY'",arrayOf(key)).use { it.moveToFirst() }

    /** Complete an item while retaining its dedupe key until stale cleanup. */
    @Synchronized
    fun complete(dedupeKey: String) {
        val changed = writableDatabase.compileStatement(
            "UPDATE work_items SET status='COMPLETED',in_flight_until=NULL WHERE dedupe_key=? AND status!='BLOCKED_POLICY'"
        ).use { it.bindString(1,dedupeKey); it.executeUpdateDelete() }
        if(changed>0) evaluation.record("completed",dedupeKey)
    }

    /** Unresolved customer work remains visible and is never silently called complete. */
    /** Attempt is local to one queue opening. This count survives all automatic reopen paths. */
    internal fun reviewRounds(payload:org.json.JSONObject,attempt:Int=0):Int {
        val legacy=if(payload.optInt("context_recovery_count")>0 || payload.optInt("unfinished_recovery_count")>0) 4
            else (attempt+1).coerceIn(1,4)
        return payload.optInt("review_rounds",legacy).coerceIn(1,4)
    }

    internal fun historyOnly(payload:org.json.JSONObject,now:Long):Boolean {
        val at=payload.optLong("inbound_message_at",payload.optLong("inbound_observed_at"))
        return reviewRounds(payload)>=4 || (at>0 && now-at>=86400000L &&
            DistributionHistory.enabled(context,payload.optString("shop_scope")))
    }

    @Synchronized
    fun requireReview(item: WorkItem, reason: String) {
        val db=writableDatabase
        db.beginTransaction()
        try {
            // Execution can bind a verified shop after this WorkItem was loaded.
            // Preserve the durable payload; the stale scheduling copy must not erase it.
            val payload=boundPayload(item.dedupeKey) ?: return
            if (item.kind==WorkKind.WA_REPLY_INBOUND && payload.optBoolean("inbound")) {
                val spent=payload.optInt("rounds_before_resume",0).coerceIn(0,4)
                val used=(spent+item.attempt.coerceIn(0,3)+1).coerceAtMost(4)
                payload.put("review_rounds",maxOf(used,payload.optInt("review_rounds")))
            }
            payload.put("review_reason",reason).put("review_at",System.currentTimeMillis())
            db.execSQL("UPDATE work_items SET status='NEEDS_REVIEW',payload=?,in_flight_until=NULL WHERE dedupe_key=? AND status!='BLOCKED_POLICY'",
                arrayOf(payload.toString(),item.dedupeKey))
            if(db.rawQuery("SELECT changes()",null).use { it.moveToFirst(); it.getInt(0) } == 0) return
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        evaluation.record("needs_review",item.dedupeKey,org.json.JSONObject().put("kind",item.kind.name))
    }

    /** One bounded recovery for recent explicit drafts that never reached a send transaction. */
    @Synchronized
    fun recoverUnsentWhatsApp(hasReceipt: (String) -> Boolean, now: Long = System.currentTimeMillis()): Int {
        // Reserve admission room for new notifications and manager updates. Recovery
        // bypasses offer(), so it must enforce its own bound before changing status.
        val pending = readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM work_items WHERE domain='WHATSAPP' AND status IN ('PENDING','IN_FLIGHT')", null,
        ).use { it.moveToFirst(); it.getInt(0) }
        val available = (20 - pending).coerceIn(0, 3)
        if (available == 0) return 0
        val recover = mutableListOf<Pair<String, org.json.JSONObject>>()
        readableDatabase.rawQuery(
            "SELECT dedupe_key,payload,created_at FROM work_items WHERE status='NEEDS_REVIEW' AND kind='WA_REPLY_INBOUND' AND created_at>=? ORDER BY created_at LIMIT 100",
            arrayOf((now - 86_400_000L).toString()),
        ).use { c ->
            while (c.moveToNext() && recover.size < available) {
                val key=c.getString(0); val payload=org.json.JSONObject(c.getString(1))
                if (payload.optBoolean("inbound") || payload.optBoolean("navigation_recovery_attempted") ||
                    !payload.optString("review_reason").startsWith("Exact queued reply destination unavailable:")) continue
                val target=payload.optString("target"); val message=payload.optString("message")
                if (target.isBlank() || message.isBlank()) continue
                val receiptKey=if(payload.optBoolean("manager_report")) key else "wa-reply:${target}:${message.hashCode()}"
                if (hasReceipt(receiptKey)) continue
                recover += key to payload
            }
        }
        recover.forEach { (key,payload) ->
            payload.put("navigation_recovery_attempted",true).remove("review_reason")
            writableDatabase.execSQL("UPDATE work_items SET status='PENDING',payload=?,not_before=?,attempt=0,in_flight_until=NULL WHERE dedupe_key=? AND status='NEEDS_REVIEW'",
                arrayOf(payload.toString(),now,key))
            evaluation.record("unsent_navigation_recovery",key,org.json.JSONObject().put("delivery_verified",false))
        }
        return recover.size
    }

    /** A bounded second preparation, only for a recent verified-origin route and
     * a fault known to precede dispatch. Normal context and send guards rerun. */
    @Synchronized fun recoverRecentInboundReviews(routeAvailable: (String) -> Boolean,
        hasEffect: (String) -> Boolean, now: Long = System.currentTimeMillis(),
        hasSourceEffect: (String,org.json.JSONObject)->Boolean = { _, _ -> false }): Int {
        val pending=readableDatabase.rawQuery("SELECT COUNT(*) FROM work_items WHERE domain='WHATSAPP' AND status IN ('PENDING','IN_FLIGHT')",null).use { it.moveToFirst();it.getInt(0) }
        val room=(20-pending).coerceIn(0,3)
        if(room==0)return 0
        val rows=readableDatabase.rawQuery("SELECT dedupe_key,payload,attempt FROM work_items WHERE kind='WA_REPLY_INBOUND' AND status='NEEDS_REVIEW' AND created_at>=? ORDER BY created_at DESC LIMIT 100",arrayOf((now-3_600_000L).toString())).use { c -> buildList {
            while(c.moveToNext()) {
                val p=org.json.JSONObject(c.getString(1))
                add(c.getString(0) to p.put("review_rounds",reviewRounds(p,c.getInt(2))))
            }
        } }
        var recovered=0
        for((key,payload) in rows) {
            if(recovered>=room)break
            val identity=payload.optString("conversation_identity");val scope=payload.optString("shop_scope")
            val reason=payload.optString("review_reason")
            if(payload.optLong("provider_retry_not_before") > now || historyOnly(payload,now)) continue
            val preDispatch=isDefinitelyPreDispatchWhatsAppReview(reason) || reason in setOf(
                "WhatsApp conversation changed before send; reply held","WhatsApp thread changed during reply preparation; stale draft held without sending",
                "Originating conversation changed during reply preparation")
            if(!payload.optBoolean("inbound") || payload.optBoolean("manager_command_candidate") || !preDispatch ||
                scope.isBlank() || identity.isBlank() || payload.optInt("context_recovery_count")>=1 ||
                !routeAvailable(identity) || hasEffect(key) || hasEffect("$scope:$key") || hasSourceEffect(key,payload))continue
            payload.put("rounds_before_resume",reviewRounds(payload)).put("context_recovery_count",1).put("context_recovery_at",now).remove("review_reason")
            writableDatabase.execSQL("UPDATE work_items SET status='PENDING',payload=?,not_before=?,attempt=0,in_flight_until=NULL WHERE dedupe_key=? AND status='NEEDS_REVIEW'",arrayOf(payload.toString(),now,key))
            recovered++
        }
        if(recovered>0)evaluation.record("recent_inbound_context_recovery",fields=org.json.JSONObject().put("count",recovered).put("delivery_verified",false))
        return recovered
    }

    /** Owner disposition only: never sends, retries or claims that delivery was verified. */
    @Synchronized
    fun closeReview(dedupeKey: String, disposition: String): Boolean {
        if (disposition !in setOf("handled_elsewhere", "no_longer_needed")) return false
        val payload = readableDatabase.rawQuery(
            "SELECT payload FROM work_items WHERE dedupe_key=? AND status='NEEDS_REVIEW'", arrayOf(dedupeKey),
        ).use { if (it.moveToFirst()) org.json.JSONObject(it.getString(0)) else null } ?: return false
        payload.put("owner_disposition", disposition).put("owner_reviewed_at", System.currentTimeMillis())
        val changed = writableDatabase.compileStatement(
            "UPDATE work_items SET status='OWNER_CLOSED',payload=?,in_flight_until=NULL WHERE dedupe_key=? AND status='NEEDS_REVIEW'",
        ).use { it.bindString(1, payload.toString()); it.bindString(2, dedupeKey); it.executeUpdateDelete() == 1 }
        if (changed) WorkBlockers(context).clear("unfinished-whatsapp:"+co.sanaa.agent.core.ContentHashing.hash(dedupeKey),
            "Owner explicitly closed this inquiry; no delivery or automatic repair claimed")
        if (changed) evaluation.record("owner_review_closed", dedupeKey,
            org.json.JSONObject().put("disposition", disposition).put("delivery_verified", false))
        return changed
    }

    /** Explicit owner disposition over a snapshot of keys; never touches pending or running work. */
    @Synchronized
    fun closeReviews(keys: List<String>, disposition: String): Int {
        require(keys.size <= 1000) { "Review at most 1000 holds at a time" }
        require(disposition in setOf("handled_elsewhere", "no_longer_needed"))
        var closed = 0
        for (key in keys.distinct()) {
            val row = readableDatabase.rawQuery("SELECT kind,payload FROM work_items WHERE dedupe_key=? AND status='NEEDS_REVIEW'", arrayOf(key)).use {
                if(it.moveToFirst()) it.getString(0) to org.json.JSONObject(it.getString(1)) else null
            } ?: continue
            if (closeReview(key, disposition)) {
                closed++
                val item=WorkItem(key, Domain.WHATSAPP, WorkKind.valueOf(row.first), row.second,
                    baseValueKes=0.0, urgencyHalfLifeHours=1.0, estimatedScreenSeconds=0)
                val sameScopeActive = readableDatabase.rawQuery(
                    "SELECT dedupe_key,kind,payload FROM work_items WHERE status IN ('NEEDS_REVIEW','PENDING','IN_FLIGHT')", null,
                ).use { cursor ->
                    var found=false
                    while(cursor.moveToNext()) {
                        val other=WorkItem(cursor.getString(0),Domain.WHATSAPP,WorkKind.valueOf(cursor.getString(1)),
                            org.json.JSONObject(cursor.getString(2)),baseValueKes=0.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=0)
                        if(WorkBlockers.scope(other)==WorkBlockers.scope(item)) { found=true;break }
                    }
                    found
                }
                if(!sameScopeActive) WorkBlockers(context).resolveSuccess(item, System.currentTimeMillis(),
                    "Owner closed this hold: $disposition. No delivery or repair is claimed.")
            }
        }
        return closed
    }

    data class OwnerCleanup(val reviews: Int, val pending: Int, val inbound: Int)

    @Synchronized fun retireOwnerBacklog(cutoff: Long, now: Long, promotionalOnly:Boolean=false, whatsAppOnly:Boolean=false, activeEffect: (String) -> Boolean): OwnerCleanup {
        val rows = readableDatabase.rawQuery(
            "SELECT dedupe_key,status,created_at,not_before,deadline,payload,kind FROM work_items WHERE status IN ('NEEDS_REVIEW','PENDING') AND created_at<?",
            arrayOf(cutoff.toString()),
        ).use { c -> buildList {
            while (c.moveToNext()) {
                val key = c.getString(0)
                val status = c.getString(1)
                val payload = org.json.JSONObject(c.getString(5))
                if(promotionalOnly && c.getString(6) !in setOf("TIKTOK_POST_PUBLISH","TIKTOK_STORY_PUBLISH","YOUTUBE_SHORT_PUBLISH","INSTAGRAM_PUBLISH","TIKTOK_COMMENT_REPLY","WA_BROADCAST","WA_MEDIA_STATUS","MARKET_ANALYSIS")) continue
                if (whatsAppOnly && c.getString(6) !in setOf("WA_REPLY_INBOUND", "WA_FOLLOWUP", "WA_MEETING_REMINDER", "WA_BROADCAST")) continue
                val futureSlot = payload.optString("daily_plan").isNotBlank() && !c.isNull(4) && c.getLong(4) > now
                if (OwnerBacklogPolicy.retireWork(status, c.getLong(2), cutoff, c.getLong(3), now, futureSlot, activeEffect(key)))
                    add(key to status)
            }
        } }
        val reviews = rows.filter { it.second == "NEEDS_REVIEW" }.map { it.first }.chunked(1000)
            .sumOf { closeReviews(it, "no_longer_needed") }
        val pending = rows.count { it.second == "PENDING" && archivePending(it.first) }
        val inbound = if(promotionalOnly) 0 else writableDatabase.compileStatement(
            "UPDATE inbound_admission_backlog SET status='OWNER_CLOSED',reason='Owner retired old unfinished messages; no delivery claimed' WHERE observed_at<? AND status IN ('WAITING','NEEDS_REVIEW')",
        ).use { it.bindLong(1, cutoff); it.executeUpdateDelete() }
        return OwnerCleanup(reviews, pending, inbound)
    }

    /** Archive one unclaimed task; retain its receipt and never cancel a running effect. */
    @Synchronized
    fun archivePending(dedupeKey: String): Boolean {
        val payload = readableDatabase.rawQuery(
            "SELECT payload FROM work_items WHERE dedupe_key=? AND status='PENDING'", arrayOf(dedupeKey),
        ).use { if (it.moveToFirst()) org.json.JSONObject(it.getString(0)) else null } ?: return false
        payload.put("owner_disposition", "cancelled_before_claim").put("owner_reviewed_at", System.currentTimeMillis())
        val changed = writableDatabase.compileStatement(
            "UPDATE work_items SET status='OWNER_CLOSED',payload=? WHERE dedupe_key=? AND status='PENDING'",
        ).use { it.bindString(1, payload.toString()); it.bindString(2, dedupeKey); it.executeUpdateDelete() == 1 }
        if (changed) evaluation.record("owner_archived_pending", dedupeKey, org.json.JSONObject().put("delivery_verified", false))
        return changed
    }

    /** Reuse only saved media-Status creative from the exact currently signed shop. */
    @Synchronized
    fun latestPreparedMediaStatus(scope: String): org.json.JSONObject? {
        if (scope.isBlank()) return null
        readableDatabase.rawQuery("SELECT payload FROM work_items WHERE kind='WA_BROADCAST' ORDER BY created_at DESC LIMIT 100", null).use { rows ->
            while (rows.moveToNext()) {
                val payload = runCatching { org.json.JSONObject(rows.getString(0)) }.getOrNull() ?: continue
                if (!payload.optBoolean("status_media") || payload.optString("shop_scope") != scope ||
                    payload.optString("message").isBlank() || payload.optString("image_url").isBlank() ||
                    payload.optJSONObject("ad") == null) continue
                return org.json.JSONObject().also { copy ->
                    for (field in listOf("message", "image_url", "ad", "listing_id", "shop_scope")) {
                        if (payload.has(field)) copy.put(field, payload.get(field))
                    }
                }
            }
        }
        return null
    }

    /** Repair only an exact legacy session-limit delay on an unattempted group. */
    @Synchronized
    fun recoverSessionLimitGroupDeferrals(proofs: Map<String, Long>, hasReceipt: (String) -> Boolean,
        now: Long = System.currentTimeMillis()): Int {
        var count = 0
        val candidates = mutableListOf<Pair<String, Long>>()
        readableDatabase.rawQuery("SELECT dedupe_key,created_at,not_before,payload FROM work_items WHERE status='PENDING' AND attempt=0 AND kind='WA_BROADCAST' AND not_before>?",
            arrayOf((now + 60_000L).toString())).use { rows ->
            while (rows.moveToNext()) {
                val key = rows.getString(0)
                val proof = proofs[co.sanaa.agent.core.ContentHashing.hash(key)] ?: continue
                val payload = runCatching { org.json.JSONObject(rows.getString(3)) }.getOrNull() ?: continue
                if (payload.optString("group_id").isBlank() || payload.optString("group_target").isBlank() ||
                    payload.optBoolean("read_only") || payload.optBoolean("recovery_check") ||
                    payload.optBoolean("owner_command") || rows.getLong(1) > proof ||
                    proof !in (now - 86_400_000L)..now || rows.getLong(2) - proof !in 60_001L..86_405_000L || hasReceipt(key)) continue
                candidates += key to rows.getLong(2)
            }
        }
        for ((key, prior) in candidates) {
            val changed = writableDatabase.compileStatement("UPDATE work_items SET not_before=? WHERE dedupe_key=? AND status='PENDING' AND attempt=0 AND not_before=?").use {
                it.bindLong(1, now + 60_000L); it.bindString(2, key); it.bindLong(3, prior); it.executeUpdateDelete()
            }
            if (changed == 1) {
                evaluation.record("session_limit_delay_repaired", key, org.json.JSONObject()
                    .put("prior_not_before", prior).put("next_check", now + 60_000L).put("no_dispatch", true))
                count++
            }
        }
        return count
    }

    /** Delay only unclaimed work. Never re-arm completed, uncertain or in-flight work. */
    @Synchronized
    fun releaseUnattemptedOwnerMediaStatus(dedupeKey: String): Boolean {
        val item = allPending().firstOrNull { it.dedupeKey == dedupeKey } ?: return false
        if (item.attempt != 0 || item.kind != WorkKind.WA_BROADCAST ||
            !item.payload.optBoolean("status_media") || !item.payload.optBoolean("owner_command")) return false
        return writableDatabase.compileStatement(
            "UPDATE work_items SET not_before=0 WHERE dedupe_key=? AND status='PENDING' AND attempt=0"
        ).use { it.bindString(1, dedupeKey); it.executeUpdateDelete() == 1 }
    }

    /** Delay only unclaimed work. Never re-arm completed, uncertain or in-flight work. */
    @Synchronized
    fun deferPending(dedupeKey: String, until: Long): Boolean {
        val count = writableDatabase.compileStatement(
            "UPDATE work_items SET not_before=MAX(not_before,?) WHERE dedupe_key=? AND status='PENDING'").use {
            it.bindLong(1, until); it.bindString(2, dedupeKey); it.executeUpdateDelete()
        }
        return count == 1
    }

    /** Persist provider wait before any retry or review transition. */
    @Synchronized
    fun retainInboundPreparationWait(key: String, delayMs: Long, now: Long = System.currentTimeMillis()) {
        val delay = delayMs.coerceAtLeast(0L)
        val until = if (delay > Long.MAX_VALUE - now) Long.MAX_VALUE else now + delay
        val payload = boundPayload(key) ?: return
        payload.put("provider_retry_not_before", maxOf(until, payload.optLong("provider_retry_not_before")))
        writableDatabase.execSQL(
            "UPDATE work_items SET payload=?,not_before=MAX(not_before,?) WHERE dedupe_key=? AND kind='WA_REPLY_INBOUND' AND status IN ('PENDING','IN_FLIGHT','NEEDS_REVIEW')",
            arrayOf(payload.toString(), until, key))
    }

    /**
     * Requeue a work item for later retry.
     */
    @Synchronized
    fun requeue(dedupeKey: String, notBefore: Long, attempt: Int) {
        val changed=writableDatabase.compileStatement(
            "UPDATE work_items SET status='PENDING',not_before=?,attempt=?,in_flight_until=NULL WHERE dedupe_key=? AND status!='BLOCKED_POLICY'"
        ).use { it.bindLong(1,notBefore);it.bindLong(2,attempt.toLong());it.bindString(3,dedupeKey);it.executeUpdateDelete() }
        if(changed>0)evaluation.record("deferred",dedupeKey,org.json.JSONObject().put("not_before",notBefore).put("attempt",attempt))
    }

    /** Remove not-yet-started work when its owner-controlled channel is disabled. */
    @Synchronized
    fun cancelPausedChats(config: co.sanaa.agent.core.SecureConfig): Int {
        val disabled = buildSet {
            if (!config.whatsAppAutomationEnabled || !config.whatsAppInboundEnabled) add(WorkKind.WA_REPLY_INBOUND)
            if (!config.whatsAppAutomationEnabled || !config.whatsAppFollowUpsEnabled) add(WorkKind.WA_FOLLOWUP)
        }
        // Manager updates share the reply kind but have their own cadence and destination.
        return cancelPending(disabled, preserveReports = true)
    }

    @Synchronized
    fun cancelPending(kinds: Set<WorkKind>, preserveReports: Boolean = false): Int {
        if (kinds.isEmpty()) return 0
        val placeholders = kinds.joinToString(",") { "?" }
        val filter = if (preserveReports) """ AND NOT (kind='WA_REPLY_INBOUND' AND instr(payload,'"manager_report":true')>0)""" else ""
        val statement = writableDatabase.compileStatement(
            "DELETE FROM work_items WHERE status = 'PENDING' AND kind IN ($placeholders)$filter",
        )
        kinds.forEachIndexed { index, kind -> statement.bindString(index + 1, kind.name) }
        return statement.executeUpdateDelete()
    }

    /** Debug canaries are one-shot supervision artifacts and must never survive an
     * app update as ordinary autonomous work. */
    @Synchronized
    fun cancelPendingOwnerCanaries(): Int = writableDatabase.compileStatement(
        "DELETE FROM work_items WHERE status = 'PENDING' AND payload LIKE '%\"owner_canary\":true%'",
    ).executeUpdateDelete()

    /** Hold malformed legacy inbound routes for review. Distinct questions,
     * manager instructions, outbound drafts and delivery evidence remain intact. */
    @Synchronized
    fun compactPendingBacklog(): Int {
        val db = writableDatabase
        var removed = 0
        // Admission already coalesces eligible routine work. Maintenance must not
        // delete pending publications, consultations or distinct customer questions.
        val invalid = mutableListOf<Pair<Long, org.json.JSONObject>>()
        db.rawQuery(
            "SELECT id, payload FROM work_items WHERE status = 'PENDING' AND kind = ? ORDER BY id DESC",
            arrayOf(WorkKind.WA_REPLY_INBOUND.name),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val payload = runCatching { org.json.JSONObject(cursor.getString(1)) }.getOrNull()
                if (payload?.optBoolean("manager_report", false) == true ||
                    payload?.optBoolean("is_missed_call", false) == true) continue
                // Outbound reply jobs have an exact target, not an inbound
                // conversation field. Preserve valid queued drafts during cleanup.
                if (payload != null && !payload.optBoolean("inbound") &&
                    payload.optString("target").isNotBlank() && payload.optString("message").isNotBlank()) continue
                val message = payload?.optString("message")?.trim().orEmpty()
                if (payload == null || payload.optString("conversation").isBlank() ||
                    message.startsWith("Sending ", ignoreCase = true) ||
                    co.sanaa.agent.modules.WhatsAppNotificationParser.isNonConversationalEvent(message)) {
                    invalid += id to (payload ?: org.json.JSONObject())
                }
            }
        }
        invalid.forEach { (id, payload) ->
            payload.put("review_reason", "Maintenance held an invalid legacy inbound route; no reply or deletion performed")
            db.execSQL("UPDATE work_items SET status='NEEDS_REVIEW',payload=? WHERE id=? AND status='PENDING'",
                arrayOf(payload.toString(),id))
            removed++
        }
        if (removed > 0) evaluation.record("maintenance_invalid_routes_held", fields=org.json.JSONObject().put("count",removed))
        return removed
    }

    /** Scopes with live queue work; used to avoid clearing a blocker for active work. */
    @Synchronized
    fun activeScopes(): Set<String> = readableDatabase.rawQuery(
        "SELECT kind,payload FROM work_items WHERE status IN ('PENDING','IN_FLIGHT','NEEDS_REVIEW')", null,
    ).use { cursor ->
        buildSet {
            while (cursor.moveToNext()) {
                val item = WorkItem(
                    dedupeKey = "maintenance",
                    domain = Domain.INTERNAL,
                    kind = WorkKind.valueOf(cursor.getString(0)),
                    payload = org.json.JSONObject(cursor.getString(1)),
                    baseValueKes = 0.0,
                    urgencyHalfLifeHours = 1.0,
                    estimatedScreenSeconds = 0,
                )
                add(WorkBlockers.scope(item))
            }
        }
    }

    /**
     * Expire stale items (deadline passed or default TTL exceeded).
     * Returns number of items expired.
     */
    @Synchronized
    fun expireStale(now: Long): Int {
        val ttl = now - (48L * 3_600_000) // 48h default TTL
        val db = writableDatabase
        // An elapsed scheduling window is not a completed customer obligation.
        // Preserve original clocks and the prior reason; never turn expiry into proof.
        val inbound=db.rawQuery("SELECT dedupe_key,payload,deadline,status FROM work_items WHERE kind='WA_REPLY_INBOUND' AND status NOT IN ('NEEDS_REVIEW','OWNER_CLOSED','COMPLETED') AND (deadline<? OR created_at<?) AND (status!='IN_FLIGHT' OR in_flight_until<?)",
            arrayOf(now.toString(),ttl.toString(),now.toString())).use { c -> buildList {
            while(c.moveToNext()) add(arrayOf(c.getString(0),c.getString(1),if(c.isNull(2)) null else c.getLong(2),c.getString(3)))
        } }
        var retained=0
        for(row in inbound) {
            val raw=row[1] as String
            val payload=org.json.JSONObject(raw)
            if(UnfinishedWhatsAppRecovery.activePreparationWindow(payload,row[2] as Long?,now)) continue
            payload.put("previous_review_reason",payload.optString("review_reason",payload.optString("previous_review_reason")))
                .put("review_reason","Scheduling window expired without an established completed response; inspect the current conversation and any earlier transaction.")
                .put("review_at",now)
            retained+=db.compileStatement("UPDATE work_items SET status='NEEDS_REVIEW',payload=?,in_flight_until=NULL WHERE dedupe_key=? AND payload=? AND status=?").use {
                it.bindString(1,payload.toString());it.bindString(2,row[0] as String)
                it.bindString(3,raw);it.bindString(4,row[3] as String);it.executeUpdateDelete()
            }
        }
        val deleted=db.compileStatement(
            "DELETE FROM work_items WHERE status NOT IN ('NEEDS_REVIEW','OWNER_CLOSED','BLOCKED_POLICY') AND (kind!='WA_REPLY_INBOUND' OR status='COMPLETED') AND ((deadline < ? AND NOT (kind='TIKTOK_POST_PUBLISH' AND dedupe_key GLOB 'tiktok-due-*' AND status!='COMPLETED')) OR created_at < ?) AND (status != 'IN_FLIGHT' OR in_flight_until < ?)",
        ).use { statement ->
            statement.bindLong(1,now);statement.bindLong(2,ttl);statement.bindLong(3,now)
            statement.executeUpdateDelete()
        }
        if(retained>0)evaluation.record("expired_inbound_retained",fields=org.json.JSONObject()
            .put("count",retained).put("delivery_verified",false))
        return deleted+retained
    }

    /**
     * Get count of pending items.
     */
    @Synchronized
    fun pendingCount(): Int {
        val cursor = readableDatabase.rawQuery("SELECT COUNT(*) FROM work_items WHERE status = 'PENDING'", null)
        return cursor.use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    /**
     * Get all pending items (for debugging/daily report).
     */
    @Synchronized
    fun allPending(): List<WorkItem> {
        val cursor = readableDatabase.rawQuery(
            """SELECT dedupe_key, domain, kind, payload, base_value_kes, deadline,
                      urgency_half_life_hours, estimated_screen_seconds, requires, risk_tier,
                      created_at, attempt
               FROM work_items WHERE status = 'PENDING' ORDER BY base_value_kes DESC""",
            null
        )
        val items = mutableListOf<WorkItem>()
        while (cursor.moveToNext()) {
            items.add(
                WorkItem(
                    dedupeKey = cursor.getString(0),
                    domain = Domain.valueOf(cursor.getString(1)),
                    kind = WorkKind.valueOf(cursor.getString(2)),
                    payload = runCatching { org.json.JSONObject(cursor.getString(3)) }.getOrDefault(org.json.JSONObject()),
                    baseValueKes = cursor.getDouble(4),
                    deadline = if (cursor.isNull(5)) null else cursor.getLong(5),
                    urgencyHalfLifeHours = cursor.getDouble(6),
                    estimatedScreenSeconds = cursor.getInt(7),
                    requires = cursor.getString(8).split(",").filter { it.isNotBlank() }.map { Capability.valueOf(it) }.toSet(),
                    riskTier = RiskTier.valueOf(cursor.getString(9)),
                    createdAt = cursor.getLong(10),
                    attempt = cursor.getInt(11),
                )
            )
        }
        cursor.close()
        return items.map(MarketWorkRequirements::normalize)
    }

    companion object {
        internal const val INCOMING_PRIORITY_MILLIS = 10 * 60_000L

        internal fun untouchedOriginalShort(key:String,payload:org.json.JSONObject,attempt:Int):Boolean =
            attempt==0 && key.startsWith("youtube-original:") && payload.optBoolean("catalogue_cycle") &&
                payload.optString("source_post_key")==key &&
                payload.optString("youtube_channel").matches(Regex("@[A-Za-z0-9._-]{2,100}")) &&
                payload.optString("shop_scope").matches(Regex("[1-9][0-9]*:[1-9][0-9]*")) &&
                payload.keys().asSequence().all { it in setOf("catalogue_cycle","source_post_key","youtube_channel","shop_scope") }

        internal fun isDefinitelyPreDispatchWhatsAppReview(reason: String): Boolean =
            reason.startsWith("Originating WhatsApp conversation could not be verified:") ||
                reason.startsWith("Could not open and verify the exact WhatsApp chat:") ||
                reason.startsWith("Terminal session recovery could not open the installed app;") ||
                reason.startsWith("Terminal session still unavailable after reopening;")

        private val SINGLE_PENDING_KINDS = setOf(
            WorkKind.SOKO_AUDIT,
            WorkKind.SOKO_INVENTORY_CHECK,
            WorkKind.TIKTOK_COMMENT_REPLY,
            WorkKind.TIKTOK_POST_PUBLISH,
            WorkKind.TIKTOK_ANALYTICS_CHECK,
            WorkKind.JIJI_SCRAPE,
            WorkKind.JUMIA_CAPTURE,
            WorkKind.MARKET_ANALYSIS,
            WorkKind.INTERNAL_RECONCILIATION,
            WorkKind.INTERNAL_COMMERCIAL_CYCLE,
            WorkKind.INTERNAL_BRIEFING_PREP,
            WorkKind.INTERNAL_LEDGER_COMPACTION,
            WorkKind.INTERNAL_HEALTH_CHECK,
            WorkKind.INTERNAL_CONFIG_SYNC,
        )
    }

    @Synchronized
    fun dashboard(now: Long = System.currentTimeMillis()): Map<String, Any> {
        val counts = linkedMapOf<String, Int>()
        readableDatabase.rawQuery("SELECT status, COUNT(*) FROM work_items GROUP BY status", null).use { cursor ->
            while (cursor.moveToNext()) counts[cursor.getString(0)] = cursor.getInt(1)
        }
        val timing = linkedMapOf<String, Long>()
        readableDatabase.rawQuery("SELECT dedupe_key,not_before FROM work_items WHERE status='PENDING'", null).use { c ->
            while (c.moveToNext()) timing[c.getString(0)] = c.getLong(1)
        }
        val pending = allPending()
        val due = pending.filter { (timing[it.dedupeKey] ?: 0L) <= now && (it.deadline == null || it.deadline >= now) && (it.createdAt >= now - 48L * 3_600_000 ||
            (it.kind==WorkKind.WA_REPLY_INBOUND && UnfinishedWhatsAppRecovery.activePreparationWindow(it.payload,it.deadline,now))) }
        return mapOf(
            "inboundAdmission" to InboundAdmissionBacklog.summary(readableDatabase),
            "inboundAdmissionReviews" to InboundAdmissionBacklog.reviews(readableDatabase),
            "dueCount" to due.size,
            "scheduledCount" to pending.count { (timing[it.dedupeKey] ?: 0L) > now },
            "nextDueAt" to (timing.values.filter { it > now }.minOrNull() ?: 0L),
            "counts" to counts,
            "needsReview" to readableDatabase.rawQuery("SELECT dedupe_key,kind,payload FROM work_items WHERE status='NEEDS_REVIEW'",null).use { c ->
                buildList { while(c.moveToNext()) {
                    val p=org.json.JSONObject(c.getString(2))
                    add(mapOf("key" to c.getString(0),"kind" to c.getString(1),"reason" to p.optString("review_reason"),"reviewAt" to p.optLong("review_at"),
                        "conversation" to co.sanaa.agent.core.Redactor.redact(p.optString("conversation").ifBlank { p.optString("sender").ifBlank { p.optString("target") } }).take(160),
                        "message" to co.sanaa.agent.core.Redactor.redact(p.optString("message")).take(500)))
                } }
            },
            "items" to pending.map { item -> mapOf(
                "key" to item.dedupeKey,
                "domain" to item.domain.name,
                "kind" to item.kind.name,
                "valueKes" to item.baseValueKes,
                "risk" to item.riskTier.name,
                "attempt" to item.attempt,
                "notBefore" to (timing[item.dedupeKey] ?: 0L),
                "due" to (item in due),
                "createdAt" to item.createdAt,
                "deadline" to item.deadline,
                "estimatedScreenSeconds" to item.estimatedScreenSeconds,
                "urgencyHalfLifeHours" to item.urgencyHalfLifeHours,
                "payload" to item.payload.toString(),
                "requires" to item.requires.map { it.name },
            ) },
        )
    }
}
