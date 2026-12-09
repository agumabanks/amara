package co.sanaa.agent.actions

/** Revealing a clipped receipt is read-only; it never substitutes for observing it. */
internal object WhatsAppPhotoReceiptViewport {
    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun contains(other: Bounds) = other.right > other.left && other.bottom > other.top &&
            left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom
    }
    fun below(viewport: Bounds, row: Bounds, marker: Bounds): Boolean {
        val measured = row.contains(marker) && marker.bottom > viewport.bottom && marker.top >= viewport.top
        // OPPO clips the bottom to the viewport while retaining the offscreen top:
        // [632,1515][675,1475]. These are not usable tap coordinates. They still
        // identify a hidden footer below this clipped row; only scroll its list.
        val clipped = marker.right > marker.left && row.left <= marker.left && row.right >= marker.right &&
            row.bottom >= viewport.bottom && marker.bottom == viewport.bottom && marker.top > viewport.bottom
        return measured || clipped
    }
    fun reveal(ownerOn: Boolean, ownerActive: Boolean, exactConversation: Boolean,
        completeCaption: Boolean, photo: Boolean, matchingCaptions: Int, attempts: Int,
        sameWindow: Boolean, listId: String, scrollable: Boolean, viewport: Bounds,
        row: Bounds, marker: Bounds, markerState: String, markerVisible: Boolean): Boolean =
        ownerOn && !ownerActive && exactConversation && completeCaption && photo && matchingCaptions == 1 &&
            attempts in 0..2 && sameWindow && listId == "android:id/list" && scrollable &&
            markerState in setOf("sent", "delivered", "read", "seen") && !markerVisible &&
            below(viewport, row, marker) &&
            viewport.right > viewport.left && viewport.bottom > viewport.top
}
