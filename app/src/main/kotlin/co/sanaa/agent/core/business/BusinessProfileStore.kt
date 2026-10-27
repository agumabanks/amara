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
class BusinessProfileStore(context: Context, private val codec: SecretCodec = AndroidKeystoreCodec(),
    private val terminalIdentity: () -> TerminalShopIdentity = { TerminalShopIdentity.read(context) }) {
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
        val requested = input.optString("business_id")
        val id = requested.ifBlank { UUID.randomUUID().toString() }
        requireId(id)
        check(id !in deletedIds()) { "PROFILE_DELETED" }
        val previous = read(id)
        check((previous?.getInt("revision") ?: 0) == expectedRevision) { "PROFILE_CHANGED_RELOAD" }
        check(previous != null || expectedRevision == 0) { "PROFILE_MISSING" }
        val all = ids()
        check(id in all || all.size < 10) { "PROFILE_LIMIT" }
        val fields = listOf("public_name", "category", "description", "timezone", "currency", "offerings", "faq", "human_only_topics")
        val draft = JSONObject().put("schema_version", 1).put("business_id", id)
            .put("revision", expectedRevision + 1).put("state", "DRAFT")
            .put("updated_at", System.currentTimeMillis())
        for (key in fields) {
            require(!input.has(key) || input.get(key) is String) { "PROFILE_FIELD_INVALID" }
            draft.put(key, input.optString(key).trim())
        }
        require(draft.getString("public_name").length in 1..160) { "BUSINESS_NAME_REQUIRED" }
        require(draft.getString("category").length in 1..160) { "BUSINESS_CATEGORY_REQUIRED" }
        ZoneId.of(draft.getString("timezone"))
        Currency.getInstance(draft.getString("currency"))
        previous?.optJSONObject("source_binding")?.let { draft.put("source_binding", JSONObject(it.toString())) }
        persist(draft,id,all)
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
        for(field in listOf("category","description","timezone","currency","offerings","faq","human_only_topics")) draft.put(field,"")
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
    private fun alias(id: String) = "amara_business_draft_$id"
    companion object { private val lock = Any() }
}
