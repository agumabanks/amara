package co.sanaa.agent.core.work

import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject

/** Durable admission overflow, never a delivery receipt or an authorization. */
object InboundAdmissionBacklog {
    fun createTables(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS inbound_admission_backlog (
            dedupe_key TEXT PRIMARY KEY, item TEXT NOT NULL, observed_at INTEGER NOT NULL,
            status TEXT NOT NULL DEFAULT 'WAITING', reason TEXT NOT NULL DEFAULT '')""")
        db.execSQL("CREATE INDEX IF NOT EXISTS inbound_admission_time ON inbound_admission_backlog(status,observed_at)")
    }
    fun eligible(item: WorkItem) = item.domain == Domain.WHATSAPP &&
        item.kind == WorkKind.WA_REPLY_INBOUND && item.attempt == 0 &&
        item.payload.optBoolean("trusted_whatsapp_notification") && item.payload.optBoolean("inbound")

    fun contains(db: SQLiteDatabase, key: String) = db.rawQuery(
        "SELECT 1 FROM inbound_admission_backlog WHERE dedupe_key=?", arrayOf(key)
    ).use { it.moveToFirst() }

    fun save(db: SQLiteDatabase, item: WorkItem) {
        require(eligible(item))
        val data = JSONObject().put("key", item.dedupeKey).put("payload", item.payload)
            .put("value", item.baseValueKes).put("deadline", item.deadline ?: JSONObject.NULL)
            .put("half_life", item.urgencyHalfLifeHours).put("screen_seconds", item.estimatedScreenSeconds)
            .put("requires", item.requires.joinToString(",")).put("risk", item.riskTier.name)
            .put("created_at", item.createdAt)
        db.execSQL("INSERT OR IGNORE INTO inbound_admission_backlog(dedupe_key,item,observed_at) VALUES(?,?,?)",
            arrayOf<Any>(item.dedupeKey, data.toString(), item.payload.optLong("inbound_observed_at").takeIf { it > 0 } ?: item.createdAt))
    }
    fun waiting(db: SQLiteDatabase): List<Pair<String, WorkItem?>> = db.rawQuery(
        "SELECT dedupe_key,item FROM inbound_admission_backlog WHERE status='WAITING' ORDER BY observed_at,dedupe_key LIMIT 50", null
    ).use { c -> buildList {
        while(c.moveToNext()) {
            val key = c.getString(0)
            val item = runCatching {
                val j = JSONObject(c.getString(1))
                require(j.getString("key") == key)
                WorkItem(key, Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND, j.getJSONObject("payload"),
                    j.getDouble("value"), if(j.isNull("deadline")) null else j.getLong("deadline"),
                    j.getDouble("half_life"), j.getInt("screen_seconds"),
                    j.getString("requires").split(",").filter { it.isNotBlank() }.map { Capability.valueOf(it) }.toSet(),
                    RiskTier.valueOf(j.getString("risk")), j.getLong("created_at"), 0)
            }.getOrNull()
            add(key to item)
        }
    } }
    fun remove(db: SQLiteDatabase, key: String) {
        db.delete("inbound_admission_backlog", "dedupe_key=?", arrayOf(key))
    }
    fun hold(db: SQLiteDatabase, key: String, reason: String) {
        db.execSQL("UPDATE inbound_admission_backlog SET status='NEEDS_REVIEW',reason=? WHERE dedupe_key=?",
            arrayOf(reason, key))
    }
    fun summary(db: SQLiteDatabase): Map<String, Int> {
        var waiting = 0; var review = 0
        db.rawQuery("SELECT status,COUNT(*) FROM inbound_admission_backlog GROUP BY status", null).use {
            while(it.moveToNext()) if(it.getString(0) == "WAITING") waiting = it.getInt(1) else if(it.getString(0) == "NEEDS_REVIEW") review += it.getInt(1)
        }
        return mapOf("waiting" to waiting, "needsReview" to review)
    }
    fun reviews(db: SQLiteDatabase): List<Map<String, Any>> = db.rawQuery(
        "SELECT dedupe_key,item,reason FROM inbound_admission_backlog WHERE status='NEEDS_REVIEW' ORDER BY observed_at LIMIT 100", null
    ).use { c -> buildList {
        while(c.moveToNext()) {
            val payload = runCatching { JSONObject(c.getString(1)).getJSONObject("payload") }.getOrDefault(JSONObject())
            add(mapOf("key" to c.getString(0), "reason" to c.getString(2),
                "conversation" to co.sanaa.agent.core.Redactor.redact(payload.optString("conversation").ifBlank { payload.optString("sender") }).take(160),
                "message" to co.sanaa.agent.core.Redactor.redact(payload.optString("message")).take(500)))
        }
    } }
}
