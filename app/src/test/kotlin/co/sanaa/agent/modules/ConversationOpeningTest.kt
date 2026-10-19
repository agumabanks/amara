package co.sanaa.agent.modules
import org.junit.Assert.*
import org.junit.Test
class ConversationOpeningTest {
    @Test fun bareGreetingsDoNotBecomeCatalogueRequests() {
        for (message in listOf("hey", "Hello!", " HI THERE ", "Good morning...")) {
            val reply = ConversationOpening.greetingReply(message)
            assertNotNull(message, reply)
            assertFalse(reply!!.contains("UGX"))
            assertFalse(reply.contains("products"))
        }
    }
    @Test fun substantiveQuestionsAndParaphrasesGoToContextualUnderstanding() {
        for (message in listOf("hey, how much is the printer?", "What products are available?",
            "what do you sell", "show me your range", "do you have it", "hello I need a stamp",
            "No thanks", "oli otya")) assertNull(message, ConversationOpening.greetingReply(message))
    }
}
