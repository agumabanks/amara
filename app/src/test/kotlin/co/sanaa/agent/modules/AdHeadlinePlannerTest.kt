package co.sanaa.agent.modules

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AdHeadlinePlannerTest {
    @Test fun groqReceivesFullTitleEvenForKnownProducts()=runBlocking {
        val full="Self-Inking Stamp - ORIGINAL - Blue Ink"
        var calls=0
        assertEquals("Self-Inking Stamp",AdHeadlinePlanner.choose(full) { prompt ->
            calls++;assertTrue(prompt.contains(full));assertTrue(prompt.contains("TWO or THREE"));"Self-Inking Stamp"
        })
        assertEquals(1,calls)
    }
    @Test fun modelCanIdentifyOfferingBeforeCatalogueSuffix()=runBlocking {
        val full="Sanaa SACCO Management System - Complete Multi-Branch Loan & Savings Solution"
        assertEquals("SACCO Management System",AdHeadlinePlanner.choose(full) { "SACCO Management System" })
        assertNull(AdHeadline.validated(full,full))
        assertNull(AdHeadline.validated(full,"SACCO Management System Solution"))
        assertNull(AdHeadline.validated(full,"Best Finance Software"))
    }
    @Test fun outageNeverRestoresLongTitle()=runBlocking {
        assertEquals("Date Stamp",AdHeadlinePlanner.choose("Sanaa Date Stamp") { throw IllegalStateException("offline") })
        try {
            AdHeadlinePlanner.choose("Sanaa SACCO Management System Complete Loan Savings Solution") { "Complete Loan Savings Solution" }
            fail("Unusable model output must hold the unfamiliar offering")
        }catch(_:AdHeadlineUnavailable) { }
    }
}
