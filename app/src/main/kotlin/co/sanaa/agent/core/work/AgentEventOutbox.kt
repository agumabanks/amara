package co.sanaa.agent.core.work

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import co.sanaa.agent.BuildConfig
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.TerminalShopIdentity
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/** Durable, bounded, privacy-filtered work evidence. No messages or raw prompts enter this database. */
class AgentEventOutbox(private val context: Context,
    private val signedShop: () -> TerminalShopIdentity = { TerminalShopIdentity.readFresh(context) },
) : SQLiteOpenHelper(context, DATABASE_NAME, null, 3), java.io.Closeable {
    private val binding = context.getSharedPreferences("amara_event_binding", Context.MODE_PRIVATE)

    // A live signed claim pins the reporting scope for that attempt only. This
    // table is process-local, contains salted identifiers and cannot start work.
    private data class LiveClaim(val scope:String, val attempt:String, val at:Long)
    private val claims=linkedMapOf<String,LiveClaim>()
    private fun trimClaims() {
        val now=android.os.SystemClock.elapsedRealtime()
        claims.entries.removeAll { now-it.value.at !in 0L..900_000L }
        while(claims.size>64) claims.remove(claims.keys.first())
    }
    private fun attemptId(salt:String,key:String,number:Int)=
        UUID.nameUUIDFromBytes("$salt:attempt:$key:$number".toByteArray()).toString()

    /** Even a brief loss of proof between two monitor polls needs a new signed observation. */
    @Synchronized fun needsShopObservation(scope:String):Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM events WHERE state='WAITING_SHOP' AND local_scope=? LIMIT 1",
            arrayOf(scope)).use { it.moveToFirst() }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE events (sequence INTEGER PRIMARY KEY AUTOINCREMENT, event_id TEXT NOT NULL UNIQUE, payload TEXT NOT NULL, state TEXT NOT NULL DEFAULT 'PENDING', rejection TEXT, local_scope TEXT)")
        db.execSQL("CREATE INDEX events_pending ON events(state, sequence)")
        createLearningDedupe(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE events ADD COLUMN local_scope TEXT")
        if (oldVersion < 3) createLearningDedupe(db)
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        if(!db.isReadOnly) db.execSQL("CREATE TABLE IF NOT EXISTS promote_observation_seen (observation_id TEXT PRIMARY KEY)")
    }

    /** A current scoped observation is distinct from a work or delivery claim. */
    @Synchronized fun enqueueCampaignObservation(row: co.sanaa.agent.core.promote.PromoteCampaignStore.Observation): Boolean {
        val shop=runCatching { signedShop() }.getOrNull() ?: return false
        if(row.scope.isBlank() || row.scope!=shop.scope) return false
        val db=writableDatabase
        db.beginTransaction()
        try {
            if(db.rawQuery("SELECT 1 FROM promote_observation_seen WHERE observation_id=?",arrayOf(row.id)).use { it.moveToFirst() }) {
                db.setTransactionSuccessful(); return true
            }
            if(db.rawQuery("SELECT COUNT(*) FROM events",null).use { it.moveToFirst();it.getInt(0) }>=MAX_PENDING) return false
            val installation=binding.getString("installation_id",null) ?: UUID.randomUUID().toString().also {
                check(binding.edit().putString("installation_id",it).commit()) }
            val salt=binding.getString("id_salt",null) ?: UUID.randomUUID().toString().also {
                check(binding.edit().putString("id_salt",it).commit()) }
            val campaign=UUID.nameUUIDFromBytes("$salt:campaign:${row.campaignId}".toByteArray()).toString()
            val revision=binding.getLong("revision",0L).takeIf { binding.getString("scope",null)==row.scope } ?: 0L
            val facts=JSONObject(row.facts.toString()).put("campaign_id",campaign)
            val status=when(facts.getString("campaign_status")) { "active" -> "started"; "paused" -> "paused";
                "completed" -> "completed"; "cancelled" -> "skipped"; else -> "prepared" }
            val event=JSONObject().put("schema_version",1).put("event_id",row.id).put("installation_id",installation)
                .put("boot_id",BOOT_ID).put("sequence",nextSequence(db)).put("occurred_at",Instant.ofEpochMilli(row.at).toString())
                .put("monotonic_ms",android.os.SystemClock.elapsedRealtime()).put("event_type","campaign.progress")
                .put("binding_revision",revision).put("job_id",campaign).put("attempt_id",row.id)
                .put("operation","promote_progress").put("status",status).put("app_build",BuildConfig.VERSION_CODE).put("facts",facts)
            db.insertOrThrow("events",null,ContentValues().apply {
                put("event_id",row.id);put("payload",event.toString());put("local_scope",row.scope)
                put("state",if(revision>0) "PENDING" else "WAITING_SHOP") })
            db.insertOrThrow("promote_observation_seen",null,ContentValues().apply { put("observation_id",row.id) })
            db.setTransactionSuccessful();return true
        } finally { db.endTransaction() }
    }

    @Synchronized fun enqueueSearchObservation(scope: String, platform: String, version: String, outcome: String): Boolean {
        if (platform !in setOf("tiktok", "whatsapp") || !version.matches(Regex("[0-9]+(?:[.][0-9]+){1,4}")) ||
            outcome !in setOf("verified", "refocused", "field_unavailable", "field_changed", "unconfirmed") ||
            runCatching { signedShop().scope }.getOrNull() != scope) return false
        val facts = JSONObject().put("trace_kind", "device_ui").put("trace_step", "search_typing")
            .put("package_version", version).put("outcome", outcome)
        return enqueueTrace(scope,platform,"search_typing",
            if (outcome in setOf("verified", "refocused")) "verified" else "failed",facts)
    }

    /** No destination, account, device settings text or customer data. A setup check is never a job. */
    @Synchronized internal fun enqueueSetup(scope:String, platform:String, state:String):Boolean {
        val known = when(platform) {
            "whatsapp" -> setOf("group_status_disabled","group_status_enrollment_missing","group_assignment_missing",
                "soko_folder_missing","group_status_configured")
            "tiktok" -> setOf("community_disabled","community_feed_disabled","community_configured")
            "instagram" -> setOf("disabled","app_missing","account_pending","configured","preparation_cooldown")
            "youtube" -> setOf("disabled","app_missing","channel_missing","review_required","restriction_detected",
                "audio_permission_required","schedule_binding_missing","configured")
            else -> return false
        }
        if(state !in known || scope.isBlank() || runCatching { signedShop().scope }.getOrNull()!=scope)return false
        val key = "setup:"+co.sanaa.agent.core.ContentHashing.hash("$scope:$platform")
        val now = System.currentTimeMillis()
        if(binding.getString(key,null)==state && now-binding.getLong("$key:at",0) in 0 until 21600000L)return false
        val facts=JSONObject().put("trace_kind","device_ui").put("trace_step","distribution_setup").put("outcome",state)
        val saved=enqueueTrace(scope,platform,"distribution_setup",when(state) {
            "configured", "group_status_configured", "community_configured" -> "prepared"
            "disabled", "community_disabled", "group_status_disabled" -> "paused"
            else -> "deferred"
        },facts)
        if(saved) binding.edit().putString(key,state).putLong("$key:at",now).apply()
        return saved
    }

    @Synchronized internal fun enqueueShortsReadLimit(scope:String):Boolean {
        if(scope.isBlank() || runCatching { signedShop().scope }.getOrNull()!=scope)return false
        return enqueueTrace(scope,"youtube","shorts_proof_reads","escalated",JSONObject()
            .put("trace_step","receipt_check").put("retry_count",4).put("outcome","unconfirmed"))
    }

    private fun enqueueTrace(scope:String,platform:String,operation:String,status:String,facts:JSONObject):Boolean {
        val revision = binding.getLong("revision", 0).takeIf { binding.getString("scope", null) == scope } ?: 0
        val installation = binding.getString("installation_id", null) ?: UUID.randomUUID().toString().also {
            check(binding.edit().putString("installation_id", it).commit())
        }
        val id = UUID.randomUUID().toString()
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (db.rawQuery("SELECT COUNT(*) FROM events", null).use { it.moveToFirst(); it.getInt(0) } >= MAX_PENDING / 2)
                return false
            val payload = JSONObject().put("schema_version", 1).put("event_id", id).put("installation_id", installation)
                .put("sequence", nextSequence(db)).put("occurred_at", Instant.now().toString()).put("event_type", "brain.trace")
                .put("binding_revision", revision).put("platform", platform).put("operation", operation)
                .put("status", status)
                .put("recipe_version", "${operation}_1").put("app_build", BuildConfig.VERSION_CODE).put("facts", facts)
            db.insertOrThrow("events", null, ContentValues().apply {
                put("event_id", id); put("payload", payload.toString()); put("local_scope", scope)
                put("state", if (revision > 0) "PENDING" else "WAITING_SHOP")
            })
            db.setTransactionSuccessful()
            return true
        } finally { db.endTransaction() }
    }

    private fun createLearningDedupe(db: SQLiteDatabase) = db.execSQL(
        "CREATE TABLE conversation_signal_seen (event_id TEXT PRIMARY KEY, observed_at INTEGER NOT NULL)")

    @Synchronized fun bindShop(scope: String, revision: Long) {
        require(revision > 0)
        check(binding.edit().putString("scope", scope).putLong("revision", revision).commit())
        val db = writableDatabase
        db.beginTransaction()
        try {
            val waiting = db.rawQuery("SELECT event_id,payload FROM events WHERE state IN ('WAITING_SHOP','WAITING_BINDING') AND local_scope=?", arrayOf(scope)).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) }
            }
            waiting.forEach { (id, raw) ->
                val payload = JSONObject(raw).put("binding_revision", revision)
                db.update("events", ContentValues().apply {
                    put("payload", payload.toString()); put("state", "PENDING")
                }, "event_id=? AND state IN ('WAITING_SHOP','WAITING_BINDING') AND local_scope=?", arrayOf(id, scope))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    /** Capture locally with the signed shop; upload waits for that same shop's server binding. */
    @Synchronized fun enqueueOutcome(result: WorkResult): Boolean {
        val current = runCatching { signedShop().scope }.getOrNull()
        trimClaims()
        val attemptKey=binding.getString("id_salt",null)?.let { attemptId(it,result.item.dedupeKey,result.item.attempt) }
        val origins=claims.values.filter { it.attempt==attemptKey }.map { it.scope }.distinct()
        if(origins.size>1)return false
        val scope=origins.singleOrNull() ?: current ?: return false
        val revision = binding.getLong("revision", 0L).takeIf { scope==current && binding.getString("scope", null)==scope } ?: 0L
        val db = writableDatabase
        val pending = db.rawQuery("SELECT COUNT(*) FROM events", null).use { c -> c.moveToFirst(); c.getInt(0) }
        if (pending >= MAX_PENDING) return false
        val installationId = binding.getString("installation_id", null) ?: UUID.randomUUID().toString().also {
            check(binding.edit().putString("installation_id", it).commit())
        }
        // The private salt keeps predictable dedupe keys (including contact IDs) out of guessable UUIDs.
        val idSalt = binding.getString("id_salt", null) ?: UUID.randomUUID().toString().also {
            check(binding.edit().putString("id_salt", it).commit())
        }
        val item = result.item
        val job = UUID.nameUUIDFromBytes("$idSalt:work:${item.dedupeKey}".toByteArray()).toString()
        val attempt = attemptId(idSalt,item.dedupeKey,item.attempt)
        val status = when (result.status) {
            WorkStatus.DONE -> "completed"
            WorkStatus.FAILED -> "failed"
            WorkStatus.SKIPPED -> "skipped"
            WorkStatus.PARTIAL -> "partial"
            WorkStatus.ESCALATED -> "escalated"
        }
        val category = result.failure?.klass?.name?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9_]+")) }
        val community = if (item.kind == WorkKind.TIKTOK_COMMENT_REPLY) result.outcomeFacts.singleOrNull()?.let {
            runCatching { JSONObject(it) }.getOrNull()
        } else null
        val review = co.sanaa.agent.modules.TikTokCaptionReview.reportCode(community?.optString("caption_review"))
        val commentHold = co.sanaa.agent.modules.TikTokCaptionReview.holdCode(
            community?.optString("interaction_outcome"), community?.optString("comment_hold"))
        val groupMissing = if (item.kind == WorkKind.WA_BROADCAST && item.payload.optBoolean("group_status_video") &&
            result.status == WorkStatus.ESCALATED) GroupStatusSchedule.reportCode(result.outcomeFacts.singleOrNull()) else null
        val storyMissing = if(item.kind==WorkKind.TIKTOK_STORY_PUBLISH && result.status==WorkStatus.ESCALATED)
            Regex("Story receipt missing [(](profile|account|ring|viewer|time|artwork)[)]")
                .find(result.failure?.summary.orEmpty())?.let { "story_missing_"+it.groupValues[1] } else null
        val reasonCode = when {
            storyMissing != null -> storyMissing
            groupMissing != null -> groupMissing
            commentHold != null -> commentHold
            community?.optString("interaction_outcome") == "DISCOVERY_STALLED" -> "search_navigation_unavailable"
            review == "caption_quote_missing" -> review
            community?.optString("interaction_outcome") == "BUDGET_DEFERRED" -> "community_budget_deferred"
            community?.optString("interaction_outcome") == "MODEL_DEFERRED" -> "community_model_deferred"
            community?.optString("interaction_outcome") == "YIELDED_TO_PRIORITY_WORK" -> "community_yielded"
            community?.optString("interaction_outcome") == "NO_RELEVANT_POST" -> "community_no_relevant_post"
            else -> safeReasonCode(result.failure?.summary)
        }
        val facts = JSONObject().apply {
            if (category != null) put("failure_category", category)
            if (review != null) put("outcome", review)
            if (community?.has("interaction_outcome")==true) put("trace_step","community_search")
            runCatching { promoteFacts(item, idSalt) }.getOrNull()?.let { values -> values.keys().forEach { put(it, values.get(it)) } }
            if (reasonCode != null && reasonCode !in setOf("community_no_relevant_post","community_yielded"))
                put("failure_stage", when {
                reasonCode.startsWith("media_") -> "media"
                reasonCode == "profile_unavailable" || reasonCode.startsWith("account_") -> "account"
                reasonCode == "search_navigation_unavailable" -> "navigation"
                groupMissing != null || storyMissing != null -> "verification"
                reasonCode == "draft_needs_owner" -> "owner_review"
                reasonCode.startsWith("shop_") -> "shop_identity"
                else -> "execution"
            })
        }
        val eventId = UUID.randomUUID().toString()
        db.beginTransaction()
        try {
            val event = JSONObject()
                .put("schema_version", 1).put("event_id", eventId).put("installation_id", installationId)
                .put("boot_id", BOOT_ID).put("sequence", nextSequence(db))
                .put("occurred_at", Instant.now().toString()).put("monotonic_ms", android.os.SystemClock.elapsedRealtime())
                .put("event_type", "work.outcome")
                .put("binding_revision", revision).put("job_id", job).put("attempt_id", attempt)
                .put("platform", platform(item.kind)).put("operation", item.kind.name.lowercase())
                .put("status", status).put("duration_ms", result.screenSecondsUsed.coerceAtLeast(0).coerceAtMost(86400) * 1000)
                .put("app_build", BuildConfig.VERSION_CODE).put("facts", facts)
            if (reasonCode != null) event.put("reason_code", reasonCode)
            db.insertOrThrow("events", null, ContentValues().apply {
                put("event_id", eventId); put("payload", event.toString())
                put("state", if (revision > 0) "PENDING" else "WAITING_SHOP"); put("local_scope", scope)
            })
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        claims.entries.removeAll { it.value.attempt==attempt }
        return true
    }

    private fun promoteFacts(item: WorkItem, salt: String): JSONObject? {
        val id = item.payload.optString("promote_campaign_id")
        val index = item.payload.optInt("promote_slot_index", -1)
        if (id.isBlank() || index < 0) return null
        return co.sanaa.agent.core.promote.PromoteCampaignStore(context).use { store ->
            val campaign = store.campaign(id) ?: return@use null
            if (campaign.validationError() != null) return@use null
            val slot = co.sanaa.agent.core.promote.PromoteSchedule.slots(campaign).getOrNull(index) ?: return@use null
            if (co.sanaa.agent.core.promote.PromoteSchedule.workKey(slot) != item.dedupeKey) return@use null
            val progress = co.sanaa.agent.core.promote.PromoteProgress.from(campaign, store.slots(id))
            JSONObject().put("campaign_id", UUID.nameUUIDFromBytes("$salt:campaign:$id".toByteArray()).toString())
                .put("slot_index", index).put("campaign_status", campaign.status.name.lowercase())
                .put("delivery_outcome", progress.outcomes[index]?.name?.lowercase() ?: "pending")
                .put("planned_count", progress.planned).put("verified_count", progress.verified)
                .put("uncertain_count", progress.uncertain).put("failed_count", progress.failed)
                .put("held_count", progress.held).put("missed_count", progress.missed).put("pending_count", progress.pending)
        }
    }

    private fun effectId(salt:String,capability:String,key:String)=
        UUID.nameUUIDFromBytes("$salt:effect:$capability:$key".toByteArray()).toString()

    /** Stable support reference only. Does not enqueue, create a binding or assert sync. */
    internal fun groupStatusReference(scope:String,key:String):String {
        if(scope.isBlank() || binding.getString("scope",null)!=scope ||
            !key.matches(Regex("wa-group-status:[a-z0-9:-]+")))return ""
        val salt=binding.getString("id_salt",null)?.takeIf { it.isNotBlank() } ?: return ""
        return effectId(salt,CapabilityIds.POST_WHATSAPP_GROUP_STATUS,key).take(13)
    }

    /** Mirror durable effect transitions without exporting target, caption or customer content. */
    @Synchronized fun enqueueEffect(state: String, capability: String, effectKey: String, attemptNumber: Int = 0, workKey: String = effectKey): Boolean {
        val type = when (state) {
            "CLAIMED" -> "effect.claimed"
            "VERIFICATION_PENDING" -> "effect.dispatched"
            "VERIFIED" -> "effect.verified"
            "UNCERTAIN" -> "effect.uncertain"
            else -> return false
        }
        if (!capability.matches(Regex("[a-z0-9_]{1,80}")) || effectKey.isBlank() || workKey.isBlank() || attemptNumber < 0) return false
        val current = runCatching { signedShop().scope }.getOrNull()
        trimClaims()
        val prior=binding.getString("id_salt",null)?.let { salt ->
            claims[effectId(salt,capability,effectKey)]?.takeIf { it.attempt==attemptId(salt,workKey,attemptNumber) }
        }
        // Never start a claim on a remembered scope. A continuation can only
        // wait locally for the original shop, even if a different shop is live.
        if(state=="CLAIMED" && (current==null || prior!=null && prior.scope!=current))return false
        val scope=prior?.scope ?: current ?: return false
        val revision = binding.getLong("revision", 0L).takeIf { scope==current && binding.getString("scope", null)==scope } ?: 0L
        val db = writableDatabase
        val count = db.rawQuery("SELECT COUNT(*) FROM events", null).use { c -> c.moveToFirst(); c.getInt(0) }
        if (count >= MAX_PENDING) return false
        val installationId = binding.getString("installation_id", null) ?: UUID.randomUUID().toString().also {
            check(binding.edit().putString("installation_id", it).commit())
        }
        val idSalt = binding.getString("id_salt", null) ?: UUID.randomUUID().toString().also {
            check(binding.edit().putString("id_salt", it).commit())
        }
        val job = UUID.nameUUIDFromBytes("$idSalt:work:$workKey".toByteArray()).toString()
        val attempt = attemptId(idSalt,workKey,attemptNumber)
        val effect = effectId(idSalt,capability,effectKey)
        val eventId = UUID.randomUUID().toString()
        db.beginTransaction()
        try {
            val event = JSONObject()
                .put("schema_version", 1).put("event_id", eventId).put("installation_id", installationId)
                .put("boot_id", BOOT_ID).put("sequence", nextSequence(db))
                .put("occurred_at", Instant.now().toString()).put("monotonic_ms", android.os.SystemClock.elapsedRealtime())
                .put("event_type", type).put("binding_revision", revision)
                .put("job_id", job).put("attempt_id", attempt).put("effect_id", effect)
                .put("platform", when {
                    "tiktok" in capability -> "tiktok"
                    "instagram" in capability -> "instagram"
                    "youtube" in capability -> "youtube"
                    "whatsapp" in capability -> "whatsapp"
                    else -> "local"
                })
                .put("operation", capability)
                .put("status", when (state) {
                    "CLAIMED" -> "started"
                    "VERIFICATION_PENDING" -> "dispatched"
                    "VERIFIED" -> "verified"
                    else -> "uncertain"
                })
                .put("app_build", BuildConfig.VERSION_CODE)
                .put("facts", JSONObject().apply {
                    if (state == "VERIFIED") put("verification_method", "device_verifier")
                })
            db.insertOrThrow("events", null, ContentValues().apply {
                put("event_id", eventId); put("payload", event.toString())
                put("state", if (revision > 0) "PENDING" else "WAITING_SHOP"); put("local_scope", scope)
            })
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        if(state=="CLAIMED" && ("whatsapp" in capability || "tiktok" in capability ||
                capability in setOf(CapabilityIds.POST_INSTAGRAM, CapabilityIds.POST_YOUTUBE_SHORT))) {
            claims[effect]=LiveClaim(scope,attempt,android.os.SystemClock.elapsedRealtime())
            trimClaims()
        }
        return true
    }

    @Synchronized fun pending(limit: Int = 25): List<Pair<String, JSONObject>> {
        val result = mutableListOf<Pair<String, JSONObject>>()
        readableDatabase.rawQuery("SELECT event_id,payload FROM events WHERE state='PENDING' ORDER BY CASE WHEN instr(payload,'\"distribution_history_1\"')>0 THEN 1 ELSE 0 END, sequence LIMIT ?", arrayOf(limit.coerceIn(1, 50).toString())).use { c ->
            while (c.moveToNext()) result += c.getString(0) to JSONObject(c.getString(1))
        }
        return result
    }

    @Synchronized fun acknowledge(ids: Collection<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.forEach { db.delete("events", "event_id=? AND state='PENDING'", arrayOf(it)) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    @Synchronized fun reject(id: String, code: String) {
        writableDatabase.update("events", ContentValues().apply { put("state", "REJECTED"); put("rejection", code.take(80)) },
            "event_id=? AND state='PENDING'", arrayOf(id))
    }

    @Synchronized fun waitForBinding(id: String) {
        writableDatabase.update("events", ContentValues().apply { put("state", "WAITING_BINDING") },
            "event_id=? AND state='PENDING'", arrayOf(id))
    }

    @Synchronized fun pendingCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM events WHERE state='PENDING'", null)
        .use { c -> c.moveToFirst(); c.getInt(0) }

    /** Coded message observations only; no text, contact IDs, embeddings or style samples. */
    @Synchronized fun enqueueConversationSignal(scope: String, workKey: String, signal: String, originalAt:Long=System.currentTimeMillis()): Boolean {
        if(signal !in setOf("explicit_correction","identity_question") || workKey.isBlank())return false
        if(originalAt !in (System.currentTimeMillis()-86400000)..System.currentTimeMillis())return false
        val shop=runCatching {signedShop()}.getOrNull() ?: return false
        if(shop.scope!=scope)return false
        val revision=binding.getLong("revision",0).takeIf {binding.getString("scope",null)==scope} ?: 0
        val salt=binding.getString("id_salt",null) ?: UUID.randomUUID().toString().also {
            check(binding.edit().putString("id_salt",it).commit())
        }
        val installation=binding.getString("installation_id",null) ?: UUID.randomUUID().toString().also {
            check(binding.edit().putString("installation_id",it).commit())
        }
        val id=UUID.nameUUIDFromBytes("$salt:conversation-learning-1:$scope:$workKey:$signal".toByteArray()).toString()
        val db=writableDatabase
        if(db.rawQuery("SELECT 1 FROM conversation_signal_seen WHERE event_id=?",arrayOf(id)).use {it.moveToFirst()})return false
        if(db.rawQuery("SELECT COUNT(*) FROM events",null).use {it.moveToFirst();it.getInt(0)}>=MAX_PENDING)return false
        val payload=JSONObject().put("schema_version",1).put("event_id",id).put("installation_id",installation)
            .put("sequence",nextSequence(db)).put("occurred_at",Instant.ofEpochMilli(originalAt).toString()).put("event_type","learning.candidate")
            .put("binding_revision",revision).put("platform","whatsapp").put("operation","conversation_context")
            .put("status","prepared").put("reason_code",signal).put("recipe_version","conversation_learning_1")
            .put("app_build",BuildConfig.VERSION_CODE).put("facts",JSONObject())
        db.beginTransaction()
        try {
            val now=System.currentTimeMillis()
            db.delete("conversation_signal_seen","observed_at<?",arrayOf((now-90L*86400000).toString()))
            if(db.rawQuery("SELECT COUNT(*) FROM conversation_signal_seen",null).use {it.moveToFirst();it.getInt(0)}>=50000)return false
            db.insertOrThrow("events",null,ContentValues().apply {
                put("event_id",id);put("payload",payload.toString());put("local_scope",scope)
                put("state",if(revision>0)"PENDING" else "WAITING_SHOP")
            })
            db.insertOrThrow("conversation_signal_seen",null,ContentValues().apply {put("event_id",id);put("observed_at",now)})
            db.setTransactionSuccessful();return true
        } finally {db.endTransaction()}
    }

    /** Privacy-filtered backend learning summary for a quiet-hours WhatsApp receipt worksheet. */
    @Synchronized fun enqueueWhatsAppReceiptReview(day: String, archived: Int, resumed: Int, worksheetDigest: String): Boolean {
        if (!day.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) || archived !in 0..10_000 ||
            resumed !in 0..1_000 || !worksheetDigest.matches(Regex("[a-f0-9]{64}"))) return false
        val shop = runCatching { signedShop() }.getOrNull() ?: return false
        val revision = binding.getLong("revision", 0L).takeIf { binding.getString("scope", null) == shop.scope } ?: 0L
        val db = writableDatabase
        val count = db.rawQuery("SELECT COUNT(*) FROM events", null).use { c -> c.moveToFirst(); c.getInt(0) }
        if (count >= MAX_PENDING) return false
        val installationId = binding.getString("installation_id", null) ?: UUID.randomUUID().toString().also {
            check(binding.edit().putString("installation_id", it).commit())
        }
        val idSalt = binding.getString("id_salt", null) ?: UUID.randomUUID().toString().also {
            check(binding.edit().putString("id_salt", it).commit())
        }
        val id = UUID.nameUUIDFromBytes("$idSalt:whatsapp-receipt-review:${shop.scope}:$day".toByteArray()).toString()
        if (db.rawQuery("SELECT 1 FROM events WHERE event_id=?", arrayOf(id)).use { it.moveToFirst() }) return false
        val payload = JSONObject().put("schema_version", 1).put("event_id", id)
            .put("installation_id", installationId).put("sequence", nextSequence(db))
            .put("occurred_at", Instant.now().toString()).put("event_type", "learning.candidate")
            .put("binding_revision", revision).put("platform", "whatsapp")
            .put("operation", "group_receipt_review").put("status", "prepared")
            .put("reason_code", "previous_day_group_receipts").put("recipe_version", "whatsapp_group_recovery_1")
            .put("app_build", BuildConfig.VERSION_CODE)
            .put("facts", JSONObject().put("learning_key", "whatsapp_previous_day_receipts")
                .put("item_count", archived).put("retry_count", resumed)
                .put("media_digest", worksheetDigest).put("trace_kind", "unknown_receipt_review"))
        db.beginTransaction()
        try {
            db.insertOrThrow("events", null, ContentValues().apply {
                put("event_id", id); put("payload", payload.toString())
                put("state", if (revision > 0) "PENDING" else "WAITING_SHOP"); put("local_scope", shop.scope)
            })
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return true
    }

    /** Durable dedupe survives acknowledgements, process death and repeat history scans. */
    @Synchronized internal fun enqueueHistory(scope: String, reports: List<HistorySignal>): Int {
        if (scope.isBlank() || reports.isEmpty() || runCatching { signedShop().scope }.getOrNull() != scope) return 0
        val revision = binding.getLong("revision",0).takeIf { binding.getString("scope",null)==scope } ?: 0L
        fun identity(key:String) = binding.getString(key,null) ?: UUID.randomUUID().toString().also {
            check(binding.edit().putString(key,it).commit())
        }
        val salt=identity("id_salt")
        val installation=identity("installation_id")
        val db=writableDatabase
        db.execSQL("CREATE TABLE IF NOT EXISTS history_seen (event_id TEXT PRIMARY KEY)")
        val count=db.rawQuery("SELECT COUNT(*) FROM events",null).use { it.moveToFirst();it.getInt(0) }
        val limit=minOf(200,MAX_PENDING/2-count)
        if(limit<=0)return 0
        val seen=db.rawQuery("SELECT event_id FROM history_seen",null).use { c ->
            buildSet { while(c.moveToNext()) add(c.getString(0)) }
        }
        val batch=reports.asSequence().map { row ->
            UUID.nameUUIDFromBytes("$salt:history-v1:$scope:${row.key}".toByteArray()).toString() to row
        }.filter { it.first !in seen }.distinctBy { it.first }.take(limit).toList()
        if(batch.isEmpty())return 0
        db.beginTransaction()
        try {
            for ((id,row) in batch) {
                val operation = row.operation.takeIf { it in WorkKind.values().map { kind -> kind.name.lowercase() } ||
                    it in setOf(CapabilityIds.POST_TIKTOK,CapabilityIds.POST_TIKTOK_STORY,CapabilityIds.TIKTOK_PUBLIC_COMMENT,
                        CapabilityIds.POST_WHATSAPP_GROUP_STATUS,CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,
                        CapabilityIds.BROADCAST_GROUP_WHATSAPP,CapabilityIds.NOTIFY_OWNER_WHATSAPP,
                        CapabilityIds.REPLY_WHATSAPP,CapabilityIds.POST_YOUTUBE_SHORT,CapabilityIds.POST_INSTAGRAM) } ?: "other_operation"
                val event=JSONObject().put("schema_version",1).put("event_id",id).put("installation_id",installation)
                    .put("sequence",nextSequence(db)).put("occurred_at",Instant.now().toString())
                    .put("event_type","learning.candidate").put("binding_revision",revision)
                    .put("platform",row.platform).put("operation",operation).put("status","escalated")
                    .put("reason_code",row.reason).put("recipe_version","distribution_history_1")
                    .put("app_build",BuildConfig.VERSION_CODE).put("facts",row.facts())
                db.insertOrThrow("events",null,ContentValues().apply {
                    put("event_id",id);put("payload",event.toString());put("local_scope",scope)
                    put("state",if(revision>0)"PENDING" else "WAITING_SHOP")
                })
                db.insertOrThrow("history_seen",null,ContentValues().apply { put("event_id",id) })
            }
            db.setTransactionSuccessful()
            return batch.size
        } finally { db.endTransaction() }
    }

    private fun nextSequence(db: SQLiteDatabase): Long = db.rawQuery("SELECT IFNULL((SELECT seq FROM sqlite_sequence WHERE name='events'),0)+1", null)
        .use { c -> c.moveToFirst(); c.getLong(0) }

    private fun platform(kind: WorkKind): String = when {
        kind.name.startsWith("WA_") -> "whatsapp"
        kind.name.startsWith("TIKTOK_") -> "tiktok"
        kind.name.startsWith("INSTAGRAM_") -> "instagram"
        kind.name.startsWith("YOUTUBE_") -> "youtube"
        kind.name.startsWith("SOKO_") -> "soko"
        else -> "local"
    }

    internal fun safeReasonCode(summary: String?): String? {
        if (summary == co.sanaa.agent.actions.TikTokDraftResume.OWNER_MESSAGE ||
            summary == co.sanaa.agent.actions.TikTokDraftResume.COMMENT_MESSAGE) return "draft_needs_owner"
        val message = summary?.lowercase() ?: return null
        return when {
            message.startsWith("could not open and verify the exact whatsapp chat:") ->
                message.substringAfter(":").trim().takeIf { it in setOf("origin_no_longer_visible",
                    "origin_target_changed","origin_message_changed","origin_thread_empty","origin_thread_unstable") }
                    ?: "origin_chat_unverified"
            message.startsWith("originating whatsapp conversation could not be verified:") ->
                if("remains collapsed" in message) "origin_collapsed" else "origin_route_unverified"
            message.startsWith("whatsapp my status shows additional sharing destinations.") ||
                message.startsWith("whatsapp my status could not confirm a single destination.") -> "status_extra_audience"
            message.startsWith("instagram preparation stopped at ") -> "instagram_preparation_held"
            message.startsWith("instagram account changed") -> "account_changed"
            message.startsWith("instagram: ") || message=="instagram needs delivery review" -> "instagram_delivery_review"
            message.startsWith("a previous youtube upload") -> "youtube_prior_upload_unconfirmed"
            message.startsWith("shorts outcome: ") -> "youtube_delivery_review"
            message.startsWith("shorts dispatch: ") -> "youtube_dispatch_held"
            message.startsWith("youtube ") && "could not be verified; no upload dispatched" in message -> "youtube_preparation_held"
            message.startsWith("channel or soundtrack permission") -> "youtube_permission_required"
            "invalid or oversized tiktok image dimensions" in message -> "media_dimensions_invalid"
            "tiktok image too large" in message -> "media_download_too_large"
            "tiktok image decode failed" in message -> "media_decode_failed"
            "tiktok image download http" in message -> "media_download_http"
            "shop changed" in message || "different-shop" in message -> "shop_scope_changed"
            "authenticated service catalogue fallback failed" in message -> "service_catalogue_unavailable"
            "authenticated product catalogue fallback failed" in message -> "product_catalogue_unavailable"
            "terminal service scan returned no verified services" in message -> "service_scan_unconfirmed"
            "terminal services manager could not be opened" in message -> "services_manager_unavailable"
            "soko point of sale screen could not be recovered" in message -> "point_of_sale_unavailable"
            "terminal" in message || "shop verification" in message -> "shop_identity_unavailable"
            "profile" in message && ("unavailable" in message || "read" in message) -> "profile_unavailable"
            "search_surface: search control unavailable" in message ||
                message == "tiktok search or post navigation did not produce a readable result; no comment dispatched" -> "search_navigation_unavailable"
            "minimum account post interval" in message -> "account_interval_wait"
            "daily account ceiling" in message -> "account_daily_cap"
            "hourly account cap" in message -> "account_hourly_cap"
            "owner boost is active" in message -> "owner_boost_active"
            "headline" in message -> "headline_unavailable"
            "render" in message -> "media_render_failed"
            "no internet connection" in message -> "network_unavailable"
            else -> null
        }
    }

    companion object {
        const val DATABASE_NAME = "amara_event_outbox.db"
        private const val MAX_PENDING = 10_000
        private val BOOT_ID = UUID.randomUUID().toString()
    }
}
