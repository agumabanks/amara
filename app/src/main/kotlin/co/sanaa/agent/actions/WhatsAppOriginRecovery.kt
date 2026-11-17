package co.sanaa.agent.actions

/** Read toward the latest messages only inside the freshly proven original chat. */
internal object WhatsAppOriginRecovery {
    suspend fun seek(attempt: Int, expanded: Boolean, permitted: () -> Boolean,
        exact: () -> Boolean, jump: suspend () -> Boolean, scroll: () -> Boolean): Boolean {
        if (attempt !in setOf(30, 40, 50) || expanded || !permitted() || !exact()) return false
        if (jump()) return true
        if (!permitted() || !exact()) return false
        return scroll()
    }
}
