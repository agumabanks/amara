package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class ConversationContextWindowTest {
    @Test fun oneOversizedNewestMessageDoesNotEraseAllRecentContext() {
        val text="Prior content ".repeat(2000)+"Correction: collect blue, not red"
        val result=ConversationContextWindow.renderRecent(listOf(co.sanaa.agent.core.ChatMessage("Customer","received",text,40000L)),java.time.ZoneId.of("Africa/Kampala"))
        assertTrue(result.contains("Partial latest message"))
        assertTrue(result.contains("Correction: collect blue, not red"))
        assertTrue(result.length<=12000)
    }
    @Test fun longerConversationRetainsFortyShortTurnsInOrder() {
        val messages=(1..40).map { co.sanaa.agent.core.ChatMessage("Customer","received","Request number $it",it*1000L) }
        val result=ConversationContextWindow.renderRecent(messages,java.time.ZoneId.of("Africa/Kampala"))
        assertTrue(result.contains("Request number 1"))
        assertTrue(result.contains("Request number 40"))
        assertTrue(result.indexOf("Request number 1")<result.indexOf("Request number 40"))
    }
    @Test fun largePastedHistoryIsBoundedAndLatestCorrectionSurvives() {
        val messages=(1..39).map { co.sanaa.agent.core.ChatMessage("Customer","received","x".repeat(5000),it*1000L) } +
            co.sanaa.agent.core.ChatMessage("Customer","received","Correction: blue, not red",40_000L)
        val result=ConversationContextWindow.renderRecent(messages,java.time.ZoneId.of("Africa/Kampala"))
        assertTrue(result.length<=12_000)
        assertTrue(result.contains("Correction: blue, not red"))
    }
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
