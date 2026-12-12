package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class WhatsAppThreadEvidenceTest {
    private fun text(value: String) = WhatsAppThreadEvidence.Node("com.whatsapp:id/message_text", value, "")
    private fun list(vararg nodes: WhatsAppThreadEvidence.Node) = WhatsAppThreadEvidence.Node("android:id/list", "", "", nodes.toList())
    private fun evidence(vararg nodes: WhatsAppThreadEvidence.Node) = WhatsAppThreadEvidence.encode(list(*nodes))

    @Test fun deliveryIndicatorChangesDoNotInvalidateAnUnchangedMessageList() {
        val row = text("Hello how much are the stamps")
        assertEquals(evidence(row, WhatsAppThreadEvidence.Node("com.whatsapp:id/status", "", "Delivered")),
            evidence(row, WhatsAppThreadEvidence.Node("com.whatsapp:id/status", "", "Read")))
    }
    @Test fun correctionsEditsAndRepeatedMessagesRemainDistinct() {
        val original = text("10 red stamps")
        assertNotEquals(evidence(original), evidence(original, text("Actually 20 blue stamps")))
        assertNotEquals(evidence(original), evidence(text("20 red stamps")))
        assertNotEquals(evidence(original), evidence(original, original))
    }
    @Test fun wordsThatLookLikeInterfaceLabelsAreStillCustomerContent() {
        for (value in listOf("Read", "typing", "16:40", "Search", "Message"))
            assertNotEquals(evidence(text("Question")), evidence(text("Question"), text(value)))
    }
    @Test fun mediaAndDeletedMessageChangesArePreserved() {
        val incoming = text("Send to this address")
        assertNotEquals(evidence(incoming), evidence(incoming,
            WhatsAppThreadEvidence.Node("com.whatsapp:id/conversation_row", "", "Location: Kampala")))
        assertNotEquals(evidence(incoming), evidence(incoming,
            WhatsAppThreadEvidence.Node("com.whatsapp:id/conversation_row", "This message was deleted", "")))
    }
    @Test fun aMediaOnlyChatKeepsExactCaptionEvidenceButQuotedCaptionsDoNotQualify() {
        fun image(caption: String) = WhatsAppThreadEvidence.Node("com.whatsapp:id/conversation_row_image", "", "",
            listOf(WhatsAppThreadEvidence.Node("com.whatsapp:id/main_layout", "", "",
                listOf(WhatsAppThreadEvidence.Node("com.whatsapp:id/text_and_date", "", "",
                    listOf(WhatsAppThreadEvidence.Node("com.whatsapp:id/caption", caption, "")))))))
        val original = evidence(image("Updated reference details"))
        assertTrue(original.isNotBlank())
        assertNotEquals(original, evidence(image("Corrected reference details")))
        val quote = WhatsAppThreadEvidence.Node("com.whatsapp:id/conversation_row_image", "", "",
            listOf(WhatsAppThreadEvidence.Node("com.whatsapp:id/quoted_text", "", "",
                listOf(WhatsAppThreadEvidence.Node("com.whatsapp:id/caption", "Old reference", "")))))
        assertEquals("", evidence(quote))
    }
    @Test fun templateBodyRequiresAnUnquotedMessageAndPreservesEdits() {
        fun wrap(id:String,n:WhatsAppThreadEvidence.Node)=WhatsAppThreadEvidence.Node("com.whatsapp:id/$id","","",listOf(n))
        fun body(s:String)=WhatsAppThreadEvidence.Node("com.whatsapp:id/bottom_message",s,"")
        fun template(s:String)=wrap("template_message",wrap("template_message_content",wrap("text_and_date",body(s))))
        assertTrue(evidence(template("Five")).isNotBlank())
        assertNotEquals(evidence(template("Five")),evidence(template("Six")))
        assertEquals("",evidence(body("Five")))
        assertEquals("",evidence(wrap("quoted_text",template("Five"))))
        assertEquals("",evidence(wrap("template_message",body("Five"))))
    }
    @Test fun missingListOrTextEvidenceFailsClosed() {
        assertEquals("", WhatsAppThreadEvidence.encode(WhatsAppThreadEvidence.Node("toolbar", "Question", "")))
        assertEquals("", evidence())
        assertEquals("", evidence(WhatsAppThreadEvidence.Node("com.whatsapp:id/status", "", "Read")))
    }
}
