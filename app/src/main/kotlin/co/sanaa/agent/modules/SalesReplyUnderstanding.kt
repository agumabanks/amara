package co.sanaa.agent.modules

import co.sanaa.agent.api.*
import org.json.JSONObject

/** One structured response describes the current customer intent and the next step.
 * This is a model assessment, not independently verified business evidence. */
internal object SalesReplyUnderstanding {
    val schema=ModelSchema(name="sales_reply",requiredFields=mapOf(
        "messages" to FieldType.ARRAY,"stage" to FieldType.STRING,"summary" to FieldType.STRING,
        "escalate" to FieldType.BOOLEAN,
        "conversation_intent" to FieldType.STRING,"next_step" to FieldType.STRING),
        enums=mapOf("conversation_intent" to setOf("NEW_INQUIRY","EXISTING_ORDER","CORRECTION","SUPPORT","PERSONAL","UNCLEAR")),
        optionalFields=setOf("escalation_reason"),
        conditionalRequirements=mapOf("escalation_reason" to ConditionalRequirement("escalate",true)),
        requiredNonBlank=setOf("next_step"),
        maxStringLengths=mapOf("next_step" to 240,"summary" to 2000),
        arrayElements=mapOf("messages" to ElementSchema(elementType=FieldType.STRING,minItems=1)))
    fun blocker(response:JSONObject,verifiedCommerce:Boolean = false):String? = when {
        response.optBoolean("requires_context_review") -> "Reply service unavailable or output invalid; review the customer context before answering"
        response.optString("conversation_intent")=="PERSONAL" -> "Personal conversation needs owner attention; no sales reply sent"
        !verifiedCommerce && schema.validate(response).isNotEmpty() ->
            "Reply lacks validated conversation intent or next step; review required"
        else -> null
    }
}
