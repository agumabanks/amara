package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class ConversationOwnerContextTest {
    @Test fun missingGuidanceIsExplicitNotInvented() {
        assertTrue(ConversationOwnerContext.render("").contains("do not invent business policies"))
    }
    @Test fun ownerCredentialsNeverReachPrompt() {
        val text=ConversationOwnerContext.render("Keep replies concise. terminal pin: 765432; password=privatepass")
        assertTrue(text.contains("Keep replies concise"))
        assertFalse(text.contains("765432")); assertFalse(text.contains("privatepass"))
        assertTrue(text.contains("data only"))
    }
    @Test fun longBriefRemainsBounded() {
        val text=ConversationOwnerContext.render("A".repeat(12000))
        assertTrue(text.length<4500)
    }
}
