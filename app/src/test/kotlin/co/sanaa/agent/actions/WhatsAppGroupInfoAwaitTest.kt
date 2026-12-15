package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppGroupInfoAwaitTest {
    @Test fun absentSubgroupTileMustStayAbsentOnTheSameCompleteCard() {
        val missing=WhatsAppGroupInfoAwait.MissingStatus("Market")
        fun observe()=missing.observe(1,"Market",false,true)
        repeat(3) { observe() }
        assertFalse(missing.stable())
        observe()
        assertTrue(missing.stable())
        missing.observe(1,"Market",true,true)
        assertFalse(missing.stable())
        repeat(3) { observe() }
        missing.observe(2,"Market",false,true)
        assertFalse(missing.stable())
        repeat(4) { missing.observe(2,"Market Plus",false,true) }
        assertFalse(missing.stable())
        repeat(4) { missing.observe(2,"Market",false,false) }
        assertFalse(missing.stable())
    }

    @Test fun groupStatusBindsOnlyOneExactAudience() {
        val label = "Group status (Market)"
        assertTrue(WhatsAppGroupInfoAwait.exactStatusAudience("Market", listOf(label)))
        for (titles in listOf(emptyList(), listOf("My status"), listOf(label, label),
            listOf("Group status (Market Plus)"), listOf("Group status (Mar…)"), listOf(label, "Status"))) {
            assertFalse(WhatsAppGroupInfoAwait.exactStatusAudience("Market", titles))
        }
    }

    @Test fun groupStatusAcceptsTrailingSpaceOnlyInsideOneExactGroupLabel() {
        fun accepts(vararg titles: String) = WhatsAppGroupInfoAwait.exactStatusAudience("Market", titles.toList())
        val padded = "Group status (Market )"
        assertTrue(accepts(padded))
        assertFalse(accepts(padded, "My status"))
        for (invalid in listOf("Group status (Market ) +", "Group status (Market ) (Other)",
            "Group status ( Market)", "Group status (MARKET )", "Group status (Mark… )", "Group status (Market\n)"))
            assertFalse(accepts(invalid))
    }

    @Test fun transientDuplicatesAndMovingControlRestartSettlement() {
        val c = WhatsAppGroupInfoAwait.StatusControl("Market")
        assertEquals("status_control_settling", c.observe(1, "Market", true, 1, "A"))
        repeat(5) { assertEquals("status_control_ambiguous", c.observe(1, "Market", true, 2)) }
        assertEquals("status_control_settling", c.observe(1, "Market", true, 1, "A"))
        assertEquals("status_control_settling", c.observe(1, "Market", true, 1, "B"))
        assertEquals("ready", c.observe(1, "Market", true, 1, "B"))
    }

    @Test fun statusRequiresStableGroupInfoAndOneLiveControl() {
        val control = WhatsAppGroupInfoAwait.StatusControl("Market")
        assertEquals("group_title_unavailable", control.observe(1, null, false, 1))
        assertEquals("group_title_changed", control.observe(1, "Other", true, 1))
        assertEquals("group_details_unavailable", control.observe(1, "Market", false, 1))
        assertEquals("status_control_ambiguous", control.observe(1, "Market", true, 2))
        assertEquals("status_control_unavailable", control.observe(1, "Market", true, 0))
        assertEquals("status_control_settling", control.observe(1, "Market", true, 1))
        assertEquals("status_control_settling", control.observe(2, "Market", true, 1))
        assertEquals("ready", control.observe(2, "Market", true, 1))
        assertEquals("group_title_changed", control.observe(2, "Other", true, 1))
        assertEquals("status_control_settling", control.observe(2, "Market", true, 1))
    }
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
        assertTrue(WhatsAppGroupInfoAwait.isGroupDetails("\u200eGroup • 404 members"))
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
