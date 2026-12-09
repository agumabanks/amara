package co.sanaa.agent.actions

/** Revealing a clipped receipt is read-only; it never substitutes for observing it. */
internal object WhatsAppPhotoReceiptViewport {
    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun contains(other: Bounds) = other.right > other.left && other.bottom > other.top &&
            left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom
    }
    fun reveal(ownerOn: Boolean, ownerActive: Boolean, exactConversation: Boolean,
        completeCaption: Boolean, photo: Boolean, matchingCaptions: Int, attempts: Int,
        sameWindow: Boolean, listId: String, scrollable: Boolean, viewport: Bounds,
        row: Bounds, marker: Bounds, markerState: String, markerVisible: Boolean): Boolean =
        ownerOn && !ownerActive && exactConversation && completeCaption && photo && matchingCaptions == 1 &&
            attempts in 0..2 && sameWindow && listId == "android:id/list" && scrollable &&
            markerState in setOf("sent", "delivered", "read", "seen") && !markerVisible &&
            row.contains(marker) && marker.bottom > viewport.bottom && marker.top >= viewport.top &&
            viewport.right > viewport.left && viewport.bottom > viewport.top
}
