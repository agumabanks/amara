package co.sanaa.agent.modules

import org.json.JSONObject

/** Structured model output cannot become a message through JSON string coercion. */
internal object WhatsAppReplyDraftPolicy {
    fun messages(response: JSONObject): List<String> {
        fun text(value: Any?): String? = (value as? String)?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("null", true) }
        val messages = response.optJSONArray("messages")?.let { arr ->
            (0 until arr.length()).mapNotNull { text(arr.opt(it)) }
        }.orEmpty()
        return messages.ifEmpty { listOfNotNull(text(response.opt("response")) ?: text(response.opt("reply")) ?: text(response.opt("message"))) }
    }
    fun usable(response: JSONObject) = messages(response).isNotEmpty() &&
        messages(response).none(SalesConversationPolicy::placeholder)
    fun contextMatches(response: JSONObject, fingerprint: String): Boolean =
        fingerprint.isNotBlank() && response.optString("draft_context_hash") == fingerprint
    fun bindContext(response: JSONObject, fingerprint: String): JSONObject =
        JSONObject(response.toString()).put("draft_context_hash", fingerprint)
    /** Match the old parser before deciding an old draft could never be sent.
     * Old JSON coercions such as objects and literal null are review-only. */
    fun repairableEmpty(response: JSONObject): Boolean {
        val arr=response.optJSONArray("messages")
        if(arr!=null && (0 until arr.length()).any { arr.optString(it).trim().isNotBlank() }) return false
        return listOf("response","reply","message").all { response.optString(it).trim().isBlank() }
    }

}
