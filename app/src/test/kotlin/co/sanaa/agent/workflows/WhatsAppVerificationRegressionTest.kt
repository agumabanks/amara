package co.sanaa.agent.workflows

import co.sanaa.agent.actions.SendVerificationLogic
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppVerificationRegressionTest {
    @Test fun recipientMentionInMessageDoesNotProveRecipient() = runBlocking {
        val surface = FakeDeviceSurface().apply {
            seedChat("Another customer")
            screenText.addAll(listOf("Alice", "Hello"))
        }
        assertFalse(SurfaceVerifiers(surface).evaluateCurrentChat("Alice", "Hello").verified)
    }
    @Test fun unrelatedTickCannotProveMissingMessage() = runBlocking {
        val surface = FakeDeviceSurface().apply { seedChat("Alice"); screenText += "Read" }
        assertFalse(SurfaceVerifiers(surface).evaluateCurrentChat("Alice", "Hello").verified)
    }
    @Test fun exactChatWithOutgoingMessageAndTickIsAccepted() = runBlocking {
        val surface = FakeDeviceSurface().apply { seedChat("Alice"); screenText += "Hello" }
        assertTrue(SurfaceVerifiers(surface).evaluateCurrentChat("Alice", "Hello").verified)
    }
    @Test fun sharedLongPrefixDoesNotVerifyDifferentContent() {
        val prefix = "a".repeat(150)
        assertFalse(SendVerificationLogic.contentMatches(listOf(prefix + " wrong"), prefix + " correct"))
        assertFalse(SendVerificationLogic.contentMatches(listOf("Quoted: Hello"), "Hello"))
        assertTrue(SendVerificationLogic.contentMatches(listOf("Hello"), "Hello"))
    }
}
