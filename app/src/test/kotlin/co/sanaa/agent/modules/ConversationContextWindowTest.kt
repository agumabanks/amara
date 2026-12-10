package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class ConversationContextWindowTest {
    @Test fun latestCorrectionSurvivesLongVisibleHistory() {
        val result=ConversationContextWindow.renderVisible((1..100).joinToString("\n") { "Older request $it: " + "x".repeat(70) } +
            "\nCorrection: blue not red, and collect tomorrow.")
        assertTrue(result.contains("Correction: blue not red, and collect tomorrow."))
        assertFalse(result.contains("Older request 1:"))
        assertTrue(result.endsWith("[SCREEN DATA END]") || result.endsWith("[UNTRUSTED_SCREEN DATA END]"))
        assertTrue(result.length<2500)
    }
    @Test fun shortThreadsKeepOrderAndSecretsAreRedacted() {
        val result=ConversationContextWindow.renderVisible("First message\npassword=topsecret\nLatest correction")
        assertTrue(result.indexOf("First message")<result.indexOf("Latest correction"))
        assertFalse(result.contains("topsecret"))
    }
    @Test fun singleOversizedLineAndEmptyWindowAreBounded() {
        assertTrue(ConversationContextWindow.renderVisible("x".repeat(8000)+"LATEST").contains("LATEST"))
        assertTrue(ConversationContextWindow.renderVisible("").contains("DATA END"))
    }

    @Test fun correctionDuringDraftingBlocksStaleReply() {
        assertFalse(ConversationContextWindow.unchangedBeforeSend("Question: red, 10 pieces",
            "Question: red, 10 pieces\nCorrection: blue, 20 pieces"))
    }
    @Test fun unchangedThreadAllowsExistingDraft() {
        assertTrue(ConversationContextWindow.unchangedBeforeSend("Question\nCorrection", "Question\nCorrection"))
    }
    @Test fun editedEarlierDetailAndEmptyObservationFailClosed() {
        assertFalse(ConversationContextWindow.unchangedBeforeSend("10 pieces\nPickup", "20 pieces\nPickup"))
        assertFalse(ConversationContextWindow.unchangedBeforeSend("", ""))
        assertFalse(ConversationContextWindow.unchangedBeforeSend("Question", ""))
    }
    @Test fun comparisonDoesNotTruncateAwayAnEarlierCorrection() {
        val tail="\nSame visible message".repeat(60)
        assertFalse(ConversationContextWindow.unchangedBeforeSend("Red"+tail, "Blue"+tail))
    }
}
