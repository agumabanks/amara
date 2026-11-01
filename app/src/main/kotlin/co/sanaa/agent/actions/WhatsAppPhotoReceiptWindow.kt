package co.sanaa.agent.actions

/** Uploads can settle after the local bubble appears. Waiting never authorizes another send. */
internal object WhatsAppPhotoReceiptWindow {
    const val ATTEMPTS = 120
    const val POLL_MS = 500L
    const val LOCATE_AFTER = 60
    fun locate(attempt: Int, matchingRowVisible: Boolean): Boolean =
        attempt == LOCATE_AFTER && !matchingRowVisible
    fun scroll(attempt: Int, matchingRowVisible: Boolean): Boolean =
        attempt >= LOCATE_AFTER && !matchingRowVisible
}
