package co.sanaa.agent.modules

import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import co.sanaa.agent.core.*
import org.json.JSONArray
import org.json.JSONObject

/** Untrusted customer statements, never business policy. Quote values are encrypted;
 * existing conversation/kind/time metadata remains visible in this private database. */
class ConversationKnowledge(context: Context,private val codec:SecretCodec=AndroidKeystoreCodec(),
    private val clock:()->Long=System::currentTimeMillis) : SQLiteOpenHelper(context,"amara_conversation_knowledge.db",null,2),java.io.Closeable {
    override fun onCreate(db:SQLiteDatabase)=db.execSQL("CREATE TABLE facts (chat_key TEXT NOT NULL, kind TEXT NOT NULL, evidence TEXT NOT NULL, updated_at INTEGER NOT NULL, encoding INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(chat_key,kind))")
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) {
        if(oldVersion<2)db.execSQL("ALTER TABLE facts ADD COLUMN encoding INTEGER NOT NULL DEFAULT 0")
    }
    class Unavailable internal constructor():IllegalStateException("CUSTOMER_FACT_MEMORY_UNAVAILABLE")
    private data class Row(val kind:String,val raw:String,val at:Long,val encoding:Int)
    data class Source(val inboundKey:String,val messageAt:Long)
    data class IntakeResult(val recorded:Int=0,val duplicate:Int=0,val stale:Int=0,val invalid:Int=0,val sourceUnavailable:Boolean=false)
    fun learn(chatKey:String,message:String,facts:JSONArray?,source:Source?=null):IntakeResult=synchronized(lock) {
        require(chatKey.isNotBlank() && chatKey.length<=500)
        if(facts==null || facts.length()==0)return@synchronized IntakeResult()
        val now=clock();check(now>0)
        if(source==null || source.inboundKey.isBlank() || source.inboundKey.length>500 || source.messageAt !in 1..now ||
            now-source.messageAt>90L*86400000)return@synchronized IntakeResult(sourceUnavailable=true)
        val db=writableDatabase;db.beginTransaction()
        try {
            var recorded=0;var duplicate=0;var stale=0;var invalid=0
            checkedRows(chatKey,db,now) // never recreate a lost conversation key to conceal another kind's history
            val candidates=linkedMapOf<String,MutableSet<String>>()
            for(i in 0 until minOf(facts.length(),6)) {
                val fact=facts.optJSONObject(i)
                if(fact==null) { invalid++;continue }
                val kind=fact.optString("kind");val quote=fact.optString("evidence").trim()
                if(!validEvidence(kind,quote,message)) { invalid++;continue }
                if(!candidates.getOrPut(kind) { linkedSetOf() }.add(quote)) duplicate++
            }
            for((kind,quotes) in candidates) {
                // Preserve the actual wording between quotes, including "not"
                // and "instead". Array order or last-place mention cannot prove
                // a preference. An oversized/unsafe span is ignored, not inferred.
                val quote=if(quotes.size==1)quotes.single() else message.substring(
                    quotes.minOf {message.indexOf(it)},quotes.maxOf {message.lastIndexOf(it)+it.length})
                if(!validEvidence(kind,quote,message)) {invalid+=quotes.size;continue}
                duplicate+=quotes.size-1
                val prior=db.rawQuery("SELECT evidence,updated_at,encoding FROM facts WHERE chat_key=? AND kind=?",arrayOf(chatKey,kind)).use { cursor ->
                    if(cursor.moveToFirst())Row(kind,cursor.getString(0),cursor.getLong(1),cursor.getInt(2)) else null
                }
                if(prior!=null) {
                    val old=decode(chatKey,prior)
                    if(prior.encoding==2) {
                        if(old.getString("source_work_hash")==digest(source.inboundKey)) {
                            check(old.getLong("source_at")==source.messageAt && old.getString("source_message_hash")==digest(message) && old.getString("evidence")==quote)
                            duplicate++;continue
                        }
                        if(source.messageAt<old.getLong("source_at")) { stale++;continue }
                        if(source.messageAt==old.getLong("source_at")) {
                            check(old.getString("evidence")==quote)
                            duplicate++;continue
                        }
                    } else check(old.getString("evidence")==quote) // legacy event order is unverified
                }
                val raw=encrypt(chatKey,kind,quote,now,"SOURCE_BOUND_CUSTOMER_QUOTE",source,message)
                val values=ContentValues().apply { put("chat_key",chatKey);put("kind",kind);put("evidence",raw);put("updated_at",now);put("encoding",2) }
                check(db.insertWithOnConflict("facts",null,values,SQLiteDatabase.CONFLICT_REPLACE)>0) { "CUSTOMER_FACT_SAVE_UNCONFIRMED" }
                recorded++
            }
            db.setTransactionSuccessful();IntakeResult(recorded,duplicate,stale,invalid)
        } catch(_:Exception) { throw Unavailable() }
        finally { db.endTransaction() }
    }
    fun recall(chatKey:String):String=synchronized(lock) {
        require(chatKey.isNotBlank() && chatKey.length<=500)
        val now=clock();check(now>0)
        val db=writableDatabase;db.beginTransaction()
        try {
            val rows=checkedRows(chatKey,db,now).filter { it.at>=now-90L*86400000 }.take(6)
            val rendered=rows.mapNotNull { row ->
                check(row.at in 1..now) { "CUSTOMER_FACT_CLOCK_UNCERTAIN" }
                val payload=decode(chatKey,row)
                if(row.encoding==0) {
                    val encrypted=encrypt(chatKey,row.kind,payload.getString("evidence"),row.at,"LEGACY_UNAUTHENTICATED_QUOTE")
                    val values=ContentValues().apply { put("evidence",encrypted);put("encoding",1) }
                    check(db.update("facts",values,"chat_key=? AND kind=? AND evidence=? AND updated_at=? AND encoding=0",
                        arrayOf(chatKey,row.kind,row.raw,row.at.toString()))==1) { "CUSTOMER_FACT_MIGRATION_CHANGED" }
                }
                if(row.encoding==2 && payload.getLong("source_at")<now-90L*86400000)return@mapNotNull null
                val status=when {
                    payload.getString("source")=="LEGACY_UNAUTHENTICATED_QUOTE" -> "legacy quote; original provenance unverified"
                    row.encoding!=2 -> "original message time unverified"
                    else -> "customer-reported; not an approved business fact"
                }
                "${row.kind} ($status): ${payload.getString("evidence")}"
            }.joinToString("\n")
            db.setTransactionSuccessful();rendered
        } catch(_:Exception) { throw Unavailable() }
        finally { db.endTransaction() }
    }
    private fun checkedRows(chatKey:String,db:SQLiteDatabase,now:Long):List<Row> {
        val rows=db.rawQuery("SELECT kind,evidence,updated_at,encoding FROM facts WHERE chat_key=? ORDER BY updated_at DESC LIMIT 8",arrayOf(chatKey)).use { cursor -> buildList {
            while(cursor.moveToNext())add(Row(cursor.getString(0),cursor.getString(1),cursor.getLong(2),cursor.getInt(3)))
        } }
        check(rows.size<=kinds.size)
        rows.forEach { check(it.at in 1..now);decode(chatKey,it) }
        return rows
    }
    private fun isEnvelope(raw:String):Boolean {
        if(!raw.trimStart().startsWith("{"))return false
        val obj=runCatching { JSONObject(raw) }.getOrNull() ?: return false
        return obj.has("customer_fact_envelope") || obj.has("cipher") || obj.has("iv")
    }
    private fun decode(chatKey:String,row:Row):JSONObject {
        check(row.raw.length<=4096 && row.kind in kinds && row.at>0 && row.encoding in 0..2)
        if(row.encoding==0) {
            check(!isEnvelope(row.raw))
            check(validEvidence(row.kind,row.raw,row.raw))
            return payload(chatKey,row.kind,row.raw,row.at,"LEGACY_UNAUTHENTICATED_QUOTE")
        }
        val envelope=JSONObject(row.raw)
        check(envelope.keys().asSequence().toSet()==setOf("customer_fact_envelope","cipher","iv") && envelope.get("customer_fact_envelope")==1)
        val chars=codec.decrypt(alias(chatKey),envelope.getString("cipher"),envelope.getString("iv"))
        try {
            check(chars.size<=2048)
            val value=JSONObject(String(chars))
            val expected=setOf("scope_hash","kind","evidence","updated_at","source") +
                if(row.encoding==2)setOf("source_at","source_work_hash","source_message_hash") else emptySet()
            check(value.keys().asSequence().toSet()==expected)
            check(value.getString("scope_hash")==digest(chatKey) && value.getString("kind")==row.kind &&
                (value.get("updated_at") is Long || value.get("updated_at") is Int) && value.getLong("updated_at")==row.at)
            if(row.encoding==2) {
                check(value.getString("source")=="SOURCE_BOUND_CUSTOMER_QUOTE" &&
                    (value.get("source_at") is Long || value.get("source_at") is Int) && value.getLong("source_at") in 1..row.at && row.at-value.getLong("source_at")<=90L*86400000)
                for(field in listOf("source_work_hash","source_message_hash"))check(value.getString(field).matches(Regex("[a-f0-9]{64}")))
            } else check(value.getString("source") in setOf("EXACT_CURRENT_MESSAGE_QUOTE","LEGACY_UNAUTHENTICATED_QUOTE"))
            check(validEvidence(row.kind,value.getString("evidence"),value.getString("evidence")))
            return value
        } finally { chars.fill('\u0000') }
    }
    private fun payload(chatKey:String,kind:String,quote:String,at:Long,source:String,stamp:Source?=null,message:String?=null)=JSONObject().put("scope_hash",digest(chatKey))
        .put("kind",kind).put("evidence",quote).put("updated_at",at).put("source",source).also {
            if(stamp!=null) { check(message!=null);it.put("source_at",stamp.messageAt).put("source_work_hash",digest(stamp.inboundKey)).put("source_message_hash",digest(message)) }
        }
    private fun encrypt(chatKey:String,kind:String,quote:String,at:Long,source:String,stamp:Source?=null,message:String?=null):String {
        val plain=payload(chatKey,kind,quote,at,source,stamp,message).toString();val chars=plain.toCharArray()
        val encrypted=try { codec.encrypt(alias(chatKey),chars) } finally { chars.fill('\u0000') }
        val envelope=JSONObject().put("customer_fact_envelope",1).put("cipher",encrypted.first).put("iv",encrypted.second).toString()
        check(envelope.length<=4096)
        check(decode(chatKey,Row(kind,envelope,at,if(stamp==null)1 else 2)).toString()==JSONObject(plain).toString()) { "CUSTOMER_FACT_ENCRYPTION_UNCONFIRMED" }
        return envelope
    }
    private fun alias(chatKey:String)="amara_customer_facts_"+digest(chatKey)
    companion object {
        private val lock=Any()
        private fun digest(value:String)=java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        private val kinds=setOf("product_interest","service_interest","delivery_area","language","contact_preference","size_colour","budget")
        fun validEvidence(kind:String,evidence:String,message:String):Boolean=kind in kinds && evidence.length in 3..180 && message.contains(evidence) &&
            !Regex("(?i)\\b(pin|password|passcode|otp|secret|token|api.?key)\\b").containsMatchIn(evidence) &&
            !PromptInjectionGuard.blocksSideEffects(PromptInjectionGuard.scan(TrustedContent.message(evidence)))
    }
}
