package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppGroupNameRepairTest {
    @Test fun incompleteOrAmbiguousDiscoveryCannotRenameASavedDestination() {
        val page = listOf("Campus Group Sales", "Campus\u00a0Group SALES", "Other group")
        val collisions = WhatsAppGroupNameRepair.collisionsOnPage(page)
        assertEquals(page.take(2).toSet(), collisions)
        assertTrue(WhatsAppGroupNameRepair.repairCandidates(page, collisions, true).isEmpty())
        assertEquals(page, WhatsAppGroupNameRepair.repairCandidates(page, emptySet(), true))
        assertTrue(WhatsAppGroupNameRepair.repairCandidates(page, emptySet(), false).isEmpty())
    }
    @Test fun uniquelyObservedCompleteGroupRepairsLegacyName() {
        assertEquals("THE GREAT STAHIZA OBs & OGs", WhatsAppGroupNameRepair.resolve(
            "THE GREAT STAHIZA OB…", listOf("THE GREAT STAHIZA OB…"), listOf("THE GREAT STAHIZA OBs & OGs")))
    }
    @Test fun refusesTwoPossibleGroupsAndExistingCompleteIdentity() {
        assertNull(WhatsAppGroupNameRepair.resolve("Campus Group…", listOf("Campus Group…"),
            listOf("Campus Group Sales", "Campus Group Alumni")))
        assertNull(WhatsAppGroupNameRepair.resolve("Campus Group…", listOf("Campus Group…", "Campus Group Sales"),
            listOf("Campus Group Sales")))
        assertNull(WhatsAppGroupNameRepair.resolve("Campus Group…", listOf("Campus Group…", "Campus Gro…"),
            listOf("Campus Group Sales")))
    }
    @Test fun refusesShortPartialOrAlreadyCompleteNames() {
        assertNull(WhatsAppGroupNameRepair.resolve("Camp…", listOf("Camp…"), listOf("Campus Group Sales")))
        assertNull(WhatsAppGroupNameRepair.resolve("Campus Group…", listOf("Campus Group…"), listOf("Campus Group Sal…")))
        assertNull(WhatsAppGroupNameRepair.resolve("Campus Group", listOf("Campus Group"), listOf("Campus Group Sales")))
    }
    @Test fun normalizesInvisibleMarksWithoutChangingObservedIdentity() {
        assertEquals("Campus Group Sales", WhatsAppGroupNameRepair.resolve("\u200eCampus\u00a0 Group...",
            listOf("\u200eCampus\u00a0 Group..."), listOf("Campus Group Sales")))
    }
}
