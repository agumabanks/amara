package co.sanaa.agent.core.business

import android.content.Context
import co.sanaa.agent.core.AndroidKeystoreCodec
import co.sanaa.agent.core.SecretCodec
import co.sanaa.agent.core.TerminalShopIdentity
import co.sanaa.agent.core.ContentHashing
import org.json.JSONObject
import java.time.ZoneId
import java.util.Currency
import java.util.UUID

/** Owner-entered drafts only. These records never replace Terminal identity or grant action authority. */
class BusinessProfileStore(private val context: Context, private val codec: SecretCodec = AndroidKeystoreCodec(),
    private val terminalIdentity: () -> TerminalShopIdentity = { TerminalShopIdentity.readFresh(context) }) {
    private val prefs = context.getSharedPreferences("business_profile_drafts", Context.MODE_PRIVATE)

    fun list(): List<JSONObject> = synchronized(lock) {
        ids().sorted().map { read(it) ?: error("PROFILE_UNAVAILABLE") }
    }

    fun read(id: String): JSONObject? = synchronized(lock) {
        requireId(id)
        if(id in deletedIds())return null
        val encoded = prefs.getString(id, null)
        if (encoded == null) {
            check(id !in ids()) { "PROFILE_RECORD_MISSING" }
            return null
        }
        val envelope = JSONObject(encoded)
        val chars = codec.decrypt(alias(id), envelope.getString("cipher"), envelope.getString("iv"))
        try {
            JSONObject(String(chars)).also {
                check(it.getString("business_id") == id && it.getString("state") == "DRAFT") { "PROFILE_INVALID" }
            }
        } finally { chars.fill('\u0000') }
    }

    /** CAS prevents a slow/stale screen from replacing a newer owner correction. */
    fun save(input: JSONObject, expectedRevision: Int): JSONObject = synchronized(lock) {
        require(expectedRevision in 0 until Int.MAX_VALUE) { "PROFILE_REVISION_INVALID" }
        val requested = input.optString("business_id")
        val id = requested.ifBlank { UUID.randomUUID().toString() }
        requireId(id)
        check(id !in deletedIds()) { "PROFILE_DELETED" }
        val previous = read(id)
        check((previous?.getInt("revision") ?: 0) == expectedRevision) { "PROFILE_CHANGED_RELOAD" }
        check(previous != null || expectedRevision == 0) { "PROFILE_MISSING" }
        val all = ids()
        check(id in all || all.size < 10) { "PROFILE_LIMIT" }
        val fields = listOf("public_name", "category", "description", "timezone", "currency", "offerings", "faq", "human_only_topics", "brand_voice")
        val draft = JSONObject().put("schema_version", 1).put("business_id", id)
            .put("revision", expectedRevision + 1).put("state", "DRAFT")
            .put("updated_at", System.currentTimeMillis())
        for (key in fields) {
            require(!input.has(key) || input.get(key) is String) { "PROFILE_FIELD_INVALID" }
            val value=if(key=="brand_voice" && !input.has(key))previous?.optString(key).orEmpty() else input.optString(key)
            if(key=="brand_voice")require(value.length<=6000) { "BRAND_VOICE_TOO_LARGE" }
            draft.put(key, value.trim())
        }
        require(draft.getString("public_name").length in 1..160) { "BUSINESS_NAME_REQUIRED" }
        require(draft.getString("category").length in 1..160) { "BUSINESS_CATEGORY_REQUIRED" }
        ZoneId.of(draft.getString("timezone"))
        Currency.getInstance(draft.getString("currency"))
        draft.put("intake", BusinessIntakePlan.configuration(if (input.has("intake")) input.get("intake") else if (previous?.has("intake") == true) previous.get("intake") else null))
        previous?.optJSONObject("source_binding")?.let { draft.put("source_binding", JSONObject(it.toString())) }
        persist(draft,id,all)
    }

    fun intakePreview(id: String, expectedRevision: Int): JSONObject = synchronized(lock) {
        val profile = read(id) ?: error("PROFILE_MISSING")
        check(profile.getInt("revision") == expectedRevision) { "PROFILE_CHANGED_RELOAD" }
        val scope = BusinessIntakePlan.Context(id, expectedRevision)
        BusinessIntakePlan.preview(BusinessIntakePlan.configuration(if (profile.has("intake")) profile.get("intake") else null), scope, scope)
    }

    /** Read-only signed identity observation. No scope acknowledgement or operational switch. */
    fun importTerminalBusiness(): JSONObject = synchronized(lock) {
        val identity = terminalIdentity()
        val now = System.currentTimeMillis()
        check(identity.expiresAt > now / 1000 && identity.sellerId > 0 && identity.shopId > 0 &&
            identity.name.length in 1..160 && identity.assertion.isNotBlank()) { "TERMINAL_IDENTITY_UNAVAILABLE" }
        list().firstOrNull { it.optJSONObject("source_binding")?.optString("scope") == identity.scope }?.let { return it }
        val all = ids()
        check(all.size < 10) { "PROFILE_LIMIT" }
        val id = UUID.randomUUID().toString()
        val draft = JSONObject().put("schema_version",1).put("business_id",id).put("revision",1)
            .put("state","DRAFT").put("updated_at",now).put("public_name",identity.name)
        for(field in listOf("category","description","timezone","currency","offerings","faq","human_only_topics","brand_voice")) draft.put(field,"")
        draft.put("source_binding",JSONObject().put("source","SIGNED_TERMINAL_OBSERVATION")
            .put("scope",identity.scope).put("observed_public_name",identity.name).put("observed_at",now)
            .put("source_expires_at",identity.expiresAt).put("assertion_hash",ContentHashing.hash(identity.assertion)))
        persist(draft,id,all)
    }

    private fun persist(draft: JSONObject, id: String, all: Set<String>): JSONObject {
        val serialized = draft.toString()
        require(serialized.toByteArray(Charsets.UTF_8).size <= 32_000) { "PROFILE_TOO_LARGE" }
        val chars = serialized.toCharArray()
        val encrypted = try { codec.encrypt(alias(id), chars) } finally { chars.fill('\u0000') }
        check(prefs.edit().putString(id, JSONObject().put("cipher", encrypted.first).put("iv", encrypted.second).toString())
            .putStringSet("ids", all + id).commit()) { "PROFILE_SAVE_FAILED" }
        return JSONObject(draft.toString())
    }

    /** Only the bound native system-owner callback may approve current public data for drafting. */
    internal fun reviewFacts(id:String,expectedRevision:Int,validDays:Int,now:Long=System.currentTimeMillis()):JSONObject=synchronized(lock) {
        require(validDays in 1..90 && now>0)
        val current=read(id) ?: error("PROFILE_MISSING")
        check(current.getInt("revision")==expectedRevision && expectedRevision<Int.MAX_VALUE) { "PROFILE_CHANGED_RELOAD" }
        val fields=JSONObject()
        for(field in publicFactFields) {
            val value=current.optString(field).trim()
            if(value.isNotBlank()) {
                require(!co.sanaa.agent.core.Redactor.containsSecretShape(value)) { "PRIVATE_DATA_NOT_PUBLIC_FACT" }
                fields.put(field,value)
            }
        }
        check(fields.optString("public_name").isNotBlank() && fields.optString("category").isNotBlank() &&
            fields.optString("timezone").isNotBlank() && fields.optString("currency").isNotBlank()) { "PROFILE_INCOMPLETE" }
        ZoneId.of(fields.getString("timezone"))
        Currency.getInstance(fields.getString("currency"))
        val revision=expectedRevision+1
        val until=Math.addExact(now,validDays*86_400_000L)
        val snapshot=JSONObject().put("schema_version",1).put("business_id",id).put("profile_revision",revision)
            .put("approved_at",now).put("valid_until",until).put("method","ANDROID_DEVICE_CREDENTIAL").put("fields",fields)
        val parent=current.optJSONObject("fact_review")?.optLong("artifact_revision")?.takeIf { it>0 }
        val reference=BusinessFactArchive(context,codec).append(id,snapshot,parent,now)
        // Archive candidates are inert until this exact profile reference commits.
        val approved=JSONObject(current.toString()).put("revision",revision).put("updated_at",now)
            .put("fact_review",JSONObject().put("artifact_revision",reference.id).put("hash",reference.hash)
                .put("profile_revision",revision).put("approved_at",now).put("valid_until",until))
        persist(approved,id,ids())
    }

    internal fun draftKnowledge(id:String,expectedRevision:Int,now:Long=System.currentTimeMillis()):JSONObject=synchronized(lock) {
        val current=read(id) ?: return JSONObject().put("status","UNKNOWN").put("reason","PROFILE_MISSING")
        if(current.getInt("revision")!=expectedRevision)return JSONObject().put("status","UNKNOWN").put("reason","PROFILE_CHANGED_RELOAD")
        val review=current.optJSONObject("fact_review")
            ?: return JSONObject().put("status","UNKNOWN").put("reason","OWNER_REVIEW_REQUIRED")
        if(review.optInt("profile_revision")!=expectedRevision || review.optLong("approved_at")>now || review.optLong("valid_until")<=now)
            return JSONObject().put("status","UNKNOWN").put("reason","FACT_REVIEW_EXPIRED_OR_STALE")
        val snapshot=BusinessFactArchive(context,codec).read(id,BusinessFactArchive.Reference(review.getLong("artifact_revision"),review.getString("hash")))
        check(snapshot.getInt("profile_revision")==expectedRevision && snapshot.getLong("approved_at")==review.getLong("approved_at") &&
            snapshot.getLong("valid_until")==review.getLong("valid_until") && snapshot.getString("method")=="ANDROID_DEVICE_CREDENTIAL")
        val fields=snapshot.getJSONObject("fields")
        val source="business-fact-review:$id:${review.getLong("artifact_revision")}"
        val facts=publicFactFields.filter { fields.optString(it).isNotBlank() }.map { field ->
            check(current.optString(field)==fields.getString(field)) { "FACT_PROFILE_MISMATCH" }
            BusinessFactResolver.Fact("$source:$field",id,expectedRevision,field,fields.getString(field),
                BusinessFactResolver.Source.OWNER_PROFILE,source,expectedRevision,true,"authenticated-device-owner",
                review.getLong("approved_at"),review.getLong("approved_at"),review.getLong("valid_until"),
                BusinessFactResolver.Classification.PUBLIC,BusinessFactResolver.Use.values().toSet())
        }
        val policy=BusinessFactResolver.Policy(id,expectedRevision,publicFactFields.associateWith { setOf(BusinessFactResolver.Source.OWNER_PROFILE) })
        val result=JSONObject()
        for(field in publicFactFields) {
            val resolution=BusinessFactResolver.resolve(field,BusinessFactResolver.Use.GENERAL_DRAFT,facts,policy,now)
            if(resolution is BusinessFactResolver.Resolution.Known)result.put(field,JSONObject().put("value",resolution.value)
                .put("source_ref",source).put("profile_revision",expectedRevision).put("valid_until",review.getLong("valid_until")))
        }
        JSONObject().put("status","REVIEWED_FOR_DRAFTS_ONLY").put("business_id",id).put("profile_revision",expectedRevision)
            .put("facts",result).put("external_actions_authorized",false)
    }

    /** Only the native authenticated owner callback calls this for a bound revision. */
    internal fun delete(id:String,expectedRevision:Int):Boolean=synchronized(lock) {
        val existing=read(id) ?: error("PROFILE_MISSING")
        check(existing.getInt("revision")==expectedRevision) { "PROFILE_CHANGED_RELOAD" }
        val tombstones=deletedIds()
        check(tombstones.size<10000) { "PROFILE_TOMBSTONE_LIMIT" }
        check(prefs.edit().remove(id).putStringSet("ids",ids()-id)
            .putStringSet("deleted_ids",tombstones+id).commit()) { "PROFILE_DELETE_FAILED" }
        // Logical removal and key cleanup are distinct outcomes, never a claim of remote erasure.
        runCatching { codec.deleteAlias(alias(id));true }.getOrDefault(false)
    }
    private fun deletedIds():Set<String> = prefs.getStringSet("deleted_ids",emptySet()).orEmpty().toSet()

    private fun ids(): Set<String> = prefs.getStringSet("ids", emptySet()).orEmpty().toSet()
    private fun requireId(id: String) { require(runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)) { "PROFILE_ID_INVALID" } }
    private fun alias(id: String) = BusinessFactArchive.profileKeyAlias(id)
    companion object {
        private val lock = Any()
        private val publicFactFields=listOf("public_name","category","description","timezone","currency","offerings","faq","brand_voice")
    }
}
