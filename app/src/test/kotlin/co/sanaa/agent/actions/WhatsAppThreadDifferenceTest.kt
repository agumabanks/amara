package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class WhatsAppThreadDifferenceTest {
    private fun tree(message: String, extra: List<WhatsAppThreadEvidence.Node> = emptyList()) =
        WhatsAppThreadEvidence.encode(WhatsAppThreadEvidence.Node("android:id/list", "", "", listOf(
            WhatsAppThreadEvidence.Node("com.whatsapp:id/message_text", message, "")) + extra))

    @Test fun changedMessageIsIdentifiedWithoutReturningItsText() {
        val summary=WhatsAppThreadDifference.compare(tree("private question"),tree("private correction"))
        assertTrue(summary.readable); assertTrue(summary.messageContentChanged)
        assertFalse(summary.structureChanged); assertFalse(summary.toString().contains("private"))
    }
    @Test fun additionalMessageAndOtherUiChangeAreDistinguished() {
        val old=tree("question")
        val next=tree("question",listOf(WhatsAppThreadEvidence.Node("com.whatsapp:id/message_text","new question","")))
        assertTrue(WhatsAppThreadDifference.compare(old,next).messageContentChanged)
        val other=tree("question",listOf(WhatsAppThreadEvidence.Node("ui", "unread", "")))
        val result=WhatsAppThreadDifference.compare(old,other)
        assertFalse(result.messageContentChanged); assertTrue(result.otherContentChanged); assertTrue(result.structureChanged)
    }
    @Test fun malformedAndOversizedInputsAreUnreadable() {
        assertFalse(WhatsAppThreadDifference.compare("not json",tree("x")).readable)
        assertFalse(WhatsAppThreadDifference.compare("x".repeat(100_001),tree("x")).readable)
    }
}
