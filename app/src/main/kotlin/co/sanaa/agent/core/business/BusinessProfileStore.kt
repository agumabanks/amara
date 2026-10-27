package co.sanaa.agent.core.business

import android.content.Context
import co.sanaa.agent.core.AndroidKeystoreCodec
import co.sanaa.agent.core.SecretCodec
import org.json.JSONObject
import java.time.ZoneId
import java.util.Currency
import java.util.UUID

/** Owner-entered drafts only. These records never replace Terminal identity or grant action authority. */
class BusinessProfileStore(context: Context, private val codec: SecretCodec = AndroidKeystoreCodec()) {
    private val prefs = context.getSharedPreferences("business_profile_drafts", Context.MODE_PRIVATE)

    fun list(): List<JSONObject> = synchronized(lock) {
        ids().sorted().map { read(it) ?: error("PROFILE_UNAVAILABLE") }
    }

    fun read(id: String): JSONObject? = synchronized(lock) {
        requireId(id)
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
        val serialized = draft.toString()
        require(serialized.toByteArray(Charsets.UTF_8).size <= 32_000) { "PROFILE_TOO_LARGE" }
        val chars = serialized.toCharArray()
        val encrypted = try { codec.encrypt(alias(id), chars) } finally { chars.fill('\u0000') }
        check(prefs.edit().putString(id, JSONObject().put("cipher", encrypted.first).put("iv", encrypted.second).toString())
            .putStringSet("ids", all + id).commit()) { "PROFILE_SAVE_FAILED" }
        JSONObject(draft.toString())
    }

    private fun ids(): Set<String> = prefs.getStringSet("ids", emptySet()).orEmpty().toSet()
    private fun requireId(id: String) { require(runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)) { "PROFILE_ID_INVALID" } }
    private fun alias(id: String) = "amara_business_draft_$id"
    companion object { private val lock = Any() }
}
