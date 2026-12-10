package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppReservedGroupTargetTest {
    @Test fun legacySelfRowsCannotBecomeGroups() {
        for (name in listOf("You", " You (You) ", "Message yourself", "My status", "My statuses"))
            assertTrue(WhatsAppReservedGroupTarget.matches(name))
        for (name in listOf("Naalya E-Trade", "Soko 24 Business Club.", "Youth Association"))
            assertFalse(WhatsAppReservedGroupTarget.matches(name))
    }
}
