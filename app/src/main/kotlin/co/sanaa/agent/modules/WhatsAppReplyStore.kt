package co.sanaa.agent.modules

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

/** Immutable draft per inbound event: process restarts cannot change a pending send. */
class WhatsAppReplyStore(context: Context) : SQLiteOpenHelper(context, "amara_reply_drafts.db", null, 1), java.io.Closeable {
    override fun onCreate(db: SQLiteDatabase) = db.execSQL("CREATE TABLE drafts (event_key TEXT PRIMARY KEY, payload TEXT NOT NULL, created_at INTEGER NOT NULL)")
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    fun get(key: String): JSONObject? = readableDatabase.rawQuery("SELECT payload FROM drafts WHERE event_key=?", arrayOf(key)).use {
        if (it.moveToFirst()) JSONObject(it.getString(0)) else null
    }
    /** Replace preparation only after the caller proves no original effect.
     * Every superseded payload remains durable; a concurrent change wins. */
    @Synchronized fun reviseUnsent(key: String, expected: JSONObject, replacement: JSONObject,
        permitted: () -> Boolean, now: Long = System.currentTimeMillis()): Boolean {
        if (key.isBlank() || !WhatsAppReplyDraftPolicy.usable(expected) ||
            !WhatsAppReplyDraftPolicy.usable(replacement) ||
            replacement.optString("draft_context_hash").isBlank() ||
            expected.optString("draft_context_hash") == replacement.optString("draft_context_hash")) return false
        val db = writableDatabase
        db.execSQL("CREATE TABLE IF NOT EXISTS draft_revisions (event_key TEXT NOT NULL, revision INTEGER NOT NULL, payload TEXT NOT NULL, created_at INTEGER NOT NULL, superseded_at INTEGER NOT NULL, PRIMARY KEY(event_key,revision))")
        db.beginTransaction()
        try {
            val current = db.rawQuery("SELECT payload,created_at FROM drafts WHERE event_key=?",arrayOf(key)).use {
                if (!it.moveToFirst()) null else it.getString(0) to it.getLong(1)
            } ?: return false
            if (JSONObject(current.first).toString() != expected.toString()) return false
            val count = db.rawQuery("SELECT COUNT(*) FROM draft_revisions WHERE event_key=?",arrayOf(key)).use {
                it.moveToFirst(); it.getInt(0)
            }
            if (count >= 2 || !permitted()) return false
            db.execSQL("INSERT INTO draft_revisions VALUES(?,?,?,?,?)",
                arrayOf(key,count+1,current.first,current.second,now))
            val changed = db.compileStatement("UPDATE drafts SET payload=?,created_at=? WHERE event_key=? AND payload=?").use {
                it.bindString(1,replacement.toString()); it.bindLong(2,now)
                it.bindString(3,key); it.bindString(4,current.first); it.executeUpdateDelete()==1
            }
            if (!changed) return false
            db.setTransactionSuccessful()
            return true
        } finally { db.endTransaction() }
    }

    @Synchronized fun bind(key: String, payload: JSONObject): JSONObject {
        require(key.isNotBlank())
        require(WhatsAppReplyDraftPolicy.usable(payload)) { "Cannot retain an empty customer reply" }
        val raw = readableDatabase.rawQuery("SELECT payload FROM drafts WHERE event_key=?", arrayOf(key)).use { if(it.moveToFirst()) it.getString(0) else null }
        val existing = raw?.let(::JSONObject)
        if (existing != null && !WhatsAppReplyDraftPolicy.usable(existing)) {
            require(WhatsAppReplyDraftPolicy.repairableEmpty(existing)) { "Malformed saved reply requires review; no replacement" }
            // The send path always rejected empty text before dispatch. Repair only
            // that exact empty draft; a useful pending/uncertain draft is immutable.
            writableDatabase.execSQL("UPDATE drafts SET payload=?,created_at=? WHERE event_key=? AND payload=?",
                arrayOf<Any>(payload.toString(), System.currentTimeMillis(), key, requireNotNull(raw)))
        }
        writableDatabase.execSQL("INSERT OR IGNORE INTO drafts VALUES (?, ?, ?)", arrayOf<Any>(key, payload.toString(), System.currentTimeMillis()))
        return requireNotNull(get(key))
    }
}
