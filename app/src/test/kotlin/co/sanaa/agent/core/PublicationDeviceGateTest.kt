package co.sanaa.agent.core

import org.junit.Assert.*
import org.junit.Test

class PublicationDeviceGateTest {
    @Test fun onlyLowChargeOrOfflineHoldsPosting() {
        for (charge in 0..100) for (online in listOf(false, true)) {
            val reason = PublicationDeviceGate.reason(charge, online)
            assertEquals(charge <= 15 || !online, reason != null)
        }
        assertNull(PublicationDeviceGate.reason(16, true))
        assertNull(PublicationDeviceGate.reason(40, true))
    }
    @Test fun unknownChargePreservesPriorLowBatteryHold() {
        assertNotNull(PublicationDeviceGate.reason(-1, true, true))
        assertNull(PublicationDeviceGate.reason(-1, true, false))
    }
}
