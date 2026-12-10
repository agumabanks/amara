package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppGroupInfoAwaitTest {
    @Test fun explicitGroupTitleDescriptionCanExposeTheFullNameWhenTextIsShortened() {
        assertEquals("Complete Group Name", WhatsAppGroupInfoAwait.titleValue("Complete…", "Complete Group Name, Edit name"))
        assertEquals("Complete Group Name", WhatsAppGroupInfoAwait.titleValue(null, "Complete Group Name, Edit name"))
        assertNull(WhatsAppGroupInfoAwait.titleValue("Complete…", "Complete Group Name"))
        assertNull(WhatsAppGroupInfoAwait.titleValue(null, "Complete…"))
    }

    @Test fun repeatedFullTitleNodesRemainOneIdentityAndDifferentTitlesDoNot() {
        assertEquals("Complete Group Name", WhatsAppGroupInfoAwait.uniqueFullName(listOf("Complete Group Name", "", "Complete Group Name", "Complete…")))
        assertNull(WhatsAppGroupInfoAwait.uniqueFullName(listOf("Complete Group Name", "Different Group Name")))
        assertNull(WhatsAppGroupInfoAwait.uniqueFullName(listOf("Complete…", "")))
    }

    @Test fun memberCountCardMustExplicitlyIdentifyAGroup() {
        assertTrue(WhatsAppGroupInfoAwait.isGroupDetails("Group · 404 members"))
        assertTrue(WhatsAppGroupInfoAwait.isGroupDetails("Group\u00a0·\u00a0111 members"))
        assertFalse(WhatsAppGroupInfoAwait.isGroupDetails("Contact · 1 member"))
        assertFalse(WhatsAppGroupInfoAwait.isGroupDetails(""))
    }

    @Test fun aTitlePaintedBeforeItsGroupDetailsDoesNotEndTheCheck() = runBlocking {
        var reads = 0
        var waits = 0
        val info = WhatsAppGroupInfoAwait.await(
            read = { reads++; WhatsAppGroupInfoAwait.Info("Complete Group Name", reads >= 3) },
            settle = { waits++ })
        assertEquals(3, reads)
        assertEquals(2, waits)
        assertTrue(info.groupDetails)
    }

    @Test fun absentGroupDetailsStopAtTheBoundWithoutBecomingProof() = runBlocking {
        var reads = 0
        var waits = 0
        val info = WhatsAppGroupInfoAwait.await(
            read = { reads++; WhatsAppGroupInfoAwait.Info("Complete Group Name", false) },
            settle = { waits++ }, attempts = 4)
        assertEquals(4, reads)
        assertEquals(3, waits)
        assertFalse(info.groupDetails)
    }
}
