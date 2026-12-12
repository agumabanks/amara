package co.sanaa.agent.actions

/** Read toward the latest messages only inside the freshly proven original chat. */
internal object WhatsAppOriginRecovery {
    // Spend the same three reads sooner once the exact routed chat is visible.
    // Keep a full wait for slow launches and an extra check after each move.
    class ReadWindow {
        private var next = 10
        private var reads = 0
        fun slot(attempt: Int, exact: () -> Boolean): Int? {
            if (reads >= 3 || attempt < next || !exact()) return null
            next = attempt + 10
            return 30 + 10 * reads++
        }
    }

    suspend fun seek(attempt: Int, expanded: Boolean, permitted: () -> Boolean,
        exact: () -> Boolean, jump: suspend () -> Boolean, scroll: () -> Boolean): Boolean {
        if (attempt !in setOf(30, 40, 50) || expanded || !permitted() || !exact()) return false
        if (jump()) return true
        if (!permitted() || !exact()) return false
        return scroll()
    }
}
