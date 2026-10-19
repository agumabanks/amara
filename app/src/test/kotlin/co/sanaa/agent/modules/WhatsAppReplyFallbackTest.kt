package co.sanaa.agent.modules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppReplyFallbackTest {
    @Test fun greetingAndThanksStayBriefWithoutInventingFacts() {
        val greeting = WhatsAppReplyFallback.forMessage("Hello", ConversationStage.GREETING)
        assertEquals("Hi. How can I help you today?", greeting.getJSONArray("messages").getString(0))
        assertFalse(greeting.getBoolean("escalate"))
        assertFalse(greeting.getBoolean("model_unavailable"))
        val thanks = WhatsAppReplyFallback.forMessage("Thank you!", ConversationStage.CLOSING)
        assertEquals("You’re welcome.", thanks.getJSONArray("messages").getString(0))
        assertFalse(thanks.getBoolean("escalate"))
        assertFalse(thanks.getBoolean("model_unavailable"))
    }

    @Test fun unansweredBusinessDetailGetsDurableManagerHandoff() {
        val fallback = WhatsAppReplyFallback.forMessage("Can you deliver tomorrow?", ConversationStage.DISCOVERY)
        assertTrue(fallback.getBoolean("escalate"))
        assertTrue(fallback.getBoolean("model_unavailable"))
        assertTrue(fallback.getString("escalation_reason").contains("unavailable"))
        assertFalse(fallback.getJSONArray("messages").getString(0).contains("tomorrow"))
    }

    @Test fun modelUnavailableFlagIsSetOnlyForSubstantiveMessages() {
        val substantive = listOf(
            "Can you deliver tomorrow?",
            "What is the price?",
            "Do you have this in blue?",
            "I want to order two shirts",
        )
        substantive.forEach { msg ->
            val fallback = WhatsAppReplyFallback.forMessage(msg, ConversationStage.DISCOVERY)
            assertTrue("expected substantive: $msg", fallback.getBoolean("escalate"))
            assertTrue("expected model_unavailable: $msg", fallback.getBoolean("model_unavailable"))
        }
        val nonSubstantive = listOf("Hi", "Hello!", "Good morning", "Thanks", "Thank you!", "ok", "okay")
        nonSubstantive.forEach { msg ->
            val fallback = WhatsAppReplyFallback.forMessage(msg, ConversationStage.GREETING)
            assertFalse("expected non-substantive: $msg", fallback.getBoolean("escalate"))
            assertFalse("expected no model_unavailable: $msg", fallback.getBoolean("model_unavailable"))
        }
    }
    @Test fun verifiedCataloguePricesAnswerWithoutInventingAvailabilityOrManagerDependency() {
        val rows=listOf("Office Chair — UGX 90,000","Logo Design — UGX 120,000")
        val reply=WhatsAppReplyFallback.forMessage("How much is the office chair?",ConversationStage.PRESENTING,rows)
        assertEquals("Office Chair — UGX 90,000.",reply.getJSONArray("messages").getString(0))
        assertFalse(reply.getBoolean("escalate"));assertFalse(reply.getBoolean("model_unavailable"))
        val detail=WhatsAppReplyFallback.forMessage("Can you deliver tomorrow?",ConversationStage.DISCOVERY,rows)
        assertTrue(detail.getBoolean("escalate"));assertFalse(detail.getJSONArray("messages").getString(0).contains("tomorrow"))
    }
    @Test fun ambiguousPricesAskOneRelevantQuestionAndZeroPriceIsNotACatalogueFact() {
        val rows=listOf("Office Chair — UGX 90,000","Dining Chair — UGX 80,000","Custom Chair — UGX 0")
        val reply=WhatsAppReplyFallback.forMessage("What is the chair price?",ConversationStage.DISCOVERY,rows)
        val text=reply.getJSONArray("messages").getString(0)
        assertTrue(text.contains("Office Chair"));assertTrue(text.contains("Dining Chair"));assertFalse(text.contains("Custom Chair"))
        assertEquals(1,text.count { it=='?' })
        assertTrue(WhatsAppReplyFallback.forMessage("What does a custom chair cost?",ConversationStage.DISCOVERY,listOf("Custom Chair — UGX 0")).getBoolean("escalate"))
    }

    @Test fun wrongModelOrMissingSpecificationCannotBorrowAnotherProductsPrice() {
        val rows=listOf("iPhone 14 — UGX 1,800,000","Office Chair — UGX 90,000")
        for(question in listOf("What is the iPhone 13 price?","How much is the red office chair?"))
            assertTrue(WhatsAppReplyFallback.forMessage(question,ConversationStage.DISCOVERY,rows).getBoolean("escalate"))
    }

}
