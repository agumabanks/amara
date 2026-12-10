package co.sanaa.agent.actions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WhatsAppRecipientWaitTest {
    @Test fun slowReadsCannotExtendTheWallClockBudget()=runBlocking {
        var now=0L;var reads=0
        assertFalse(WhatsAppRecipientWait.select({true},{reads++;now+=500;false},{now+=250},timeBudgetMs=1000,clock={now}))
        assertEquals(2,reads)
    }
    @Test fun slowPickerMayBecomeReadableAfterTheOldFourSecondBudget()=runBlocking {
        var reads=0;var pauses=0
        assertTrue(WhatsAppRecipientWait.select({true},{++reads==25},{pauses++}))
        assertEquals(25,reads);assertEquals(24,pauses)
    }
    @Test fun permissionRevocationStopsBeforeAnotherSelectionAttempt()=runBlocking {
        var reads=0
        assertFalse(WhatsAppRecipientWait.select({reads<3},{reads++;false},{}))
        assertEquals(3,reads)
    }
    @Test fun absentOrAmbiguousRecipientsCannotBeForcedAndWaitIsBounded()=runBlocking {
        var reads=0;var pauses=0
        assertFalse(WhatsAppRecipientWait.select({true},{reads++;false},{pauses++},attempts=1000))
        assertEquals(60,reads);assertEquals(59,pauses)
    }
}
