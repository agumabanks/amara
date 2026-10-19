package co.sanaa.agent.core.work

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject
import java.util.UUID

/** Bounded device-health samples. Payloads contain only the backend heartbeat allowlist. */
class HealthSnapshotOutbox(context: Context) : SQLiteOpenHelper(context, "amara_health_outbox.db", null, 1), java.io.Closeable {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE samples (id TEXT PRIMARY KEY, captured_at INTEGER NOT NULL, payload TEXT NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized fun enqueue(payload: JSONObject, now: Long = System.currentTimeMillis()): String {
        val safe = JSONObject()
        FIELDS.forEach { key -> if (payload.has(key) && !payload.isNull(key)) safe.put(key, payload.get(key)) }
        payload.optJSONArray("operational_alerts")?.let { alerts ->
            val filtered=org.json.JSONArray()
            for(i in 0 until minOf(alerts.length(),12)) {
                val row=alerts.optJSONObject(i) ?: continue
                if(!runCatching { UUID.fromString(row.getString("issue_id")) }.isSuccess ||
                    row.optString("status") !in setOf("open","resolved") ||
                    !row.optString("kind").matches(Regex("[A-Z_]{2,80}")) ||
                    !row.optString("reason_code").matches(Regex("[A-Z_]{2,80}")) ||
                    !runCatching { java.time.Instant.parse(row.getString("last_seen")) }.isSuccess) continue
                filtered.put(JSONObject().put("issue_id",row.getString("issue_id")).put("kind",row.getString("kind"))
                    .put("reason_code",row.getString("reason_code")).put("status",row.getString("status"))
                    .put("count",row.optInt("count").coerceIn(0,1000000)).put("last_seen",row.getString("last_seen")))
            }
            safe.put("operational_alerts",filtered)
        }
        val id = UUID.randomUUID().toString()
        safe.put("sample_id", id).put("observed_at", java.time.Instant.ofEpochMilli(now).toString())
        writableDatabase.beginTransaction()
        try {
            writableDatabase.insertOrThrow("samples", null, ContentValues().apply {
                put("id", id); put("captured_at", now); put("payload", safe.toString())
            })
            // Keep the newest 1,440 samples (30 days at a 30-minute cadence).
            writableDatabase.execSQL("DELETE FROM samples WHERE id IN (SELECT id FROM samples ORDER BY captured_at DESC, rowid DESC LIMIT -1 OFFSET 1440)")
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
        return id
    }

    @Synchronized fun pending(limit: Int = 8): List<Pair<String, JSONObject>> = readableDatabase.rawQuery(
        "SELECT id,payload FROM samples ORDER BY captured_at, rowid LIMIT ?", arrayOf(limit.coerceIn(1, 50).toString()),
    ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0) to JSONObject(cursor.getString(1))) } }

    @Synchronized fun acknowledge(id: String) { writableDatabase.delete("samples", "id=?", arrayOf(id)) }
    @Synchronized fun clear() { writableDatabase.delete("samples", null, null) }
    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM samples", null).use { it.moveToFirst(); it.getInt(0) }

    companion object {
        private val FIELDS = setOf("agent_version", "uptime_ms", "accessibility_bound", "pending_tasks",
            "battery_level", "is_charging", "network_state", "remote_command_revision", "remote_work_paused", "system_lockout")
    }
}
