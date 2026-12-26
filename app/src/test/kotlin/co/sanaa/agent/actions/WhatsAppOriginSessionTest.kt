package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppOriginSessionTest {
    private val proof=WhatsAppOriginSession("route-a","Same name","same question",7,1000)
    @Test fun proofIsBoundToTheOriginalRouteDespiteEqualDisplayContent() {
        assertTrue(proof.matches("route-a","Same name","same question",7,2000))
        assertFalse(proof.matches("route-b","Same name","same question",7,2000))
        assertFalse(proof.matches("route-a","Same name","corrected question",7,2000))
        assertFalse(proof.matches("route-a","Same name","same question",8,2000))
    }
    @Test fun expiryClockResetAndMissingBindingsRequireNewNavigation() {
        assertFalse(proof.matches("route-a","Same name","same question",7,121001))
        assertFalse(proof.matches("route-a","Same name","same question",7,999))
        assertFalse(WhatsAppOriginSession("","","",-1,0).matches("","","",-1,1))
    }
}
