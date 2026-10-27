package co.sanaa.agent.core

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import co.sanaa.agent.modules.WhatsAppInbound
import org.json.JSONObject

/** Notification receipt is separate from admission and delivery. Unscoped intake
 * never grants a shop identity, send permission, or historical replay authority. */
class WhatsAppIntakeStore(context: Context) :
    SQLiteOpenHelper(context, "amara_whatsapp_intake.db", null, 1), java.io.Closeable {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE intake(id TEXT PRIMARY KEY, notification_key TEXT NOT NULL, first_seen INTEGER NOT NULL, message_at INTEGER NOT NULL, state TEXT NOT NULL, reason TEXT NOT NULL, payload TEXT NOT NULL, updated_at INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX intake_state ON intake(state,first_seen)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /** Screen recovery already has a governed work identity. Retain its original
     * clocks for attention monitoring without copying customer message content. */
    @Synchronized fun retainWorkReference(item: co.sanaa.agent.core.work.WorkItem) {
        val p = item.payload
        require(item.kind == co.sanaa.agent.core.work.WorkKind.WA_REPLY_INBOUND && p.optBoolean("inbound") &&
            (p.optBoolean("trusted_whatsapp_notification") || p.optBoolean("verified_origin_screen")))
        val observed = p.optLong("inbound_observed_at").takeIf { it > 0 } ?: item.createdAt
        val metadata = JSONObject().put("is_group", p.optBoolean("is_group"))
            .put("is_missed_call", p.optBoolean("is_missed_call"))
            .put("conversation_identity", p.optString("conversation_identity"))
        writableDatabase.execSQL("INSERT OR IGNORE INTO intake VALUES(?,?,?,?,'RECEIVED','governed_work_reference',?,?)",
            arrayOf<Any>(item.dedupeKey, ContentHashing.hash(item.dedupeKey), observed,
                p.optLong("inbound_message_at"), metadata.toString(), observed))
    }

    @Synchronized fun received(inbound: WhatsAppInbound, notificationKey: String, now: Long): String {
        val id = "wa-inbound:${ContentHashing.hash(inbound.signature)}"
        val payload = JSONObject().put("sender", inbound.sender).put("message", if (inbound.isGroup) "[Group content requires listening permission]" else Redactor.redactCredentialShapes(inbound.message))
            .put("conversation", inbound.conversation).put("conversation_identity", inbound.conversationIdentity)
            .put("is_group", inbound.isGroup).put("is_missed_call", inbound.isMissedCall)
        writableDatabase.execSQL("INSERT OR IGNORE INTO intake VALUES(?,?,?,?,'RECEIVED','awaiting_admission',?,?)",
            arrayOf<Any>(id, ContentHashing.hash(notificationKey), now, inbound.messageTimestamp, payload.toString(), now))
        return id
    }

    /** Record notifications the parser cannot turn into a customer request too.
     * Metadata only: summaries and owner-message echoes are not customer inquiries. */
    fun unparsed(notificationKey: String, postedAt: Long, reason: String, now: Long) {
        val id = "wa-notice:${ContentHashing.hash("$notificationKey:$postedAt:$reason")}"
        writableDatabase.execSQL("INSERT OR IGNORE INTO intake VALUES(?,?,?,?,?,?,?,?)",
            arrayOf<Any>(id, ContentHashing.hash(notificationKey), now, postedAt,
                when(reason) {
                    "grouped_notification_snapshot" -> "SUMMARY"
                    "owner_message_echo", "non_customer_notification" -> "NON_MESSAGE"
                    else -> "NEEDS_REVIEW"
                }, reason, "{}", now))
    }

    @Synchronized fun disposition(id: String, state: String, reason: String, now: Long = System.currentTimeMillis()) {
        require(state in setOf("QUEUED", "QUEUE_RECORDED", "DEFERRED", "HELD_POLICY", "NEEDS_REVIEW", "NON_MESSAGE", "DELIVERY_VERIFIED", "ANSWERED", "NO_REPLY_NEEDED"))
        writableDatabase.execSQL("""UPDATE intake SET state=?,reason=?,updated_at=? WHERE id=?
            AND state NOT IN ('DELIVERY_VERIFIED','ANSWERED','NO_REPLY_NEEDED','OWNER_ARCHIVED')
            AND NOT (state='NEEDS_REVIEW' AND ?='QUEUE_RECORDED')""",
            arrayOf<Any>(state, reason, now, id, state))
    }
    /** Retain event identities and payloads; retirement is not an answered/delivered claim. */
    @Synchronized fun archiveBefore(cutoff: Long, now: Long): Int = writableDatabase.compileStatement(
        "UPDATE intake SET state='OWNER_ARCHIVED',reason='owner_retired_no_delivery_claim',updated_at=? WHERE first_seen<? AND updated_at<? AND state IN ('RECEIVED','NEEDS_REVIEW','HELD_POLICY','DEFERRED','QUEUED','QUEUE_RECORDED')"
    ).use { it.bindLong(1,now); it.bindLong(2,cutoff); it.bindLong(3,cutoff); it.executeUpdateDelete() }
    fun state(id: String): String? = readableDatabase.rawQuery("SELECT state FROM intake WHERE id=?", arrayOf(id))
        .use { if (it.moveToFirst()) it.getString(0) else null }

    /** Hashed identities and timing only; no conversation bodies or names. */
    fun waitEvidence(): org.json.JSONArray {
        val result = org.json.JSONArray()
        val exists = readableDatabase.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='reply_wait_evidence'", null).use { it.moveToFirst() }
        if (!exists) return result
        readableDatabase.rawQuery("SELECT id,first_seen,message_at,state,state_at,last_observed,durations FROM reply_wait_evidence ORDER BY first_seen DESC LIMIT 1000", null).use { c ->
            while (c.moveToNext()) result.put(JSONObject().put("key", ContentHashing.hash(c.getString(0)))
                .put("observed_at", c.getLong(1)).put("message_at", c.getLong(2)).put("state", c.getString(3))
                .put("state_observed_at", c.getLong(4)).put("last_sample_at", c.getLong(5))
                .put("sampled_durations_ms", JSONObject(c.getString(6))))
        }
        return result
    }

    /** A disappeared notification cannot be reopened from an invented route.
     * Keep interrupted admission visible; never send from this journal. */
    fun reviewInterrupted(now: Long): Int {
        val values = android.content.ContentValues().apply {
            put("state", "NEEDS_REVIEW"); put("reason", "admission_interrupted_no_verified_live_route"); put("updated_at", now)
        }
        return writableDatabase.update("intake", values, "state='RECEIVED' AND first_seen<?", arrayOf((now-120_000L).toString()))
    }
    fun attentionLabels(): List<String> = readableDatabase.rawQuery(
        "SELECT payload,reason FROM intake WHERE state IN ('RECEIVED','NEEDS_REVIEW','HELD_POLICY') ORDER BY first_seen DESC LIMIT 5", null).use { cursor ->
        buildList { while (cursor.moveToNext()) {
            val payload = runCatching { JSONObject(cursor.getString(0)) }.getOrElse { JSONObject() }
            add(payload.optString("conversation").ifBlank { payload.optString("sender") }
                .ifBlank { "Unreadable WhatsApp notification" }.take(60))
        } }
    }
    fun needsAttention(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM intake WHERE state IN ('RECEIVED','NEEDS_REVIEW','HELD_POLICY')", null)
        .use { it.moveToFirst(); it.getInt(0) }
}
