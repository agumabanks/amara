package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppPhotoReceiptWindowTest {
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
}
