package co.sanaa.agent.modules

/**
 * A recovery schedule needs durable evidence about dispatch, not an error-string guess.
 * WG-02: Now uses typed GroupRecoveryState for all control decisions.
 */
object GroupRecoveryPolicy {

    enum class DispatchEvidence {
        NOT_STARTED, CANCELLED, EXPIRED, FAILED, CLAIMED, ACTING, VERIFICATION_PENDING, UNCERTAIN, VERIFIED, UNKNOWN
    }

    fun canRetry(workKey: String, dispatchState: String, unresolvedDispatch: Boolean): Boolean =
        canRetryTyped(workKey, runCatching { DispatchEvidence.valueOf(dispatchState) }
            .getOrDefault(DispatchEvidence.UNKNOWN), unresolvedDispatch)

    fun canRetryTyped(workKey: String, dispatchState: DispatchEvidence, unresolvedDispatch: Boolean): Boolean =
        workKey.isNotBlank() && !unresolvedDispatch && dispatchState in setOf(
            DispatchEvidence.NOT_STARTED, DispatchEvidence.CANCELLED, DispatchEvidence.EXPIRED, DispatchEvidence.FAILED)

    /** A verified receipt may resume future cadence; it must never be retried. */
    fun canResumeFuture(workKey: String, dispatchState: String, unresolvedDispatch: Boolean,
        verifiedReceiptMatches: Boolean): Boolean =
        canRetry(workKey, dispatchState, unresolvedDispatch) ||
            (workKey.isNotBlank() && dispatchState == "VERIFIED" && !unresolvedDispatch && verifiedReceiptMatches)

    /**
     * Check if a recovery check should use read-only verification (no send).
     * True for uncertain dispatches — we want to verify, not resend.
     */
    fun shouldVerifyOnly(reasonCode: GroupRecoveryState.ReasonCode): Boolean {
        return GroupRecoveryState.isUncertain(reasonCode)
    }

    /**
     * Check if a group hold should block future promotions.
     */
    fun shouldHold(reasonCode: GroupRecoveryState.ReasonCode): Boolean {
        return reasonCode != GroupRecoveryState.ReasonCode.NO_FAILURE &&
            reasonCode != GroupRecoveryState.ReasonCode.VERIFIED &&
            reasonCode != GroupRecoveryState.ReasonCode.PRE_SEND_TRANSIENT
    }
}
