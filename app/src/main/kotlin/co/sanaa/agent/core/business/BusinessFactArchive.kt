package co.sanaa.agent.core.business

import android.content.Context
import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.SecretCodec
import org.json.JSONObject

/** Encrypted snapshots in the existing artifact revision ledger, not a second fact database. */
internal class BusinessFactArchive(private val context:Context,private val codec:SecretCodec,private val kind:String="business-fact-review") {
    init { require(kind in setOf("business-fact-review","business-marketing-draft","learning-investigation")) }
    data class Reference(val id:Long,val hash:String)
    fun append(profileId:String,snapshot:JSONObject,parent:Long?,now:Long):Reference {
        val plain=snapshot.toString()
        val chars=plain.toCharArray()
        val encrypted=try { codec.encrypt(profileKeyAlias(profileId),chars) } finally { chars.fill('\u0000') }
        val envelope=JSONObject().put("business_fact_envelope",1).put("cipher",encrypted.first).put("iv",encrypted.second).toString()
        // Existing generic artifact insertion trims at20000. Never admit a truncated encrypted envelope.
        require(envelope.length<=19000) { "FACT_REVIEW_TOO_LARGE" }
        val hash=ContentHashing.hash(plain)
        return AmaraMemory(context).use { memory ->
            val db=memory.writableDatabase
            db.beginTransaction()
            try {
                val count=db.rawQuery("SELECT COUNT(*) FROM artifact_revisions WHERE artifact_id=?",arrayOf(artifactId(profileId))).use { it.moveToFirst();it.getInt(0) }
                check(count<100) { "FACT_REVIEW_HISTORY_FULL" }
                val id=memory.insertArtifactRevision(artifactId(profileId),now,if(kind=="business-fact-review") "authenticated-device-owner" else "configured-model-unreviewed",envelope,parent,hash)
                check(id>0)
                db.rawQuery("SELECT spec_json FROM artifact_revisions WHERE id=? AND artifact_id=?",arrayOf(id.toString(),artifactId(profileId))).use {
                    check(it.moveToFirst() && it.getString(0)==envelope) { "FACT_REVIEW_WRITE_UNCONFIRMED" }
                }
                db.setTransactionSuccessful()
                Reference(id,hash)
            } finally { db.endTransaction() }
        }
    }
    fun recent(profileId:String):List<Reference> = AmaraMemory(context).use { memory ->
        memory.readableDatabase.rawQuery("SELECT id,content_hash FROM artifact_revisions WHERE artifact_id=? ORDER BY id DESC LIMIT 10",
            arrayOf(artifactId(profileId))).use { rows -> buildList { while(rows.moveToNext())add(Reference(rows.getLong(0),rows.getString(1))) } }
    }
    fun read(profileId:String,reference:Reference):JSONObject = AmaraMemory(context).use { memory ->
        memory.readableDatabase.rawQuery("SELECT spec_json,content_hash FROM artifact_revisions WHERE id=? AND artifact_id=?",
            arrayOf(reference.id.toString(),artifactId(profileId))).use { row ->
            check(row.moveToFirst() && row.getString(1)==reference.hash) { "FACT_REVIEW_UNAVAILABLE" }
            val envelope=JSONObject(row.getString(0))
            check(envelope.getInt("business_fact_envelope")==1)
            val chars=codec.decrypt(profileKeyAlias(profileId),envelope.getString("cipher"),envelope.getString("iv"))
            try {
                val plain=String(chars)
                check(ContentHashing.hash(plain)==reference.hash) { "FACT_REVIEW_INTEGRITY_FAILED" }
                JSONObject(plain).also { check(it.getString("business_id")==profileId) }
            } finally { chars.fill('\u0000') }
        }
    }
    private fun artifactId(id:String)="$kind:$id"
    companion object {
        fun profileKeyAlias(id:String)="amara_business_draft_$id"

    }
}
