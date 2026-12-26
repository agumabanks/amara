package co.sanaa.agent.core.work

import android.content.Context
import co.sanaa.agent.core.WhatsAppIntakeStore
import org.json.JSONObject

/** Local evidence/owner alert only. Never opens a chat, changes work or sends. */
internal class ReplyWaitMonitor(
    private val context: Context,
    private val queue: WorkQueue,
    private val alert: (Int, Long) -> Unit = { count, age ->
        WorkBlockers(context).flag("whatsapp:overdue_inquiries", "WhatsApp unanswered inquiries",
            "$count incoming inquiries remain unresolved beyond 60 seconds; oldest observed age ${age / 1000} seconds.",
            ownerAction = true, action = "Open Work and review waiting or failed replies. Check the original chat before retrying any possible send.")
    },
    private val clear: () -> Unit = {
        WorkBlockers(context).clear("whatsapp:overdue_inquiries", "No monitored inquiry remains overdue; no delivery inferred")
    },
) {
    // Poll consent on every tick so resuming needs no restart. Preserve the
    // original clocks and explicitly attribute long gaps to UNKNOWN.
    internal class Sampling {
        private var lastPaused:Long? = null
        fun intervalMs(enabled:Boolean) = if (enabled) 5_000L else 60_000L
        fun due(enabled:Boolean, elapsed:Long):Boolean {
            if (enabled) { lastPaused=null; return true }
            val last=lastPaused
            if (last!=null && elapsed-last in 0L until intervalMs(false)) return false
            lastPaused=elapsed
            return true
        }
    }

    /** Sampling is deliberately honest: gaps over 15s are UNKNOWN, not attributed
     * to the last observed blocker. Original intake clocks survive rescans/restarts. */
    fun observe(deviceReason: String, now: Long = System.currentTimeMillis(), intervalMs:Long = 5_000L): JSONObject {
        require(deviceReason in DEVICE_REASONS)
        val excluded = mutableSetOf<String>()
        val work = queue.readableDatabase.rawQuery(
            "SELECT dedupe_key,status,not_before,payload,in_flight_until FROM work_items WHERE kind='WA_REPLY_INBOUND'", null
        ).use { c -> buildMap { while (c.moveToNext()) {
            val payload = JSONObject(c.getString(3))
            if (payload.optBoolean("manager_report") || payload.optBoolean("manager_command_candidate")) excluded.add(c.getString(0))
            put(c.getString(0), when {
                c.getString(1) == "OWNER_CLOSED" -> "OWNER_DISPOSITION"
                c.getString(1) == "COMPLETED" -> "OWNER_REVIEW" // Completion alone is not an answer.
                c.getString(1) == "NEEDS_REVIEW" -> "OWNER_REVIEW"
                c.getString(1) == "IN_FLIGHT" -> if (c.isNull(4) || c.getLong(4) >= now) "PROCESSING" else "RECOVERY_REQUIRED"
                c.getLong(2) > now -> when {
                    payload.optLong("owner_takeover_at") > now -> "POLICY_SCHEDULE"
                    payload.optLong("provider_retry_not_before") > now -> "PROVIDER_COOLDOWN"
                    else -> "RETRY_BACKOFF"
                }
                else -> deviceReason
            })
        } } }
        return WhatsAppIntakeStore(context).use { intake ->
            val db = intake.writableDatabase
            db.execSQL("CREATE TABLE IF NOT EXISTS reply_wait_evidence(id TEXT PRIMARY KEY,first_seen INTEGER NOT NULL,message_at INTEGER NOT NULL,state TEXT NOT NULL,state_at INTEGER NOT NULL,last_observed INTEGER NOT NULL,durations TEXT NOT NULL)")
            var count = 0
            var oldest = 0L
            var unreadable = 0
            db.beginTransaction()
            try {
                val pending = "state IN ('RECEIVED','QUEUED','QUEUE_RECORDED','DEFERRED','NEEDS_REVIEW')"
                // Count metadata-only notices inside SQLite instead of copying
                // thousands of identical payloads into the Android cursor.
                unreadable = android.database.DatabaseUtils.longForQuery(db,
                    "SELECT COUNT(*) FROM intake WHERE $pending AND payload='{}'", null).toInt()
                db.rawQuery("SELECT id,first_seen,message_at,state,payload FROM intake WHERE $pending AND payload<>'{}'", null).use { c ->
                    while (c.moveToNext()) {
                        // Unparsed notices carry no author or conversation. Keep them
                        // for review without inventing a waiting customer or a reply.
                        val raw = c.getString(4)
                        val payload = runCatching { JSONObject(raw) }.getOrNull()
                        if (payload == null || !payload.has("is_group")) { unreadable++; continue }
                        if (payload.optBoolean("is_group") || payload.optBoolean("is_missed_call") ||
                            payload.optBoolean("manager_command_candidate")) continue
                        val id = c.getString(0)
                        if (id in excluded) continue
                        val reason = work[id] ?: if (c.getString(3) == "NEEDS_REVIEW") "OWNER_REVIEW" else "ADMISSION_UNKNOWN"
                        val first = c.getLong(1)
                        val previous = db.rawQuery("SELECT state,last_observed,state_at,durations FROM reply_wait_evidence WHERE id=?", arrayOf(id)).use { p ->
                            if (p.moveToFirst()) Triple(p.getString(0), longArrayOf(p.getLong(1), p.getLong(2)), JSONObject(p.getString(3))) else null
                        }
                        val durations = previous?.third ?: JSONObject()
                        if (previous == null && first > 0 && now > first) durations.put("UNKNOWN", now - first)
                        val delta = previous?.let { now - it.second[0] } ?: 0L
                        if (delta > 0) {
                            val bucket = if (delta <= 15_000 && previous?.first == reason) reason else "UNKNOWN"
                            durations.put(bucket, durations.optLong(bucket) + delta)
                        }
                        val stateAt = if (previous?.first == reason && previous.second[0] <= now) previous.second[1] else now
                        db.execSQL("INSERT OR REPLACE INTO reply_wait_evidence VALUES(?,?,?,?,?,?,?)",
                            arrayOf(id, first, c.getLong(2), reason, stateAt, now, durations.toString()))
                        val age = now - first
                        if (reason != "OWNER_DISPOSITION" && first > 0 && age >= 60_000) { count++; oldest = maxOf(oldest, age) }
                    }
                }
                // Retain timing rows after a disposition, without continuing their clock.
                db.execSQL("UPDATE reply_wait_evidence SET state='DISPOSITION_RECORDED',state_at=?,last_observed=? WHERE state!='DISPOSITION_RECORDED' AND id IN (SELECT id FROM intake WHERE state IN ('DELIVERY_VERIFIED','ANSWERED','NO_REPLY_NEEDED','OWNER_ARCHIVED','NON_MESSAGE','HELD_POLICY'))", arrayOf(now, now))
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
            if (count > 0) alert(count, oldest) else clear()
            JSONObject().put("unreadable_notices", unreadable).put("overdue_inquiries", count).put("oldest_observed_age_ms", oldest)
                .put("sampled_at", now).put("sample_interval_ms", intervalMs).put("customer_delivery_inferred", false)
        }
    }

    companion object {
        val DEVICE_REASONS = setOf("OWNER_ACTIVE", "OWNER_PAUSED", "NETWORK_UNAVAILABLE", "DEVICE_BUSY", "ADMISSION_CHECK", "INSPECTION_HOLD")
    }
}
