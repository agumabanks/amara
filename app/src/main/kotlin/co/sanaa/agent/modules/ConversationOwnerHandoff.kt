package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject

/** A personal request is not authority to speak as the owner. A fixed honest
 * acknowledgement can accompany the existing tracked owner consultation. It
 * never forwards a model's personal promise or resolves that consultation. */
internal object ConversationOwnerHandoff {
    private fun acknowledgement(businessName:String):String =
        "Hello, I’m Amara, ${if(businessName.isBlank()) "the business assistant here" else "the business assistant for $businessName"}. I’ll leave your personal message for the owner. How may I assist you in the meantime?"
    fun response(stage:ConversationStage,businessName:String=""):JSONObject = JSONObject()
        .put("messages",JSONArray().put(acknowledgement(businessName))).put("stage",stage.name)
        .put("summary","Personal request awaits the owner; the assistant acknowledgement does not answer it.")
        .put("conversation_intent","UNCLEAR").put("next_step","Owner to review and answer the personal request")
        .put("escalate",true).put("escalation_reason","A personal response requires the owner; acknowledgement is not resolution")
        .put("personal_owner_handoff",true).put("handoff_business_name",businessName).put("customer_facts",JSONArray())
    fun fromValidatedPersonal(value:JSONObject,stage:ConversationStage,businessName:String=""):JSONObject =
        if(value.optString("conversation_intent")=="PERSONAL" &&
            !value.optBoolean("requires_context_review") && SalesReplyUnderstanding.schema.validate(value).isEmpty())response(stage,businessName)
        else value
    fun isHandoff(value:JSONObject):Boolean = value.optBoolean("personal_owner_handoff") &&
        value.optBoolean("escalate") && WhatsAppReplyDraftPolicy.messages(value)==listOf(acknowledgement(value.optString("handoff_business_name")))
}
