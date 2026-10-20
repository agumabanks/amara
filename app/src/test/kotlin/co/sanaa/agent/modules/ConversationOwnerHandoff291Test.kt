package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ConversationOwnerHandoff291Test {
    private fun proposed()=JSONObject().put("messages",JSONArray().put("Sure, I will buy you food and meet you tonight."))
        .put("stage","CLOSING").put("summary","Unverified personal promise")
        .put("conversation_intent","PERSONAL").put("next_step","Meet the owner")
        .put("escalate",false)
    @Test fun personalPromiseIsReplacedByAnHonestOwnerHandoff() {
        val proposed=proposed()
        assertNotNull(SalesReplyUnderstanding.blocker(proposed))
        val safe=ConversationOwnerHandoff.fromValidatedPersonal(proposed,ConversationStage.DISCOVERY)
        val text=WhatsAppReplyDraftPolicy.messages(safe).single()
        assertTrue(ConversationOwnerHandoff.isHandoff(safe))
        assertTrue(text.contains("AI assistant"));assertTrue(text.contains("owner"))
        assertFalse(text.contains("food"));assertFalse(text.contains("tonight"))
        assertEquals("DISCOVERY",safe.getString("stage"))
        assertTrue(safe.getBoolean("escalate"))
        assertNull(SalesReplyUnderstanding.blocker(safe))
        assertTrue(proposed.getString("summary").contains("promise"))
    }
    @Test fun malformedOrOutageResponseCannotAuthorizeAnAcknowledgement() {
        for(value in listOf(proposed().apply {remove("next_step")},proposed().put("requires_context_review",true))) {
            assertSame(value,ConversationOwnerHandoff.fromValidatedPersonal(value,ConversationStage.GREETING))
            assertNotNull(SalesReplyUnderstanding.blocker(value))
        }
    }
    @Test fun ordinaryBusinessReplyIsPreservedAndASpoofedFlagDoesNotAuthorizePersonalText() {
        val business=proposed().put("conversation_intent","SUPPORT")
        assertSame(business,ConversationOwnerHandoff.fromValidatedPersonal(business,ConversationStage.GREETING))
        assertFalse(ConversationOwnerHandoff.isHandoff(proposed().put("personal_owner_handoff",true).put("escalate",true)))
    }
}
