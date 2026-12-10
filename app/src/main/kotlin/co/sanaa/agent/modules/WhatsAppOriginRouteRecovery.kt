package co.sanaa.agent.modules

/** Recover only WhatsApp-owned routes. Never fall back to a guessed name/number. */
internal object WhatsAppOriginRouteRecovery {
    const val UNAVAILABLE = "The original WhatsApp notification route is unavailable or expired"
    suspend fun open(
        identity: String,
        attempt: (String) -> Boolean,
        listenerBound: () -> Boolean,
        requestRebind: () -> Unit,
        settle: suspend () -> Unit,
    ): Boolean {
        if(identity.isBlank()) return false
        if(attempt(identity)) return true
        if(!listenerBound()) requestRebind()
        repeat(20) {
            settle()
            // The route map reconstructs only creatorPackage-verified active notifications.
            if(listenerBound() && attempt(identity)) return true
        }
        return false
    }
    fun recoverableFailure(reason: String): Boolean = reason != UNAVAILABLE
}
