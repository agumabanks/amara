package co.sanaa.agent.core.work

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.EvaluationJournal
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

data class PostingAccount(val platform: String, val handle: String, val shop: String) {
    init { require(platform in setOf("tiktok","youtube") && handle.matches(Regex("@[A-Za-z0-9._-]{2,100}")) && shop.isNotBlank()) }
    // A shop switch must not create a second daily allowance on the same account.
    val key get() = ContentHashing.hash("$platform:${handle.lowercase()}")
}
data class PostingSlot(val plan: String, val id: String, val at: Long, val account: PostingAccount) {
    fun bind(payload: JSONObject): JSONObject = payload.put("daily_plan",plan).put("daily_slot",id)
        .put("posting_platform",account.platform).put("posting_account",account.handle).put("posting_shop",account.shop)
        .put("scheduled_at",at)
}

/** Uses the existing queue DB; plan/slot history never expires with work_items.
 * Slot claiming precedes queue offer: a crash in between loses one opportunity, never duplicates it. */
class DailyPostingStore(private val context: Context, private val queue: WorkQueue, private val startedAt: Long=System.currentTimeMillis(),
    private val legacyDispatchTimes: (String,String) -> List<Long> = { _, _ -> emptyList() }) {
    private val journal=EvaluationJournal(context)
    // Excludes this transaction's ACTING reservation: a reservation is not its own prior dispatch.
    internal var tikTokProfilePinned: (String, String) -> Boolean = { _, _ -> false }
    internal var intervalPolicy: () -> Pair<Long,Int>? = { null }
    internal var intervalDispatchTimes: (String,String,String) -> List<Long> = { platform,handle,_ -> legacyDispatchTimes(platform,handle) }
    companion object {
        fun createTables(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS posting_configs(account_key TEXT PRIMARY KEY,config TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS posting_plans(plan_key TEXT PRIMARY KEY,account_key TEXT NOT NULL,platform TEXT NOT NULL,account TEXT NOT NULL,shop TEXT NOT NULL,day TEXT NOT NULL,config TEXT NOT NULL,requested INTEGER NOT NULL,planned INTEGER NOT NULL,created_at INTEGER NOT NULL,failures INTEGER NOT NULL DEFAULT 0,paused INTEGER NOT NULL DEFAULT 0,pause_notified INTEGER NOT NULL DEFAULT 0,UNIQUE(account_key,day))")
            db.execSQL("CREATE TABLE IF NOT EXISTS posting_slots(slot_key TEXT PRIMARY KEY,plan_key TEXT NOT NULL,at INTEGER NOT NULL,state TEXT NOT NULL DEFAULT 'PLANNED',dispatched_at INTEGER,settled INTEGER NOT NULL DEFAULT 0,outcome TEXT NOT NULL DEFAULT '',listing_id TEXT NOT NULL DEFAULT '',post_ref TEXT NOT NULL DEFAULT '')")
            db.execSQL("CREATE INDEX IF NOT EXISTS posting_slots_due ON posting_slots(plan_key,state,at)")
            db.execSQL("CREATE TABLE IF NOT EXISTS posting_events(id INTEGER PRIMARY KEY AUTOINCREMENT,at INTEGER NOT NULL,plan_key TEXT NOT NULL,event TEXT NOT NULL,detail TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS posting_recovery(plan_key TEXT PRIMARY KEY,attempts INTEGER NOT NULL DEFAULT 0,last_probe INTEGER NOT NULL DEFAULT 0,last_observed INTEGER NOT NULL DEFAULT 0,successes INTEGER NOT NULL DEFAULT 0,episodes INTEGER NOT NULL DEFAULT 0)")
        }
        fun configJson(c: DailyPostingConfig)=JSONObject().put("daily_min",c.dailyMin).put("daily_max",c.dailyMax)
            .put("daily_ceiling",c.dailyCeiling).put("quiet_start",c.quietStart).put("quiet_end",c.quietEnd)
            .put("hour_weights",JSONArray(c.hourWeights)).put("min_gap_minutes",c.minGapMinutes).put("hourly_cap",c.hourlyCap)
            .put("failure_keep_fraction",c.failureKeepFraction).put("pause_after_failures",c.pauseAfterFailures).put("timezone",c.timezone)
        fun parseConfig(j: JSONObject): DailyPostingConfig = DailyPostingConfig(
            dailyMin=j.getInt("daily_min"),dailyMax=j.getInt("daily_max"),dailyCeiling=j.getInt("daily_ceiling"),
            quietStart=j.getString("quiet_start"),quietEnd=j.getString("quiet_end"),
            hourWeights=j.getJSONArray("hour_weights").let { a -> (0 until a.length()).map { a.getDouble(it) } },
            minGapMinutes=j.getInt("min_gap_minutes"),hourlyCap=j.getInt("hourly_cap"),
            failureKeepFraction=j.optDouble("failure_keep_fraction",0.5),pauseAfterFailures=j.optInt("pause_after_failures",3),
            timezone=j.optString("timezone","Africa/Kampala"),
        ).validate()
    }
    private val prefs=context.getSharedPreferences("posting_schedule",Context.MODE_PRIVATE)
    fun mode(platform: String)=prefs.getString("mode:$platform","fixed") ?: "fixed"
    fun tikTokHandle()=prefs.getString("tiktok_handle","").orEmpty()
    fun setMode(platform: String, mode: String) {
        require(platform in setOf("tiktok","youtube") && mode in setOf("fixed","daily"))
        check(prefs.edit().putString("mode:$platform",mode).commit())
    }
    fun setTikTokHandle(handle: String) {
        require(handle.matches(Regex("@[A-Za-z0-9._]{2,40}")))
        check(prefs.edit().putString("tiktok_handle",handle).commit())
    }
    /** Owner-authorized follow-active-profile behavior. Never rewrites old plans or receipts.
     * Preserve an existing destination's configuration; carry current limits only for a new one. */
    @Synchronized fun followObservedTikTokProfile(previous:String,observed:String,shop:String):Boolean {
        if(!TikTokActiveProfilePolicy.valid(observed) || !tikTokHandle().equals(previous,true))return false
        val old=storedSettingsAccount("tiktok",previous) ?: return false
        if(old.shop!=shop)return false
        if(previous.equals(observed,true))return true
        if(tikTokProfilePinned(previous, shop))return false
        val next=PostingAccount("tiktok",observed,shop)
        val existing=db.rawQuery("SELECT 1 FROM posting_configs WHERE account_key=?",arrayOf(next.key)).use {it.moveToFirst()}
        if(!existing)db.execSQL("INSERT OR IGNORE INTO posting_configs(account_key,config) VALUES(?,?)",
            arrayOf(next.key,configJson(config(old)).toString()))
        check(prefs.edit().putString("tiktok_handle",observed).putString("account:tiktok",observed)
            .putString("shop:tiktok",shop).commit())
        event("profile:tiktok", "posting_profile_followed",JSONObject()
            .put("previous_account",previous).put("account",observed).put("shop",shop)
            .put("old_work_rebound",false).put("publication_attempted",false),System.currentTimeMillis())
        return true
    }
    // Cache the shared connection after background first use. Re-entering the
    // SQLiteOpenHelper monitor between beginTransaction/endTransaction can deadlock
    // against a queue reader holding that monitor while waiting for our connection.
    private val db by lazy { queue.writableDatabase }
    /** Read-only admission hint. No plan generation, claims, catch-up or quota changes. */
    @Synchronized fun postImminent(account: PostingAccount, now:Long=System.currentTimeMillis(), withinMs:Long=180_000L):Boolean {
        if(mode(account.platform)!="daily") return false
        val selected=if(account.platform=="tiktok") tikTokHandle() else co.sanaa.agent.core.shorts.ShortsSettings(context).channel
        if(!selected.equals(account.handle,true)) return false
        return db.rawQuery("""SELECT 1 FROM posting_slots s JOIN posting_plans p ON p.plan_key=s.plan_key
            WHERE p.platform=? AND p.account=? COLLATE NOCASE AND p.shop=? AND p.paused=0
            AND s.state='PLANNED' AND s.at>=? AND s.at<=? LIMIT 1""".trimIndent(),
            arrayOf(account.platform,account.handle,account.shop,maxOf(startedAt,now-60_000L).toString(),
                (now+withinMs.coerceIn(0L,180_000L)).toString())).use { it.moveToFirst() }
    }
    fun recordLegacyOutcome(item: WorkItem,status: WorkStatus,accountHandle: String,now: Long=System.currentTimeMillis()) {
        if(item.payload.optBoolean("prepare_only")) return
        val platform=if(item.kind==WorkKind.YOUTUBE_SHORT_PUBLISH) "youtube" else "tiktok"
        val local=Instant.ofEpochMilli(now).atZone(ZoneId.of("Africa/Kampala")).toLocalDate()
        // A later profile observation cannot relabel the destination bound to this work.
        val receiptAccount=if(platform=="tiktok") item.payload.optString("posting_account")
            .takeIf(TikTokActiveProfilePolicy::valid) ?: accountHandle else accountHandle
        event("fixed:$platform:$receiptAccount:$local","posting_outcome",JSONObject().put("timestamp",now)
            .put("account",receiptAccount.ifBlank { "unknown:identity-not-observed" }).put("platform",platform)
            .put("shop",item.payload.optString("shop_scope")).put("listing_id",item.payload.optString("listing_id"))
            .put("post_ref",item.payload.optString("published_post_url")).put("work_key",item.dedupeKey)
            .put("status",status.name).put("mode","fixed"),now)
    }
    /** Counts distinct work keys; repeated observations cannot inflate confirmed delivery. */
    fun fixedProgress(platform:String,handle:String,now:Long=System.currentTimeMillis()):Pair<Int,Boolean> {
        val day=Instant.ofEpochMilli(now).atZone(ZoneId.of("Africa/Kampala")).toLocalDate()
        val done=mutableSetOf<String>();var failure=false
        db.rawQuery("SELECT detail FROM posting_events WHERE plan_key=? AND event='posting_outcome'",arrayOf("fixed:$platform:$handle:$day")).use { cur ->
            while(cur.moveToNext()) {
                val j=JSONObject(cur.getString(0));val key=j.optString("work_key")
                if(j.optString("status")=="DONE" && key.isNotBlank()) done.add(key)
                if(j.optString("status") in setOf("FAILED","ESCALATED")) failure=true
            }
        }
        return done.size to failure
    }
    fun config(account: PostingAccount): DailyPostingConfig = db.rawQuery("SELECT config FROM posting_configs WHERE account_key=?",arrayOf(account.key)).use {
        if(it.moveToFirst()) parseConfig(JSONObject(it.getString(0))) else DailyPostingConfig.defaults(account.platform)
    }
    fun save(account: PostingAccount, config: DailyPostingConfig) {
        config.validate()
        db.execSQL("INSERT OR REPLACE INTO posting_configs(account_key,config) VALUES(?,?)",arrayOf(account.key,configJson(config).toString()))
        check(prefs.edit().putString("account:${account.platform}",account.handle).putString("shop:${account.platform}",account.shop).commit())
    }
    /** Proposal binding only: lets the SCREEN executor reopen Terminal when its
     * signed lease expires. Never a replacement for fresh shop/account checks
     * in the executor or the irreversible dispatch guard. */
    fun proposalAccount(platform: String, selectedHandle: String, freshScope: () -> String): PostingAccount? {
        if(mode(platform)!="daily" || !selectedHandle.matches(Regex("@[A-Za-z0-9._-]{2,100}"))) return null
        try { return PostingAccount(platform,selectedHandle,freshScope()) }
        catch(cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch(_: Exception) {
            return boundProposalAccount(platform,selectedHandle)
        }
    }
    fun boundProposalAccount(platform: String, selectedHandle: String): PostingAccount? {
        if(platform !in setOf("tiktok","youtube") || mode(platform)!="daily") return null
        return storedSettingsAccount(platform,selectedHandle)
    }
    /** Owner-enabled follow-shop planning. Old payloads are never rebound. Final
     * account/shop checks still gate every new publication. Account quota key is unchanged. */
    fun followObservedShop(platform:String,selectedHandle:String,scope:String):PostingAccount? {
        val old=storedSettingsAccount(platform,selectedHandle) ?: return null
        if(mode(platform)!="fixed" || !scope.matches(Regex("[1-9][0-9]*:[1-9][0-9]*"))) return old
        if(old.shop==scope) return old
        val next=old.copy(shop=scope);save(next,config(old))
        event("fixed:$platform:$selectedHandle","posting_shop_followed",JSONObject().put("old_shop",old.shop).put("new_shop",scope).put("old_content_reused",false),System.currentTimeMillis())
        return next
    }
    /** The owner chose an account. Its saved shop is only a legacy offline
     * fallback. All new planning follows the same signed observation as General.
     * Account keys, existing daily plans and already claimed slots never move. */
    fun storedSettingsAccount(platform: String, selectedHandle: String): PostingAccount? {
        if(platform !in setOf("tiktok","youtube")) return null
        val handle=prefs.getString("account:$platform","").orEmpty()
        val shop=prefs.getString("shop:$platform","").orEmpty()
        if(!handle.matches(Regex("@[A-Za-z0-9._-]{2,100}")) || !handle.equals(selectedHandle,true) ||
            !shop.matches(Regex("[1-9][0-9]*:[1-9][0-9]*"))) return null
        val selected = co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(context) ?: shop
        return PostingAccount(platform,handle,selected)
    }
    /** Internal planning may use a previously owner-bound shop while offline.
     * It authorizes no external action; execution and dispatch recheck fresh identity. */
    fun ensureActivePlans(now: Long=System.currentTimeMillis(), platformEnabled: (String) -> Boolean) {
        for(platform in listOf("tiktok","youtube")) if(mode(platform)=="daily" && platformEnabled(platform)) {
            val handle=prefs.getString("account:$platform","").orEmpty()
            storedSettingsAccount(platform, handle)?.let { ensurePlan(it,now) }
        }
    }
    private fun event(plan: String, name: String, data: JSONObject, now: Long) {
        db.execSQL("INSERT INTO posting_events(at,plan_key,event,detail) VALUES(?,?,?,?)",arrayOf(now,plan,name,data.toString()))
        journal.record(name,plan,data.put("at",now))
    }
    @Synchronized fun ensurePlan(account: PostingAccount, now: Long=System.currentTimeMillis()): String {
        val config=config(account)
        val day=Instant.ofEpochMilli(now).atZone(ZoneId.of(config.timezone)).toLocalDate()
        val key="daily:${account.key}:$day"
        db.beginTransaction()
        try {
            val exists=db.rawQuery("SELECT 1 FROM posting_plans WHERE plan_key=?",arrayOf(key)).use { it.moveToFirst() }
            if(!exists) {
                val generated=DailyPostingPlanner.generate(day,config)
                db.execSQL("INSERT INTO posting_plans(plan_key,account_key,platform,account,shop,day,config,requested,planned,created_at) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    arrayOf(key,account.key,account.platform,account.handle,account.shop,day.toString(),configJson(config).toString(),generated.requested,generated.timestamps.size,now))
                generated.timestamps.forEachIndexed { i, at -> db.execSQL("INSERT INTO posting_slots(slot_key,plan_key,at) VALUES(?,?,?)",arrayOf("$key:$i",key,at)) }
                event(key,"daily_posting_plan",JSONObject().put("account",account.handle).put("platform",account.platform).put("shop",account.shop)
                    .put("day",day.toString()).put("requested",generated.requested).put("planned",generated.timestamps.size)
                    .put("reduction_reason",generated.reductionReason ?: ""),now)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return key
    }
    /** YouTube keeps proven no-dispatch slots recoverable within their plan day;
     * TikTok retains the existing no-startup-catch-up policy. */
    @Synchronized fun claim(account: PostingAccount, now: Long=System.currentTimeMillis()): PostingSlot? {
        val plan=ensurePlan(account,now)
        val originalShop=db.rawQuery("SELECT shop FROM posting_plans WHERE plan_key=?",arrayOf(plan)).use { it.moveToFirst();it.getString(0) }
        if(originalShop!=account.shop) {
            prefs.edit().putString("hold:${account.platform}","Shop changed; today's ${account.handle} plan cannot be reused across shops. No new allowance generated.").commit()
            event(plan,"daily_posting_shop_hold",JSONObject().put("reason","Shop changed; today's account plan is not regenerated or reused across shops"),now)
            return null
        }
        prefs.edit().remove("hold:${account.platform}").commit()
        // Reconcile only abandoned local scheduling reservations. External receipts
        // are never rewritten, and DISPATCHED opportunities can never be replayed.
        val abandoned=db.rawQuery("SELECT slot_key,at,state FROM posting_slots WHERE plan_key=? AND settled=0 AND state IN ('CLAIMED','DISPATCHED') AND at<?",arrayOf(plan,startedAt.toString())).use { c ->
            buildList { while(c.moveToNext()) add(Triple(c.getString(0),c.getLong(1),c.getString(2))) }
        }
        abandoned.forEach { (id,at,state) ->
            if(account.platform=="youtube" && state=="CLAIMED") {
                // A process restart before dispatch is a proven no-send. Keep that
                // scheduled opportunity for a safe in-day retry below.
                db.execSQL("UPDATE posting_slots SET state='PLANNED',settled=0 WHERE slot_key=? AND state='CLAIMED' AND dispatched_at IS NULL",arrayOf(id))
                return@forEach
            }
            val slot=PostingSlot(plan,id,at,account)
            val kind=if(account.platform=="tiktok") WorkKind.TIKTOK_POST_PUBLISH else WorkKind.YOUTUBE_SHORT_PUBLISH
            outcome(WorkItem(id,if(account.platform=="tiktok")Domain.TIKTOK else Domain.YOUTUBE,kind,slot.bind(JSONObject()),
                baseValueKes=0.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=0),
                if(state=="DISPATCHED")WorkStatus.ESCALATED else WorkStatus.SKIPPED,
                if(state=="DISPATCHED")"Uncertain after app restart; inspect original receipt, never resend" else "App restarted before dispatch; opportunity missed",now)
        }
        db.beginTransaction()
        try {
            val paused=db.rawQuery("SELECT paused FROM posting_plans WHERE plan_key=?",arrayOf(plan)).use { it.moveToFirst();it.getInt(0)!=0 }
            if(paused) { db.setTransactionSuccessful();return null }
            // Do not stack opportunities behind a queued/preparing upload.
            val active=db.rawQuery("SELECT 1 FROM posting_slots WHERE plan_key=? AND state IN ('CLAIMED','DISPATCHED') AND settled=0 AND at>?",arrayOf(plan,(now-15*60_000).toString())).use { it.moveToFirst() }
            if(active) { db.setTransactionSuccessful();return null }
            if(account.platform=="youtube") {
                val config=planConfig(plan)!!
                val local=Instant.ofEpochMilli(now).atZone(ZoneId.of(config.timezone))
                val dayEnd=local.toLocalDate().plusDays(1).atStartOfDay(local.zone).toInstant().toEpochMilli()
                val stale=db.rawQuery("SELECT slot_key FROM posting_slots WHERE plan_key=? AND state='PLANNED' AND at<? ORDER BY at LIMIT 1",
                    arrayOf(plan,maxOf(startedAt,now-60_000L).toString())).use { c -> if(c.moveToFirst()) c.getString(0) else null }
                if(stale!=null) {
                    val gap=config.effectiveMinGapMinutes*60_000L
                    val last=db.rawQuery("SELECT MAX(s.dispatched_at) FROM posting_slots s JOIN posting_plans p ON p.plan_key=s.plan_key WHERE p.platform=? AND p.account=? COLLATE NOCASE AND s.dispatched_at IS NOT NULL",
                        arrayOf(account.platform,account.handle)).use { it.moveToFirst();if(it.isNull(0)) 0L else it.getLong(0) }
                    val legacy=legacyDispatchTimes(account.platform,account.handle).maxOrNull() ?: 0L
                    var candidate=maxOf(now, if(maxOf(last,legacy)>0) maxOf(last,legacy)+gap else now)
                    while(candidate<dayEnd && config.quiet(Instant.ofEpochMilli(candidate).atZone(local.zone).toLocalTime())) candidate+=60_000L
                    if(candidate<dayEnd) {
                        db.execSQL("UPDATE posting_slots SET at=? WHERE slot_key=? AND state='PLANNED'",arrayOf(candidate,stale))
                        event(plan,"youtube_missed_slot_rescheduled",JSONObject().put("slot",stale)
                            .put("rescheduled_at",candidate).put("reason","No upload was dispatched; recovered within today's schedule and posting limits"),now)
                    }
                }
            } else {
                db.execSQL("UPDATE posting_slots SET state='MISSED' WHERE plan_key=? AND state='PLANNED' AND at<?",arrayOf(plan,maxOf(startedAt,now-60_000L)))
            }
            val slot=db.rawQuery("SELECT slot_key,at FROM posting_slots WHERE plan_key=? AND state='PLANNED' AND at<=? ORDER BY at LIMIT 1",arrayOf(plan,now.toString())).use {
                if(it.moveToFirst()) PostingSlot(plan,it.getString(0),it.getLong(1),account) else null
            } ?: run { db.setTransactionSuccessful();return null }
            // A prior upload can finish late enough to leave a few seconds of
            // minimum-gap wait at the next saved timestamp. Keep only that still
            // unclaimed slot PLANNED when the gap ends within its original 60s
            // claim window. Never reopen a skipped/settled slot or extend a window.
            val gap=planConfig(plan)!!.effectiveMinGapMinutes*60_000L
            val last=db.rawQuery("SELECT MAX(s.dispatched_at) FROM posting_slots s JOIN posting_plans p ON p.plan_key=s.plan_key WHERE p.platform=? AND p.account=? COLLATE NOCASE AND s.dispatched_at IS NOT NULL",
                arrayOf(account.platform,account.handle)).use { it.moveToFirst();if(it.isNull(0)) 0L else it.getLong(0) }
            val latest=maxOf(last,legacyDispatchTimes(account.platform,account.handle).maxOrNull() ?: 0L)
            if(latest>0 && now-latest<gap && latest+gap<=slot.at+60_000L) {
                event(plan,"daily_posting_waiting_for_gap",JSONObject().put("slot",slot.id)
                    .put("scheduled_at",slot.at).put("eligible_at",latest+gap),now)
                db.setTransactionSuccessful();return null
            }
            db.execSQL("UPDATE posting_slots SET state='CLAIMED' WHERE slot_key=? AND state='PLANNED'",arrayOf(slot.id))
            db.setTransactionSuccessful()
            return slot
        } finally { db.endTransaction() }
    }
    private fun planConfig(key: String)=db.rawQuery("SELECT config FROM posting_plans WHERE plan_key=?",arrayOf(key)).use { if(it.moveToFirst()) parseConfig(JSONObject(it.getString(0))) else null }
    /** Must run before irreversible dispatch, not just when the slot is proposed. */
    @Synchronized fun permit(item: WorkItem, dispatch: Boolean=false, now: Long=System.currentTimeMillis()): String? {
        val p=item.payload;val plan=p.optString("daily_plan");val slot=p.optString("daily_slot")
        val platform=if(item.kind==WorkKind.YOUTUBE_SHORT_PUBLISH) "youtube" else "tiktok"
        // Recheck mode at the final tap even for work admitted under interval mode.
        // A mode change during rendering must not leak an unscheduled publication.
        if(plan.isBlank()) {
            if(mode(platform)=="daily" && p.optString("promote_campaign_id").isBlank()) return "Unscheduled publishing held while daily mode is selected"
            if(platform != "tiktok") return null
            val selected = tikTokHandle()
            val account = storedSettingsAccount(platform, selected) ?: return null // legacy unbound settings
            if(p.optString("posting_account").isNotBlank() && (!p.optString("posting_account").equals(selected, true) ||
                    p.optString("posting_shop") != account.shop)) return "Interval posting account or shop changed"
            val (intervalMinutes, dailyCap) = intervalPolicy() ?: return "Interval policy unavailable; no post dispatched"
            val interval = intervalMinutes.coerceIn(10L,480L)*60_000L
            val legacy = intervalDispatchTimes(platform, selected, item.dedupeKey)
            val last = db.rawQuery("SELECT MAX(s.dispatched_at) FROM posting_slots s JOIN posting_plans p ON p.plan_key=s.plan_key WHERE p.platform=? AND p.account=? COLLATE NOCASE AND s.dispatched_at IS NOT NULL",
                arrayOf(platform,selected)).use { it.moveToFirst(); if(it.isNull(0)) 0L else it.getLong(0) }
            val latest = maxOf(last,legacy.maxOrNull() ?: 0L)
            if(latest > 0 && now-latest < interval) return "Minimum account post interval not reached"
            val local = Instant.ofEpochMilli(now).atZone(ZoneId.of(config(account).timezone))
            val start = local.toLocalDate().atStartOfDay(local.zone).toInstant().toEpochMilli()
            val end = local.toLocalDate().plusDays(1).atStartOfDay(local.zone).toInstant().toEpochMilli()
            val plannedDispatches = db.rawQuery("SELECT COUNT(*) FROM posting_slots s JOIN posting_plans p ON p.plan_key=s.plan_key WHERE p.platform=? AND p.account=? COLLATE NOCASE AND s.dispatched_at>=? AND s.dispatched_at<?",
                arrayOf(platform,selected,start.toString(),end.toString())).use { it.moveToFirst(); it.getInt(0) }
            if(plannedDispatches+legacy.count { it>=start && it<end } >= dailyCap.coerceIn(1,144))
                return "Interval daily dispatch cap reached, including earlier planned posts"
            return null
        }
        val config=planConfig(plan) ?: return "Daily plan missing; no post dispatched"
        val account=db.rawQuery("SELECT platform,account,shop,day,paused FROM posting_plans WHERE plan_key=?",arrayOf(plan)).use {
            if(!it.moveToFirst()) return "Daily plan unavailable"
            if(it.getInt(4)!=0) return "Account paused for this day"
            listOf(it.getString(0),it.getString(1),it.getString(2),it.getString(3))
        }
        val selected=if(platform=="tiktok") tikTokHandle() else co.sanaa.agent.core.shorts.ShortsSettings(context).channel
        if(!selected.equals(account[1],true)) return "Owner selected a different account; stale opportunity held"
        if(mode(account[0])!="daily" || account[0]!=platform || p.optString("posting_platform")!=platform || !account[1].equals(p.optString("posting_account"),true) || account[2]!=p.optString("posting_shop")) return "Posting mode or account changed"
        val local=Instant.ofEpochMilli(now).atZone(ZoneId.of(config.timezone))
        if(local.toLocalDate().toString()!=account[3] || config.quiet(local.toLocalTime())) return "Outside this plan's allowed day or quiet window"
        val at=db.rawQuery("SELECT at,state,settled FROM posting_slots WHERE slot_key=? AND plan_key=?",arrayOf(slot,plan)).use {
            if(!it.moveToFirst() || it.getString(1)!="CLAIMED" || it.getInt(2)!=0) return "Daily opportunity already consumed or cancelled"
            it.getLong(0)
        }
        if(now < at || now-at > 10*60_000) return "Daily opportunity expired outside its bounded recovery window"
        val gap=config.effectiveMinGapMinutes*60_000L
        val hourStart=local.withMinute(0).withSecond(0).withNano(0).toInstant().toEpochMilli()
        val legacy=legacyDispatchTimes(account[0],account[1])
        val last=db.rawQuery("SELECT MAX(s.dispatched_at) FROM posting_slots s JOIN posting_plans p ON p.plan_key=s.plan_key WHERE p.platform=? AND p.account=? COLLATE NOCASE AND s.dispatched_at IS NOT NULL",arrayOf(account[0],account[1])).use { it.moveToFirst();if(it.isNull(0))0L else it.getLong(0) }
        val latest=maxOf(last,legacy.maxOrNull() ?: 0L)
        if(latest>0 && now-latest < gap) return "Minimum account post gap not reached"
        val hourCount=db.rawQuery("SELECT COUNT(*) FROM posting_slots s JOIN posting_plans p ON p.plan_key=s.plan_key WHERE p.platform=? AND p.account=? COLLATE NOCASE AND s.dispatched_at>=? AND s.dispatched_at<?",arrayOf(account[0],account[1],hourStart.toString(),(hourStart+3_600_000).toString())).use { it.moveToFirst();it.getInt(0) }
        if(hourCount+legacy.count { it>=hourStart && it<hourStart+3_600_000 }>=config.hourlyCap) return "Hourly account cap reached"
        val dayStart=local.toLocalDate().atStartOfDay(local.zone).toInstant().toEpochMilli()
        val dayEnd=local.toLocalDate().plusDays(1).atStartOfDay(local.zone).toInstant().toEpochMilli()
        val dailyCount=db.rawQuery("SELECT COUNT(*) FROM posting_slots s JOIN posting_plans p ON p.plan_key=s.plan_key WHERE p.platform=? AND p.account=? COLLATE NOCASE AND s.dispatched_at>=? AND s.dispatched_at<?",arrayOf(account[0],account[1],dayStart.toString(),dayEnd.toString())).use { it.moveToFirst();it.getInt(0) }
        if(dailyCount+legacy.count { it>=dayStart && it<dayEnd }>=config.dailyCeiling) return "Daily account ceiling reached, including prior interval dispatches"
        if(dispatch) db.execSQL("UPDATE posting_slots SET state='DISPATCHED',dispatched_at=? WHERE slot_key=? AND state='CLAIMED'",arrayOf(now,slot))
        return null
    }

    data class PromoteAvailability(val nextAt: Long, val remainingToday: Int, val dailyCap: Int,
        val timezone: String, val dispatchTimes: List<Long>)

    /** Read the same account-wide dispatch history used by the final publisher guard. */
    @Synchronized fun promoteTikTokAvailability(handle: String, now: Long=System.currentTimeMillis()): PromoteAvailability? {
        if(!TikTokActiveProfilePolicy.valid(handle) || !handle.equals(tikTokHandle(),true)) return null
        val account=storedSettingsAccount("tiktok",handle) ?: return null
        val policy=intervalPolicy() ?: return null
        val gap=policy.first.coerceIn(10L,480L)*60_000L
        val zone=ZoneId.of(config(account).timezone)
        val local=Instant.ofEpochMilli(now).atZone(zone)
        val start=local.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        val end=local.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val stored=db.rawQuery("SELECT s.dispatched_at FROM posting_slots s JOIN posting_plans p ON p.plan_key=s.plan_key WHERE p.platform='tiktok' AND p.account=? COLLATE NOCASE AND s.dispatched_at IS NOT NULL",arrayOf(handle))
            .use { c -> buildList { while(c.moveToNext()) add(c.getLong(0)) } }
        val times=stored+intervalDispatchTimes("tiktok",handle,"")
        val cap=policy.second.coerceIn(1,144)
        val remaining=(cap-times.count { it>=start && it<end }).coerceAtLeast(0)
        val last=times.maxOrNull() ?: 0L
        val eligible=maxOf(now,if(last>0) last+gap else now,if(remaining==0) end else now)
        return PromoteAvailability(eligible,remaining,cap,zone.id,times)
    }
    @Synchronized fun promoteTikTokReady(handle: String, now: Long=System.currentTimeMillis()): Boolean =
        promoteTikTokAvailability(handle,now)?.let { it.nextAt<=now && it.remainingToday>0 } == true

    /** Idempotent outcome/back-off. Returns notification only when newly paused. */
    @Synchronized fun outcome(item: WorkItem, status: WorkStatus, reason: String, now: Long=System.currentTimeMillis(), postRef: String=""): String? {
        val p=item.payload;val plan=p.optString("daily_plan");val slot=p.optString("daily_slot")
        if(plan.isBlank() || p.optBoolean("prepare_only")) return null
        db.beginTransaction()
        try {
            val settled=db.rawQuery("SELECT settled FROM posting_slots WHERE slot_key=? AND plan_key=?",arrayOf(slot,plan)).use { !it.moveToFirst() || it.getInt(0)!=0 }
            if(settled) return null
            val config=planConfig(plan) ?: return null
            val warning=Regex("(?i)(captcha|warning|account.{0,20}(block|restrict)|temporar.{0,10}block)").containsMatchIn(reason)
            val failed=status in setOf(WorkStatus.FAILED,WorkStatus.PARTIAL,WorkStatus.ESCALATED) || warning
            val state=if(status==WorkStatus.DONE && !warning) "VERIFIED" else if(reason.contains("Uncertain",true)) "UNCERTAIN" else if(failed) "FAILED" else "SKIPPED"
            db.execSQL("UPDATE posting_slots SET settled=1,state=?,outcome=?,listing_id=?,post_ref=? WHERE slot_key=?",arrayOf(state,reason.take(800),p.optString("listing_id"),postRef,slot))
            var notification: String?=null
            if(failed) {
                db.execSQL("UPDATE posting_plans SET failures=failures+1 WHERE plan_key=?",arrayOf(plan))
                val consecutive=db.rawQuery("SELECT failures FROM posting_plans WHERE plan_key=?",arrayOf(plan)).use { it.moveToFirst();it.getInt(0) }
                val remaining=db.rawQuery("SELECT slot_key FROM posting_slots WHERE plan_key=? AND state IN ('PLANNED','CLAIMED') ORDER BY at",arrayOf(plan)).use { c -> buildList { while(c.moveToNext())add(c.getString(0)) } }
                val paused=consecutive>=config.pauseAfterFailures
                val keep=if(paused)0 else (remaining.size*config.failureKeepFraction).toInt()
                // Spread retained slots across the remaining day; don't only keep a dense early block.
                val retained=if(keep==0) emptySet() else (0 until keep).map { remaining[(it.toDouble()*remaining.size/keep).toInt()] }.toSet()
                remaining.filterNot { it in retained }.forEach { db.execSQL("UPDATE posting_slots SET state=? WHERE slot_key=?",arrayOf(if(paused)"PAUSED" else "BACKOFF",it)) }
                if(paused) { db.execSQL("UPDATE posting_plans SET paused=1 WHERE plan_key=?",arrayOf(plan));notification="${p.optString("posting_account")} paused for the rest of the day after $consecutive failures/warnings. Review $reason" }
                event(plan,"daily_posting_backoff",JSONObject().put("reason",reason.take(800)).put("remaining_before",remaining.size).put("remaining_after",keep).put("consecutive_failures",consecutive).put("paused",paused),now)
            } else if(status==WorkStatus.DONE) db.execSQL("UPDATE posting_plans SET failures=0 WHERE plan_key=?",arrayOf(plan))
            event(plan,"daily_posting_outcome",JSONObject().put("timestamp",now).put("account",p.optString("posting_account"))
                .put("platform",p.optString("posting_platform")).put("shop",p.optString("posting_shop"))
                .put("listing_id",p.optString("listing_id")).put("post_ref",postRef).put("status",state).put("slot",slot),now)
            val totals=db.rawQuery("SELECT requested,planned,(SELECT COUNT(*) FROM posting_slots s WHERE s.plan_key=p.plan_key AND state='VERIFIED') FROM posting_plans p WHERE plan_key=?",arrayOf(plan)).use {
                it.moveToFirst();JSONObject().put("requested",it.getInt(0)).put("planned",it.getInt(1)).put("actual_verified",it.getInt(2))
            }
            event(plan,"daily_posting_daily_totals",totals,now)
            db.setTransactionSuccessful();return notification
        } finally { db.endTransaction() }
    }
    fun summary(account: PostingAccount): JSONObject {
        val rows=JSONArray()
        db.rawQuery("SELECT p.plan_key,p.day,p.requested,p.planned,p.paused,(SELECT COUNT(*) FROM posting_slots s WHERE s.plan_key=p.plan_key AND s.state='VERIFIED') FROM posting_plans p WHERE account_key=? ORDER BY day DESC LIMIT 14",arrayOf(account.key)).use { c -> while(c.moveToNext()) rows.put(JSONObject().put("plan",c.getString(0)).put("day",c.getString(1)).put("requested",c.getInt(2)).put("planned",c.getInt(3)).put("paused",c.getInt(4)!=0).put("actual_verified",c.getInt(5))) }
        return JSONObject().put("mode",mode(account.platform)).put("platform",account.platform).put("account",account.handle).put("shop",account.shop).put("config",configJson(config(account))).put("days",rows)
    }
    fun pendingPauseNotifications(): List<Pair<String,String>> = db.rawQuery("SELECT plan_key,account,day,failures FROM posting_plans WHERE paused=1 AND pause_notified=0",null).use { c ->
        buildList { while(c.moveToNext()) add(c.getString(0) to "${c.getString(1)} paused on ${c.getString(2)} after ${c.getInt(3)} consecutive failures or warnings. Review posting logs before continuing.") }
    }
    fun acknowledgePauseNotification(plan: String) { db.execSQL("UPDATE posting_plans SET pause_notified=1 WHERE plan_key=? AND paused=1",arrayOf(plan)) }
    private fun recoverablePlan(plan: String): Boolean {
        val failures=db.rawQuery("SELECT dispatched_at,state,outcome FROM posting_slots WHERE plan_key=? AND state IN ('FAILED','UNCERTAIN')",arrayOf(plan)).use { c ->
            buildList { while(c.moveToNext()) {
                // Only recover failures proved to have stopped before upload dispatch.
                // Any attempted or uncertain send stays closed to avoid duplicates.
                if(!c.isNull(0) || c.getString(1)=="UNCERTAIN") return false
                val reason = c.getString(2).orEmpty()
                if (reason !in setOf(
                    "TikTok account or shop does not match today's plan; no post dispatched",
                    "TikTok own-profile identity remained unreadable after bounded recovery; no post dispatched"
                )) return false
                add(true)
            } }
        }
        return failures.isNotEmpty()
    }
    /** Reduced plans can exhaust their future opportunities without reaching the pause threshold. */
    private fun recoveryEligible(plan: String, now: Long): Boolean {
        val config = planConfig(plan) ?: return false
        val bound = db.rawQuery("SELECT paused FROM posting_plans WHERE plan_key=?", arrayOf(plan)).use {
            if (!it.moveToFirst()) return false
            it.getInt(0) != 0
        }
        // An older unresolved claim is still an active preparation, regardless
        // of its original timestamp. Identity checks cannot reconcile a send.
        val unresolved = db.rawQuery("SELECT 1 FROM posting_slots WHERE plan_key=? AND state IN ('CLAIMED','DISPATCHED','UNCERTAIN') AND settled=0 LIMIT 1",
            arrayOf(plan)).use { it.moveToFirst() }
        if (unresolved) return false
        if (bound) return true
        val live = db.rawQuery("SELECT 1 FROM posting_slots WHERE plan_key=? AND (state='PLANNED' OR (state IN ('CLAIMED','DISPATCHED') AND settled=0)) AND at>=? LIMIT 1",
            arrayOf(plan, (now-60_000L).toString())).use { it.moveToFirst() }
        if (live) return false
        return db.rawQuery("SELECT 1 FROM posting_slots WHERE plan_key=? AND state='BACKOFF' AND settled=0 AND dispatched_at IS NULL AND at>? LIMIT 1",
            arrayOf(plan, (now+config.effectiveMinGapMinutes*60_000L).toString())).use { it.moveToFirst() }
    }
    /** Local proposals only. Persist probe reservation before offer, so a restart cannot storm. */
    @Synchronized fun recoveryTasks(now: Long=System.currentTimeMillis(), enabled: (String)->Boolean): List<WorkItem> =
        listOf("tiktok", "youtube").flatMap { platform -> recoveryTasks(platform, now, enabled) }

    @Synchronized fun recoveryTasks(platform: String, now: Long=System.currentTimeMillis(), enabled: (String)->Boolean): List<WorkItem> {
        if (platform !in setOf("tiktok", "youtube") || !enabled(platform)) return emptyList()
        val handle = if (platform == "tiktok") tikTokHandle() else co.sanaa.agent.core.shorts.ShortsSettings(context).channel
        val account=boundProposalAccount(platform, handle) ?: return emptyList()
        val plan=ensurePlan(account,now);val config=planConfig(plan) ?: return emptyList()
        if(config.quiet(Instant.ofEpochMilli(now).atZone(ZoneId.of(config.timezone)).toLocalTime())) return emptyList()
        if(!recoveryEligible(plan,now) || !recoverablePlan(plan)) return emptyList()
        db.execSQL("INSERT OR IGNORE INTO posting_recovery(plan_key) VALUES(?)",arrayOf(plan))
        val row=db.rawQuery("SELECT attempts,last_probe,episodes FROM posting_recovery WHERE plan_key=?",arrayOf(plan)).use { it.moveToFirst();Triple(it.getInt(0),it.getLong(1),it.getInt(2)) }
        if(row.first>=6 || row.third>=2 || (row.second>0 && now-row.second<5*60_000L)) return emptyList()
        db.execSQL("UPDATE posting_recovery SET attempts=attempts+1,last_probe=? WHERE plan_key=?",arrayOf(now,plan))
        event(plan,"daily_posting_recovery_probe",JSONObject().put("attempt",row.first+1).put("read_only",true),now)
        return listOf(WorkItem("posting-probe:$plan:${row.first+1}",Domain.INTERNAL,WorkKind.INTERNAL_HEALTH_CHECK,
            JSONObject().put("posting_recovery_plan",plan).put("posting_platform",platform)
                .put("posting_account",account.handle).put("posting_shop",account.shop),
            baseValueKes=30.0,deadline=now+120_000L,urgencyHalfLifeHours=0.05,estimatedScreenSeconds=45,
            requires=setOf(Capability.SCREEN,Capability.NETWORK)))
    }
    /** Two separated fresh checks rebuild remaining unclaimed opportunities. Dispatched work is never replayed. */
    @Synchronized fun recoveryObserved(plan: String, handle: String, shop: String, ready: Boolean, now: Long=System.currentTimeMillis()): Int {
        db.beginTransaction()
        try {
            val bound=db.rawQuery("SELECT account,shop,paused FROM posting_plans WHERE plan_key=?",arrayOf(plan)).use {
                it.moveToFirst() && it.getString(0).equals(handle,true) && it.getString(1)==shop && recoveryEligible(plan,now) }
            val platform=db.rawQuery("SELECT platform FROM posting_plans WHERE plan_key=?",arrayOf(plan)).use {
                if (it.moveToFirst()) it.getString(0) else return 0
            }
            val selectedHandle=if(platform=="tiktok") tikTokHandle() else co.sanaa.agent.core.shorts.ShortsSettings(context).channel
            val selected=boundProposalAccount(platform,selectedHandle)
            val c=planConfig(plan)
            if(!bound || selected?.handle?.equals(handle,true)!=true || selected.shop!=shop || c==null ||
                plan!="daily:${selected.key}:${Instant.ofEpochMilli(now).atZone(ZoneId.of(c.timezone)).toLocalDate()}" || !recoverablePlan(plan)) return 0
            val probe=db.rawQuery("SELECT successes,last_probe,last_observed FROM posting_recovery WHERE plan_key=?",arrayOf(plan)).use {
                if(!it.moveToFirst()) return 0
                if(it.getLong(1)<=it.getLong(2)) return 0
                it.getInt(0) to it.getLong(1) }
            if(now<probe.second || now-probe.second>120_000L) return 0
            db.execSQL("UPDATE posting_recovery SET successes=?,last_observed=? WHERE plan_key=?",arrayOf(if(ready)probe.first+1 else 0,probe.second,plan))
            event(plan,"daily_posting_recovery_observed",JSONObject().put("ready",ready).put("read_only",true),now)
            if(!ready || probe.first+1<2) { db.setTransactionSuccessful();return 0 }
            val future=db.rawQuery("SELECT slot_key FROM posting_slots WHERE plan_key=? AND state IN ('PAUSED','BACKOFF','MISSED','PLANNED') AND settled=0 AND dispatched_at IS NULL ORDER BY at",arrayOf(plan)).use { cur -> buildList { while(cur.moveToNext()) add(cur.getString(0)) } }
            val occupied=db.rawQuery("SELECT dispatched_at FROM posting_slots WHERE plan_key=? AND dispatched_at IS NOT NULL",arrayOf(plan)).use { cur -> buildList { while(cur.moveToNext()) add(cur.getLong(0)) } }
            val replacement=RecoveryPostingPlanner.plan(now,future.size,c,occupied + legacyDispatchTimes(platform,handle))
            val keep=replacement.times.size
            future.forEachIndexed { index,key ->
                if(index<keep) db.execSQL("UPDATE posting_slots SET state='PLANNED',at=? WHERE slot_key=? AND settled=0 AND dispatched_at IS NULL",arrayOf(replacement.times[index],key))
                else db.execSQL("UPDATE posting_slots SET state='BACKOFF' WHERE slot_key=? AND settled=0 AND dispatched_at IS NULL",arrayOf(key))
            }
            if(keep>0) db.execSQL("UPDATE posting_plans SET paused=0,failures=0,pause_notified=0 WHERE plan_key=?",arrayOf(plan))
            db.execSQL("UPDATE posting_recovery SET successes=0,episodes=episodes+1 WHERE plan_key=?",arrayOf(plan))
            event(plan,"daily_posting_recovery_resumed",JSONObject().put("future_restored",keep)
                .put("original_timestamps_retained",false).put("replanned_at",now).put("capacity_shortfall",replacement.shortfall)
                .put("dispatched_receipts_preserved",true),now)
            db.setTransactionSuccessful();return keep
        } finally { db.endTransaction() }
    }
    fun operationalBlockers(now: Long=System.currentTimeMillis()): List<String> = buildList {
        for(platform in listOf("tiktok","youtube")) if(mode(platform)=="daily") {
            prefs.getString("hold:$platform",null)?.let(::add)
            if(platform=="tiktok" && tikTokHandle().isBlank()) add("Choose the exact TikTok account before daily scheduling")
            if(platform=="youtube" && !co.sanaa.agent.core.shorts.ShortsMediaPolicy.validHandle(co.sanaa.agent.core.shorts.ShortsSettings(context).channel)) add("Choose the YouTube channel before daily scheduling")
            val selected=if(platform=="tiktok") tikTokHandle() else co.sanaa.agent.core.shorts.ShortsSettings(context).channel
            db.rawQuery("SELECT account,day,config,failures FROM posting_plans WHERE platform=? AND account=? COLLATE NOCASE AND paused=1",arrayOf(platform,selected)).use { rows ->
                while(rows.moveToNext()) {
                    val zone=ZoneId.of(parseConfig(JSONObject(rows.getString(2))).timezone)
                    if(Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()==rows.getString(1))
                        add("${if(platform=="tiktok") "TikTok" else "YouTube"} ${rows.getString(0)} is paused for the rest of today after ${rows.getInt(3)} failures or warnings. Review posting logs; new daily opportunities resume tomorrow. No catch-up posts.")
                }
            }
        }
    }
}
