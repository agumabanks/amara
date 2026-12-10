package co.sanaa.agent.core.shorts

import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

/** Separate durable queue. Uncertain dispatch is never made eligible again. */
class ShortsQueue(context: Context) : SQLiteOpenHelper(context, "shorts_queue.db", null, 1), java.io.Closeable {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE shorts (source TEXT PRIMARY KEY,payload TEXT NOT NULL,state TEXT NOT NULL,at INTEGER NOT NULL,detail TEXT NOT NULL,source_kind TEXT NOT NULL DEFAULT 'tiktok_export')")
        db.execSQL("CREATE INDEX idx_shorts_pending ON shorts(state,source_kind,at)")
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit
    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        // Additive migration keeps SQLite user_version=1. The installed legacy
        // helper can still open this database if an APK rollback is needed.
        if (!db.isReadOnly) {
            val hasSourceKind = db.rawQuery("PRAGMA table_info(shorts)", null).use { columns ->
                val name = columns.getColumnIndexOrThrow("name")
                var found = false
                while (columns.moveToNext()) if (columns.getString(name) == "source_kind") found = true
                found
            }
            if (!hasSourceKind) {
                db.execSQL("ALTER TABLE shorts ADD COLUMN source_kind TEXT NOT NULL DEFAULT 'tiktok_export'")
            }
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_shorts_pending ON shorts(state,source_kind,at)")
        }
    }
    enum class Admission { ADDED, ALREADY_RETAINED, FULL }
    fun offer(source: String, payload: JSONObject, sourceKind: String = "tiktok_export"): Admission {
        require(source.isNotBlank() && payload.optString("shop_scope").isNotBlank() && payload.optString("caption").isNotBlank())
        require(sourceKind in setOf("tiktok_export", "catalogue_variant"))
        val db = writableDatabase
        db.beginTransaction()
        try {
        if (sourcePayload(source) != null) return Admission.ALREADY_RETAINED
        // Bound outstanding work, not the lifetime receipt ledger. Completed,
        // uncertain and retired-version exports must remain available as evidence
        // without permanently exhausting admission for newly reviewed artwork.
        val active = db.rawQuery("SELECT payload,source_kind FROM shorts WHERE state='PENDING'", null).use { rows ->
            var count = 0
            while (rows.moveToNext()) {
                val version = runCatching { JSONObject(rows.getString(0)).optJSONObject("ad")?.optString("version") }.getOrNull()
                val retired = rows.getString(1) == "tiktok_export" &&
                    version?.matches(Regex("amara-creative-v[0-9]+")) == true &&
                    version.substringAfterLast('v').toIntOrNull()?.let {
                        it < co.sanaa.agent.modules.AmaraAdSpec.VERSION.substringAfterLast('v').toInt()
                    } == true
                if (!retired) count++
            }
            count
        }
        if (active >= 500) return Admission.FULL
        db.insertOrThrow("shorts", null, ContentValues().apply {
            put("source", source); put("payload", payload.toString()); put("state", "PENDING")
            put("at", System.currentTimeMillis()); put("detail", if (sourceKind == "tiktok_export") "Waiting for export" else "Waiting for catalogue variant")
            put("source_kind", sourceKind)
        })
        db.setTransactionSuccessful()
        return Admission.ADDED
        } finally { db.endTransaction() }
    }
    // Only the legacy path is dispatchable until catalogue rendering and rights
    // checks are implemented. Preserve future variant rows without replaying them.
    fun next(): Pair<String, JSONObject>? = readableDatabase.rawQuery("SELECT source,payload FROM shorts WHERE state='PENDING' AND source_kind='tiktok_export' ORDER BY at ASC,rowid ASC LIMIT 1", null).use {
        if(it.moveToFirst()) it.getString(0) to JSONObject(it.getString(1)) else null
    }
    /** Keep another shop's rows intact while selecting this shop's oldest eligible source. */
    fun nextForShop(scope: String, requiredAdVersion: String? = null, newestFirst: Boolean = false): Pair<String, JSONObject>? {
        if (scope.isBlank()) return null
        return readableDatabase.rawQuery(
            "SELECT source,payload FROM shorts WHERE state='PENDING' AND source_kind='tiktok_export' ORDER BY " +
                if(newestFirst) "at DESC,rowid DESC" else "at ASC,rowid ASC", null
        ).use { rows ->
            var match: Pair<String, JSONObject>? = null
            while (rows.moveToNext()) {
                val payload = runCatching { JSONObject(rows.getString(1)) }.getOrNull() ?: continue
                // Retired immutable exports remain retained, but cannot monopolise
                // future slots ahead of eligible, newly reviewed artwork.
                if (payload.optString("shop_scope") == scope &&
                    (requiredAdVersion == null || payload.optJSONObject("ad")?.optString("version") == requiredAdVersion)) {
                    match = rows.getString(0) to payload
                    break
                }
            }
            match
        }
    }
    fun retainedSources(): List<Pair<String, JSONObject>> = readableDatabase.rawQuery(
        "SELECT source,payload FROM shorts WHERE source_kind='tiktok_export' ORDER BY at DESC,rowid DESC", null).use { rows -> buildList {
            while(rows.moveToNext()) add(rows.getString(0) to JSONObject(rows.getString(1)))
        } }
    fun latestVerifiedSource(memory: co.sanaa.agent.core.AmaraMemory, scope: String? = null): Pair<String, JSONObject>? =
        retainedSources().firstOrNull { (source, payload) -> (scope == null || payload.optString("shop_scope") == scope) && memory.findSideEffectTransaction(source)?.let {
            it.capability == co.sanaa.agent.core.CapabilityIds.POST_TIKTOK &&
                it.state == co.sanaa.agent.core.SideEffectState.VERIFIED
        } == true }

    fun sourcePayload(source: String): JSONObject? = readableDatabase.rawQuery(
        "SELECT payload FROM shorts WHERE source=?",arrayOf(source)).use {
        if(it.moveToFirst()) JSONObject(it.getString(0)) else null
    }
    fun update(source: String, state: String, detail: String) {
        require(state in setOf("PENDING", "HELD", "UNCERTAIN", "VERIFIED", "BLOCKED_POLICY"))
        // A later preparation failure or retry must never erase dispatch evidence.
        writableDatabase.update("shorts", ContentValues().apply { put("state", state); put("detail", detail.take(500)) },
            "source=? AND state NOT IN ('UNCERTAIN','VERIFIED','BLOCKED_POLICY')", arrayOf(source))
    }
    fun parkAll(reason: String): Int = writableDatabase.update("shorts",
        ContentValues().apply { put("state","BLOCKED_POLICY"); put("detail",reason) },
        "state IN ('PENDING','HELD')",null)
    /** Owner-requested recovery only for proven preparation failures with retained exports.
     * The caller also checks the publication ledger and owner-closed work items.
     * Keep a distinct work attempt while retaining the original source identity.
     */
    fun recoverPrepared(scope: String, token: String, eligible: (String) -> Boolean): Int {
        require(scope.isNotBlank() && token.matches(Regex("[0-9]+")))
        val db = writableDatabase
        var count = 0
        db.beginTransaction()
        try {
            val rows = db.rawQuery("SELECT source,payload,detail FROM shorts WHERE state='HELD' AND source_kind='tiktok_export'", null).use { c ->
                buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1), c.getString(2))) }
            }
            for ((source, raw, detail) in rows) {
                val payload = JSONObject(raw)
                if (payload.optString("shop_scope") != scope || !recoverablePreparation(detail) || !eligible(source)) continue
                payload.put("shorts_recovery_token", token)
                count += db.update("shorts", ContentValues().apply {
                    put("state", "PENDING"); put("payload", payload.toString())
                    put("detail", "Owner requested preparation recovery; upload guards will run again")
                }, "source=? AND state='HELD'", arrayOf(source))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return count
    }
    companion object {
        internal fun recoverablePreparation(detail: String): Boolean = detail in setOf(
            "YouTube details_channel could not be verified; no upload dispatched; editor closed",
            "YouTube import could not be verified; no upload dispatched; editor closed",
            "YouTube visibility could not be verified; no upload dispatched; editor closed",
        )
    }
    fun summary(): String = readableDatabase.rawQuery("SELECT state,COUNT(*) FROM shorts GROUP BY state", null).use { c ->
        buildList { while(c.moveToNext()) add("${c.getInt(1)} ${c.getString(0).lowercase()}") }.joinToString(" · ").ifBlank { "No verified TikTok ads queued" }
    }
}
