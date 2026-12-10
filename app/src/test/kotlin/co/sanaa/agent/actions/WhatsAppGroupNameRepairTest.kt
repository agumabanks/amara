package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppGroupNameRepairTest {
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
