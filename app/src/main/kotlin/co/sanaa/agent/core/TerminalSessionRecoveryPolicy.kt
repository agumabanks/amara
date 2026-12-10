package co.sanaa.agent.core
/** A verified signed shop does not depend on the current Terminal navigation labels. */
internal object TerminalSessionRecoveryPolicy {
    fun ready(homeVerified:Boolean,staffLoginObserved:Boolean,signedShopVerified:Boolean)=
        homeVerified || (!staffLoginObserved && signedShopVerified)
}
