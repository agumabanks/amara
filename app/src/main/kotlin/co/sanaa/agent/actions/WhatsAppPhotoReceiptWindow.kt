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

/** A slow tablet can spend seconds per read. Count elapsed time as well as
 * polls, and reserve search for an absent row in a freshly proven chat. */
internal class WhatsAppReceiptBudget(private val existing:Boolean) {
    private var nextHeaderAt=0L
    private var renewals=0
    private var searched=false
    private var latestChecks=0
    private var lastAnchor = -1

    // Results and expanded captions can disappear for one render as the pane rebinds.
    // Never scroll past the result on the same poll that returned from search.
    fun historyScroll(attempt: Int, visible: Boolean, returnedFromSearch: Boolean): Boolean {
        if (visible || returnedFromSearch) lastAnchor = attempt
        return WhatsAppPhotoReceiptWindow.scroll(attempt, visible) && attempt % 4 == 0 &&
            attempt - lastAnchor >= 3
    }
    // A freshly sent photo belongs at the bottom. Do not start a search
    // in older history while the viewport is still parked on an older row.
    fun seekLatest(elapsed:Long, visible:Boolean):Boolean {
        if(existing || visible || searched || latestChecks>=2 ||
            elapsed !in (3000L+latestChecks*5000L)..20000L)return false
        latestChecks++
        return true
    }
    fun renew(elapsed:Long):Boolean {
        if(renewals>=3 || elapsed<nextHeaderAt)return false
        renewals++
        nextHeaderAt=elapsed+8_000L
        return true
    }
    fun locate(elapsed:Long,attempt:Int,visible:Boolean,bound:Boolean):Boolean {
        if(searched || visible || !bound || elapsed<0 || attempt<2)return false
        val ready=if(existing)elapsed>=1_000L else elapsed>=30_000L &&
            (attempt>=WhatsAppPhotoReceiptWindow.LOCATE_AFTER || elapsed>=31_000L)
        if(ready)searched=true
        return ready
    }
}
