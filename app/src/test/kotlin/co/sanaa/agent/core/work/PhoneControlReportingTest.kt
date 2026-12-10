package co.sanaa.agent.core.work

import org.junit.Assert.*
import org.junit.Test

class PhoneControlReportingTest {
    @Test fun missingPhoneControlIsNotMisreportedAsHumanPhoneUse() {
        val reason=AmaraWorkLoop.ownerYieldSummary(false)
        assertTrue(reason.contains("disconnected"))
        assertTrue(reason.contains("Accessibility"))
        assertFalse(reason.contains("phone in use"))
    }
    @Test fun boundPhoneControlKeepsTheOwnerTakeoverExplanation() {
        assertTrue(AmaraWorkLoop.ownerYieldSummary(true).contains("yielded to the owner"))
    }
}
