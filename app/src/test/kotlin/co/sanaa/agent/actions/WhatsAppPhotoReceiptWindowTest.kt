package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppPhotoReceiptWindowTest {
    @Test fun onlyFreshMissingRowsSeekTheLatestMessagesTwice() {
        val budget=WhatsAppReceiptBudget(false)
        assertFalse(budget.seekLatest(2900,false))
        assertFalse(budget.seekLatest(3000,true))
        assertTrue(budget.seekLatest(3000,false))
        assertFalse(budget.seekLatest(7000,false))
        assertTrue(budget.seekLatest(8100,false))
        assertFalse(budget.seekLatest(16000,false))
        assertFalse(WhatsAppReceiptBudget(true).seekLatest(6000,false))
    }
    @Test fun uploadHasAReadOnlyMinuteWithoutSearchingAwayFromItsVisibleBubble() {
        assertEquals(60_000L,WhatsAppPhotoReceiptWindow.ATTEMPTS*WhatsAppPhotoReceiptWindow.POLL_MS)
        for (attempt in 0 until WhatsAppPhotoReceiptWindow.ATTEMPTS) {
            assertFalse(WhatsAppPhotoReceiptWindow.locate(attempt,true))
            assertFalse(WhatsAppPhotoReceiptWindow.scroll(attempt,true))
        }
    }
    @Test fun lostRowsAreLocatedOnlyAfterTheInitialUploadWindow() {
        for (attempt in 0 until 60) {
            assertFalse(WhatsAppPhotoReceiptWindow.locate(attempt,false))
            assertFalse(WhatsAppPhotoReceiptWindow.scroll(attempt,false))
        }
        assertTrue(WhatsAppPhotoReceiptWindow.locate(60,false))
        assertTrue(WhatsAppPhotoReceiptWindow.scroll(60,false))
        assertFalse(WhatsAppPhotoReceiptWindow.locate(61,false))
    }

    @Test fun locatorAndBrieflyRebindingBubbleStayInView() {
        val budget=WhatsAppReceiptBudget(false)
        assertFalse(budget.historyScroll(60,false,true))
        assertFalse(budget.historyScroll(63,true,false))
        assertFalse(budget.historyScroll(64,false,false))
        assertTrue(budget.historyScroll(68,false,false))
    }
}
