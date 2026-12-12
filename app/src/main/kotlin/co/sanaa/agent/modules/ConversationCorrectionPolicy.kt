package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject

/** A requested file/order correction is not evidence of an accepted or executed edit. */
internal object ConversationCorrectionPolicy {
    private val promise = Regex("(?i)\\b(?:we|i)(?:['’]ll|\\s+(?:will|shall|can|have|already))\\b(?!['’]t\\b|\\s+(?:not|never)\\b).{0,60}\\b(?:edit(?:ed)?|updat(?:e|ed)|chang(?:e|ed)|modif(?:y|ied)|revis(?:e|ed)|correct(?:ed)?|finaliz(?:e|ed))\\b")
    private val completed = Regex("(?i)\\b(?:design|poster|file|order|date|correction|change)\\b.{0,40}\\b(?:is|has been|was)\\s+(?:updated|edited|changed|corrected|revised|finalized)\\b")
    fun unsupportedPromise(reply:String):Boolean = promise.containsMatchIn(reply) || completed.containsMatchIn(reply)

    fun ground(value:JSONObject,incoming:String):JSONObject {
        if (SalesReplyUnderstanding.schema.validate(value).isNotEmpty() || value.optBoolean("requires_context_review")) return value
        val correction = value.optString("conversation_intent") == "CORRECTION" ||
            (value.optString("conversation_intent") == "EXISTING_ORDER" &&
                SalesConversationPolicy.intent(incoming) == SalesConversationPolicy.Intent.CORRECTION)
        if (!correction || !unsupportedPromise(WhatsAppReplyDraftPolicy.messages(value).joinToString("\n"))) return value
        // The incoming is already durably stored before preparation. Existing
        // escalation handling opens the tracked consultation for manager action.
        return JSONObject(value.toString())
            .put("messages",JSONArray().put("I’ve noted your requested correction. The manager needs to confirm the change to the existing request."))
            .put("summary","Customer requested a correction: ${incoming.take(600)}. The change has not been performed or confirmed.")
            .put("next_step","Manager to verify the existing request and requested correction")
            .put("escalate",true).put("escalation_reason","The requested correction needs verified manager action; no edit has been performed")
            .put("correction_claim_grounded",true)
    }
}
