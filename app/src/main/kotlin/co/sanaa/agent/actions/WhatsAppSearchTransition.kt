package co.sanaa.agent.actions

/** Wait for the actual search editor; a successful click is not a navigation receipt. */
internal object WhatsAppSearchTransition {
    suspend fun withFallback(primary: suspend () -> Boolean, foreground: () -> Boolean,
        fallback: suspend () -> Boolean): Boolean {
        if (primary()) return true
        return foreground() && fallback()
    }

    suspend fun open(
        ready: () -> Boolean,
        foreground: () -> Boolean,
        click: () -> Boolean,
        settle: suspend () -> Unit
    ): Boolean {
        var clicked = false
        repeat(20) {
            if (!foreground()) return false
            if (ready()) return true
            // Retry controls that have not mounted, but never double-click after dispatch.
            if (!clicked) clicked = click()
            settle()
        }
        return foreground() && ready()
    }
}
