package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject

/** A requested file/order correction is not evidence of an accepted or executed edit. */
internal object ConversationCorrectionPolicy {
    private val promise = Regex("(?i)\\b(?:we|i)(?:['’]ll|\\s+(?:will|shall|can|have|already))\\b(?!['’]t\\b|\\s+(?:not|never)\\b).{0,60}\\b(?:edit(?:ed)?|updat(?:e|ed)|chang(?:e|ed)|modif(?:y|ied)|revis(?:e|ed)|correct(?:ed)?|finaliz(?:e|ed))\\b")
    private val completed = Regex("(?i)\\b(?:design|poster|file|order|date|correction|change)\\b.{0,40}\\b(?:is|has been|was)\\s+(?:updated|edited|changed|corrected|revised|finalized)\\b")
    private val passive = Regex("""(?i)\b(?:will|shall|can)\s+(?:now\s+)?be\s+(?:updated|edited|changed|corrected|revised|finalized)\b""")
    fun unsupportedPromise(reply:String):Boolean = promise.containsMatchIn(reply) ||
        completed.containsMatchIn(reply) || passive.containsMatchIn(reply)

    // Echo only an explicit replacement, never an old date, free-form text or alternatives.
    private val dateChange = Regex(
        """(?i)(?:(?:actually|please)\s+)?(?:change|correct|move|update)\s+(?:only\s+)?(?:the\s+)?date(?:\s+from\s+\d{1,2}\s+[a-z]+)?\s+to\s+(\d{1,2})\s+([a-z]+)(?:\s+(20\d\d))?[.!]?"""
    )
    private fun explicitDate(incoming: String): String? {
        val match = dateChange.matchEntire(incoming.trim()) ?: return null
        val day = match.groupValues[1].toIntOrNull() ?: return null
        val months = listOf("January","February","March","April","May","June","July","August","September","October","November","December")
        val name = months.singleOrNull { it.equals(match.groupValues[2], true) } ?: return null
        val year = match.groupValues[3].toIntOrNull()
        val maximum = when (name) {
            "February" -> if (year != null && year % 4 == 0) 29 else 28 // pattern admits only 2000..2099
            "April","June","September","November" -> 30
            else -> 31
        }
        if (day !in 1..maximum) return null
        return "I’ve noted your request to change the date to $day $name${year?.let { " $it" }.orEmpty()}."
    }

    fun ground(value:JSONObject,incoming:String):JSONObject {
        if (SalesReplyUnderstanding.schema.validate(value).isNotEmpty() || value.optBoolean("requires_context_review")) return value
        val correction = value.optString("conversation_intent") == "CORRECTION" ||
            (value.optString("conversation_intent") == "EXISTING_ORDER" &&
                SalesConversationPolicy.intent(incoming) == SalesConversationPolicy.Intent.CORRECTION)
        // An explicit replacement date always requires confirmation. Do not rely on
        // recognizing every way a model could imply the file has been changed.
        val requestedDate=explicitDate(incoming)
        if (!correction || (requestedDate==null && !unsupportedPromise(WhatsAppReplyDraftPolicy.messages(value).joinToString("\n")))) return value
        val acknowledgement=requestedDate ?: "I’ve noted your requested correction."
        // The incoming is already durably stored before preparation. Existing
        // escalation handling opens the tracked consultation for manager action.
        return JSONObject(value.toString())
            .put("messages",JSONArray().put("$acknowledgement The manager needs to confirm the change."))
            .put("summary","Customer requested a correction: ${incoming.take(600).trimEnd('.')}. The change has not been performed or confirmed.")
            .put("next_step","Manager to verify the existing request and requested correction")
            .put("escalate",true).put("escalation_reason","The requested correction needs verified manager action; no edit has been performed")
            .put("correction_claim_grounded",true)
    }
}
