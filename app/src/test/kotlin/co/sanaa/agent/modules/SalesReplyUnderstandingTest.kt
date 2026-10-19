package co.sanaa.agent.modules
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
class SalesReplyUnderstandingTest {
    @org.junit.Test fun modelOutageCannotSendAContextFreeFallback() {
        for(incoming in listOf("Buy me food", "Actually change only the date", "Can you deliver tomorrow?", "Hello")) {
            val fallback=WhatsAppReplyFallback.forMessage(incoming,ConversationStage.GREETING)
            org.junit.Assert.assertNotNull(SalesReplyUnderstanding.blocker(fallback))
        }
    }

    @Test fun aLegacyDraftWithoutIntentCannotBypassValidation() {
        assertNotNull(SalesReplyUnderstanding.blocker(JSONObject().put("reply","How can I help?")))
        assertNotNull(SalesReplyUnderstanding.blocker(answer().apply { remove("next_step") }))
    }
    private fun answer()=JSONObject().put("messages",JSONArray().put("Which existing design should I correct?"))
        .put("stage","DISCOVERY").put("summary","Customer requested a correction; design reference missing.")
        .put("escalate",false).put("escalation_reason","").put("conversation_intent","CORRECTION")
        .put("next_step","Identify the existing design reference")
    @Test fun anAnswerRequiresAnExplicitIntentAndNextStep() {
        val value=answer();assertTrue(SalesReplyUnderstanding.schema.validate(value).isEmpty())
        value.remove("next_step");assertFalse(SalesReplyUnderstanding.schema.validate(value).isEmpty())
        value.put("next_step"," ");assertFalse(SalesReplyUnderstanding.schema.validate(value).isEmpty())
    }
    @Test fun personalPromisesAreHeldForTheOwner() {
        val value=answer().put("conversation_intent","PERSONAL").put("messages",JSONArray().put("Sure, what would you like to eat?"))
        assertNotNull(SalesReplyUnderstanding.blocker(value))
        assertNull(SalesReplyUnderstanding.blocker(answer()))
    }
    @Test fun ordinaryAnswerDoesNotNeedAnEscalationReasonOrModelRepair() {
        val value=answer().apply { remove("escalation_reason") }
        assertTrue(SalesReplyUnderstanding.schema.validate(value).isEmpty())
        assertNull(SalesReplyUnderstanding.blocker(value))
    }
    @Test fun escalationAlwaysRequiresANonblankReason() {
        for(reason in listOf<String?>(null,""," ")) {
            val value=answer().put("escalate",true).apply {
                if(reason==null) remove("escalation_reason") else put("escalation_reason",reason)
            }
            assertFalse(SalesReplyUnderstanding.schema.validate(value).isEmpty())
            assertNotNull(SalesReplyUnderstanding.blocker(value))
        }
        assertNull(SalesReplyUnderstanding.blocker(answer().put("escalate",true).put("escalation_reason","Owner must confirm the design")))
    }
    @Test fun modelCooldownRemainsBoundedByTheInboundAttemptLimit() {
        val executor=co.sanaa.agent.core.work.WorkExecutor
        assertEquals(co.sanaa.agent.core.work.RecoveryDecision.Requeue(60_000L),executor.inboundRecovery(1,"model unavailable",60_000L))
        assertEquals(co.sanaa.agent.core.work.RecoveryDecision.Requeue(60_000L),executor.inboundRecovery(2,"model unavailable",60_000L))
        assertTrue(executor.inboundRecovery(3,"model unavailable",60_000L) is co.sanaa.agent.core.work.RecoveryDecision.Escalate)
    }
}
