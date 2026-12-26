package co.sanaa.agent.core.business

import android.content.Context
import co.sanaa.agent.core.AndroidKeystoreCodec
import co.sanaa.agent.core.SecretCodec
import org.json.JSONObject
import java.util.UUID

/** Public marketing draft processing only. Never a posting, messaging or account permission. */
internal class BusinessDraftConsent(context:Context,private val codec:SecretCodec=AndroidKeystoreCodec()) {
    private val prefs=context.getSharedPreferences("business_draft_consent",Context.MODE_PRIVATE)
    data class Scope(val businessId:String,val profileRevision:Int,val factsHash:String,val endpoint:String,val model:String) {
        init {
            require(UUID.fromString(businessId).toString()==businessId && profileRevision>0)
            require(factsHash.matches(Regex("[a-f0-9]{64}")))
            // New generic drafting has one disclosed processor; custom gateways remain unavailable.
            require(endpoint=="https://api.groq.com/openai/v1/chat/completions") { "UNSUPPORTED_DRAFT_PROCESSOR" }
            require(model.matches(Regex("[a-zA-Z0-9_./-]{1,120}")))
        }
    }
    fun generation(id:String):Int=synchronized(lock) {
        require(UUID.fromString(id).toString()==id)
        prefs.getInt("generation:$id",0).also { check(it>=0 && it<Int.MAX_VALUE) { "CONSENT_GENERATION_EXHAUSTED" } }
    }
    /** Internal native authenticated callback only; expectedGeneration captured before confirmation. */
    fun grant(scope:Scope,expectedGeneration:Int,days:Int,now:Long=System.currentTimeMillis()):Int=synchronized(lock) {
        require(days in 1..30 && now>0)
        check(generation(scope.businessId)==expectedGeneration) { "CONSENT_CHANGED_RELOAD" }
        val next=expectedGeneration+1
        val row=scopeJson(scope).put("generation",next).put("approved_at",now)
            .put("valid_until",Math.addExact(now,days*86_400_000L)).put("purpose","PUBLIC_MARKETING_DRAFT")
        val chars=row.toString().toCharArray()
        val encrypted=try { codec.encrypt(BusinessFactArchive.profileKeyAlias(scope.businessId),chars) } finally { chars.fill('\u0000') }
        check(prefs.edit().putString(scope.businessId,JSONObject().put("cipher",encrypted.first).put("iv",encrypted.second).toString())
            .putInt("generation:${scope.businessId}",next).commit()) { "CONSENT_SAVE_FAILED" }
        next
    }
    /** Revoke without needing decryption, network, owner authentication or a healthy provider. */
    fun revoke(id:String):Int=synchronized(lock) {
        val next=generation(id)+1
        check(prefs.edit().remove(id).putInt("generation:$id",next).commit()) { "CONSENT_REVOKE_FAILED" }
        next
    }
    fun permits(scope:Scope,expectedGeneration:Int?=null,now:Long=System.currentTimeMillis()):Boolean=synchronized(lock) {
        runCatching {
            val current=generation(scope.businessId)
            if(expectedGeneration!=null && expectedGeneration!=current)return false
            val encoded=prefs.getString(scope.businessId,null) ?: return false
            val envelope=JSONObject(encoded)
            val chars=codec.decrypt(BusinessFactArchive.profileKeyAlias(scope.businessId),envelope.getString("cipher"),envelope.getString("iv"))
            val row=try { JSONObject(String(chars)) } finally { chars.fill('\u0000') }
            row.getInt("generation")==current && row.getString("purpose")=="PUBLIC_MARKETING_DRAFT" &&
                row.getLong("approved_at") in 1..now && row.getLong("valid_until")>now &&
                scopeJson(scope).keys().asSequence().all { key -> row.get(key)==scopeJson(scope).get(key) }
        }.getOrDefault(false)
    }
    private fun scopeJson(scope:Scope)=JSONObject().put("business_id",scope.businessId).put("profile_revision",scope.profileRevision)
        .put("facts_hash",scope.factsHash).put("endpoint",scope.endpoint).put("model",scope.model)
    companion object { private val lock=Any() }
}
