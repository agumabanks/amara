package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class WhatsAppComposerDraftTest {
    @Test fun oppoPlaceholderWithVoiceControlIsEmpty() {
        assertTrue(WhatsAppComposerDraft.isEmpty("Message", false, "", true, false))
    }
    @Test fun typedMessageWithSendControlIsPreserved() {
        assertFalse(WhatsAppComposerDraft.isEmpty("Message", false, "", false, true))
        assertFalse(WhatsAppComposerDraft.isEmpty("Owner draft", false, "", true, false))
        assertFalse(WhatsAppComposerDraft.isEmpty("Message", false, "", true, true))
    }
}
