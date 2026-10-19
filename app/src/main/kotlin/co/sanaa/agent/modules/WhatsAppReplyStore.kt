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
