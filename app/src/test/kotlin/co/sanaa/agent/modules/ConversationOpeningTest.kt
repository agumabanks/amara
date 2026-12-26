package co.sanaa.agent.modules
import org.junit.Assert.*
import org.junit.Test
class ConversationOpeningTest {
    @Test fun introductionUsesVerifiedBusinessAndLocalTime() {
        val reply=ConversationOpening.introduction("Banks Studio",14)
        assertTrue(reply.startsWith("Good afternoon."))
        assertTrue(reply.contains("My name is Amara, the business assistant for Banks Studio."))
        assertTrue(reply.endsWith("How may we assist you today?"))
        assertTrue(ConversationOpening.introduction("Banks Studio",8).startsWith("Good morning."))
        assertTrue(ConversationOpening.introduction("Banks Studio",19).startsWith("Good evening."))
        assertFalse(ConversationOpening.greetingReply("hello","Banks Studio",returning=true)!!.contains("My name"))
    }
    @Test fun bareGreetingsDoNotBecomeCatalogueRequests() {
        for (message in listOf("hey", "Hello!", " HI THERE ", "Good morning...", "How are you?", "How have you been?", "hey brother")) {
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
