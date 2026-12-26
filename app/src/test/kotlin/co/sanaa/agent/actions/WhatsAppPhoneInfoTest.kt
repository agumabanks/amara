package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test
import javax.xml.parsers.DocumentBuilderFactory

class WhatsAppPhoneInfoTest {
    @Test fun capturedOppoSavedContactExposesExactPhoneInSubtitle() {
        val doc = javaClass.getResourceAsStream("/whatsapp/oppo/contact-phone-subtitle.xml")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val rows = doc.getElementsByTagName("node")
        val phones = (0 until rows.length).map { rows.item(it) as org.w3c.dom.Element }
            .filter { it.getAttribute("resource-id") in WhatsAppPhoneInfo.phoneFieldIds }
            .map { it.getAttribute("text") }
        assertTrue(phones.any { WhatsAppTargetMatching.phone(it) == "256780559481" })
        assertFalse(phones.any { WhatsAppTargetMatching.phone(it) == "256780559482" })
    }
}
