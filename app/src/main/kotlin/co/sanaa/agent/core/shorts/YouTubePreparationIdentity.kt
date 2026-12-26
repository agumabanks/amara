package co.sanaa.agent.core.shorts

import co.sanaa.agent.core.ShopSessionRecovery

/** Rendering and inventory reads can consume the short signed shop lease.
 * Renew BEFORE opening an upload editor, never extend or synthesize its expiry. */
internal object YouTubePreparationIdentity {
    const val MINIMUM_REMAINING_SECONDS = 150L
    suspend fun ensure(expectedScope: String, readScope: suspend () -> String,
        reopen: suspend () -> Boolean, settle: suspend () -> Unit,
        permitted: () -> Boolean = { true }): String {
        check(permitted()) { "YouTube preparation yielded to owner or changed settings" }
        val observed = ShopSessionRecovery(readScope,{ permitted() && reopen() },settle).ensure()
        check(permitted()) { "YouTube preparation yielded to owner or changed settings" }
        check(expectedScope.isNotBlank() && observed == expectedScope) {
            "Terminal shop changed before YouTube import; no upload dispatched"
        }
        return observed
    }
}
