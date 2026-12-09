package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppPhotoReceiptViewportTest {
    private val viewport = WhatsAppPhotoReceiptViewport.Bounds(0, 190, 720, 1475)
    private val row = WhatsAppPhotoReceiptViewport.Bounds(159, 440, 709, 1720)
    private val marker = WhatsAppPhotoReceiptViewport.Bounds(632, 1672, 675, 1695)
    private fun reveal(ownerOn: Boolean = true, ownerActive: Boolean = false, exact: Boolean = true,
        complete: Boolean = true, photo: Boolean = true, matches: Int = 1, attempts: Int = 0,
        sameWindow: Boolean = true, list: String = "android:id/list", scrollable: Boolean = true,
        status: String = "sent", visible: Boolean = false,
        markerBounds: WhatsAppPhotoReceiptViewport.Bounds = marker) =
        WhatsAppPhotoReceiptViewport.reveal(ownerOn, ownerActive, exact, complete, photo, matches,
            attempts, sameWindow, list, scrollable, viewport, row, markerBounds, status, visible)

    @Test fun aLongMatchingPhotoCaptionCanRevealItsAlreadySentMarkerBelowTheViewport() {
        assertTrue(reveal())
        // Existing receipt-window scrolling intentionally preserves matching rows.
        assertFalse(WhatsAppPhotoReceiptWindow.scroll(119, true))
        assertFalse(reveal(visible = true, markerBounds = WhatsAppPhotoReceiptViewport.Bounds(632, 1422, 675, 1445)))
    }
    @Test fun pendingFailedAndUnknownMarkersRemainUnverified() {
        for (status in listOf("", "pending", "sending", "failed", "retry")) assertFalse(reveal(status = status))
    }
    @Test fun ownerStopTakeoverAmbiguityAndWindowChangesPreventScrolling() {
        assertFalse(reveal(ownerOn = false)); assertFalse(reveal(ownerActive = true))
        assertFalse(reveal(exact = false)); assertFalse(reveal(complete = false)); assertFalse(reveal(photo = false))
        assertFalse(reveal(matches = 2)); assertFalse(reveal(sameWindow = false))
        assertFalse(reveal(list = "other:list")); assertFalse(reveal(scrollable = false))
        assertFalse(reveal(attempts = 3))
    }
    @Test fun anotherRowsMarkerOrAnUnmeasurableMarkerCannotDriveTheScroll() {
        assertFalse(reveal(markerBounds = WhatsAppPhotoReceiptViewport.Bounds(0, 0, 0, 0)))
        assertFalse(reveal(markerBounds = WhatsAppPhotoReceiptViewport.Bounds(632, 1730, 675, 1750)))
        assertFalse(reveal(markerBounds = WhatsAppPhotoReceiptViewport.Bounds(710, 1672, 720, 1695)))
    }
    @Test fun actualOppoClippedFooterCanRevealWithoutUsingItsInvertedBoundsAsTapCoordinates() {
        val clippedRow = WhatsAppPhotoReceiptViewport.Bounds(159, 190, 709, 1475)
        val clippedMarker = WhatsAppPhotoReceiptViewport.Bounds(632, 1515, 675, 1475)
        assertTrue(WhatsAppPhotoReceiptViewport.reveal(true, false, true, true, true, 1, 0, true,
            "android:id/list", true, viewport, clippedRow, clippedMarker, "sent", false))
        assertTrue(WhatsAppPhotoReceiptViewport.below(viewport, clippedRow.copy(bottom = 1720), clippedMarker))
        assertFalse(WhatsAppPhotoReceiptViewport.below(viewport, clippedRow,
            clippedMarker.copy(bottom = 1474)))
        assertFalse(WhatsAppPhotoReceiptViewport.below(viewport, clippedRow.copy(bottom = 1474), clippedMarker))
        assertFalse(WhatsAppPhotoReceiptViewport.below(viewport, clippedRow,
            clippedMarker.copy(left = 710, right = 720)))
    }
}
