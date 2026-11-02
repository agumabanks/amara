package co.sanaa.agent.api

import org.json.JSONObject

/** Extract aggregate quota dimensions, never provider prose, organization IDs or request echoes. */
internal object GroqLimitDiagnostic {
    fun read(raw:String):JSONObject {
        val text=runCatching {JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()}.getOrDefault("")
        val kind=listOf("TPD" to "tokens per day","TPM" to "tokens per minute","RPD" to "requests per day","RPM" to "requests per minute")
            .firstOrNull {(code,phrase)->text.contains(phrase,true) || Regex("\\b$code\\b").containsMatchIn(text)}?.first
        return JSONObject().also {row ->
            kind?.let {row.put("limit_kind",it)}
            for((word,field) in listOf("Limit" to "quota_limit","Used" to "quota_used","Requested" to "quota_requested"))
                Regex("(?i)\\b$word\\s*:?\\s*([0-9][0-9,]{0,18})").find(text)?.groupValues?.get(1)?.replace(",","")?.toLongOrNull()
                    ?.let {row.put(field,it)}
        }
    }
}
