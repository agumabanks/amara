package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject

/** A personal request is not authority to speak as the owner. A fixed honest
 * acknowledgement can accompany the existing tracked owner consultation. It
 * never forwards a model's personal promise or resolves that consultation. */
internal object ConversationOwnerHandoff {
    private const val ACK="I’m Amara, the AI assistant here. Personal requests need the owner’s response; I can’t answer on their behalf."
    fun response(stage:ConversationStage):JSONObject = JSONObject()
        .put("messages",JSONArray().put(ACK)).put("stage",stage.name)
        .put("summary","Personal request awaits the owner; the assistant acknowledgement does not answer it.")
        .put("conversation_intent","UNCLEAR").put("next_step","Owner to review and answer the personal request")
        .put("escalate",true).put("escalation_reason","A personal response requires the owner; acknowledgement is not resolution")
        .put("personal_owner_handoff",true).put("customer_facts",JSONArray())
    fun fromValidatedPersonal(value:JSONObject,stage:ConversationStage):JSONObject =
        if(value.optString("conversation_intent")=="PERSONAL" &&
            !value.optBoolean("requires_context_review") && SalesReplyUnderstanding.schema.validate(value).isEmpty())response(stage)
        else value
    fun isHandoff(value:JSONObject):Boolean = value.optBoolean("personal_owner_handoff") &&
        value.optBoolean("escalate") && WhatsAppReplyDraftPolicy.messages(value)==listOf(ACK)
}
