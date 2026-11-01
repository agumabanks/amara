package co.sanaa.agent.modules
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
class SalesConversationPolicyTest {
    @Test fun friendlySmallTalkDoesNotForceAnOwnerHandoff() {
        for(text in listOf("hey brother","How have you been?","how are you?"))
            assertEquals(SalesConversationPolicy.Intent.BUSINESS,SalesConversationPolicy.intent(text))
        assertEquals(SalesConversationPolicy.Intent.PERSONAL,SalesConversationPolicy.intent("you left me"))
    }
    @Test fun acknowledgementsAndWrongChatsDoNotRestartASale() {
        for(text in listOf("Okay boss","Okay good 👌","Thank you","Ok please"))
            assertEquals(SalesConversationPolicy.Intent.ACKNOWLEDGEMENT,SalesConversationPolicy.intent(text))
        assertEquals(SalesConversationPolicy.Intent.WRONG_CHAT,SalesConversationPolicy.intent("Sorry I had mistakenly sent the message here"))
        assertEquals(SalesConversationPolicy.Intent.BUSINESS,SalesConversationPolicy.intent("Okay, please order two stamps"))
        assertEquals(SalesConversationPolicy.Intent.BUSINESS,SalesConversationPolicy.intent("Hey bro, how much is the stamp?"))
    }
    @Test fun existingDesignCorrectionCannotBecomeANewStampSale() {
        val request="I thought you would edit the date in that soft copy without making another stamp"
        assertEquals(SalesConversationPolicy.Intent.CORRECTION,SalesConversationPolicy.intent(request))
        assertNotNull(SalesConversationPolicy.businessClaimBlocker(request,"How many do you need?"))
        val fallback=WhatsAppReplyFallback.forMessage(request,ConversationStage.PRESENTING)
        assertTrue(WhatsAppReplyDraftPolicy.messages(fallback).single().contains("existing order"))
    }
    @Test fun placeholdersCannotReachWhatsAppOrSocialReplies() {
        for(text in listOf("msg1","msg1\n\nmsg2","Your response here","Lorem ipsum"))
            assertFalse(WhatsAppReplyDraftPolicy.usable(JSONObject().put("reply",text)))
        assertTrue(WhatsAppReplyDraftPolicy.usable(JSONObject().put("reply","The design correction needs the original order reference.")))
    }
    @Test fun acknowledgementAfterAConfirmationQuestionRemainsActionable() {
        assertFalse(SalesConversationPolicy.needsQuietAcknowledgement("Okay","Shall I check the blue version?"))
        assertTrue(SalesConversationPolicy.needsQuietAcknowledgement("Okay good 👌","The answer needs the manager's review."))
    }
    @Test fun aSavedDraftMustMatchItsOriginalContextAcrossExecutions() {
        val answer=JSONObject().put("reply","The blue version is 45k.")
        val draft=WhatsAppReplyDraftPolicy.bindContext(answer,"before-correction")
        assertTrue(WhatsAppReplyDraftPolicy.contextMatches(draft,"before-correction"))
        assertFalse(WhatsAppReplyDraftPolicy.contextMatches(draft,"after-red-correction"))
        assertFalse(WhatsAppReplyDraftPolicy.contextMatches(answer,"before-correction"))
        assertFalse(answer.has("draft_context_hash"))
    }
}
