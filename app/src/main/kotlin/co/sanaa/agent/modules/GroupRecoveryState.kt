package co.sanaa.agent.modules

/**
 * Typed group recovery stages and dispositions.
 * Legacy reason classification is for display; dispatch admission uses durable receipt states.
 */
object GroupRecoveryState {

    /** Stable reason codes for group holds. Human wording is presentation only. */
    enum class ReasonCode {
        NO_FAILURE,
        PRE_SEND_TRANSIENT,
        DESTINATION_NOT_FOUND,
        DESTINATION_AMBIGUOUS,
        POSTING_RESTRICTED,
        PERMISSION_OFF,
        DEVICE_NOT_READY,
        DISPATCH_UNCERTAIN,
        VERIFY_PENDING,
        VERIFIED,
        RECONCILIATION_UNRESOLVED
    }

    /** Typed recovery stages. */
    enum class Stage {
        IDLE,
        RECOVERY_CHECK,
        PRE_SEND,
        DESTINATION_LOOKUP,
        POSTING,
        VERIFICATION,
        RECONCILIATION,
        RESOLVED
    }

    /** Recovery disposition — the actionable outcome of a recovery check. */
    enum class Disposition {
        NONE,
        RESUMED_FUTURE_CADENCE,
        RECONCILED_VERIFIED,
        HELD_UNRESOLVED,
        HELD_POLICY,
        HELD_PERMISSION,
        HELD_DEVICE
    }

    /** Maps a reason string to a stable ReasonCode. */
    fun classify(reason: String): ReasonCode = when {
        reason.isBlank() -> ReasonCode.NO_FAILURE
        reason.contains("Pre-send catalogue network failure", true) -> ReasonCode.PRE_SEND_TRANSIENT
        // The transaction ledger records FAILED only when the final external send
        // trigger was not dispatched. Keep the next normal cadence available;
        // a second failure still trips WhatsAppGroupSettings' failure hold.
        reason == "Group publication: Failed(reason=external trigger was never dispatched.)" ||
            reason == "Group publication: recipient_composer_unverified" -> ReasonCode.PRE_SEND_TRANSIENT
        reason.contains("recipient_unavailable", true) -> ReasonCode.DESTINATION_NOT_FOUND
        reason.contains("recipient_not_unique", true) -> ReasonCode.DESTINATION_AMBIGUOUS
        reason.contains("posting restricted", true) || reason.contains("admin", true) -> ReasonCode.POSTING_RESTRICTED
        reason.contains("permission is unavailable", true) || reason.contains("send permission", true) -> ReasonCode.PERMISSION_OFF
        reason.contains("foreground", true) || reason.contains("device not ready", true) -> ReasonCode.DEVICE_NOT_READY
        // These failures occur before WhatsApp can select the exact group or before
        // the signed shop scope is available. They are recoverable device/session
        // blockers, not evidence that an external send may have happened.
        reason == "Group publication: picker_search" || reason == "Group publication: picker_import_unavailable" ||
            reason.startsWith("Exact group conversation unavailable before send: search_input:") ||
            reason.startsWith("Exact group conversation unavailable before send: search_result:") ||
            reason.contains("search_surface:", true) ||
            reason.contains("search control unavailable", true) ||
            reason.contains("Terminal shop verification could not refresh", true) ||
            reason.contains("Terminal shop verification unavailable", true) ||
            reason.contains("open Terminal to restore its session", true) ||
            reason.contains("Terminal session recovery could not open the installed app", true) ||
            reason.contains("Terminal session still unavailable after reopening", true) -> ReasonCode.DEVICE_NOT_READY
        reason.contains("Uncertain", true) || reason.contains("may have been dispatched", true) -> ReasonCode.DISPATCH_UNCERTAIN
        reason.contains("verification pending", true) || reason.contains("VERIFICATION_PENDING", true) -> ReasonCode.VERIFY_PENDING
        reason.trim().equals("VERIFIED", true) -> ReasonCode.VERIFIED
        reason.contains("recovery check unresolved", true) -> ReasonCode.RECONCILIATION_UNRESOLVED
        else -> ReasonCode.RECONCILIATION_UNRESOLVED
    }

    /** Whether a reason code represents an uncertain dispatch that must NOT be retried. */
    fun isUncertain(code: ReasonCode): Boolean = code in setOf(
        ReasonCode.DISPATCH_UNCERTAIN,
        ReasonCode.VERIFY_PENDING,
        ReasonCode.RECONCILIATION_UNRESOLVED
    )

    /** Whether a reason code represents a permission/policy block. */
    fun isPermissionBlock(code: ReasonCode): Boolean = code in setOf(
        ReasonCode.POSTING_RESTRICTED,
        ReasonCode.PERMISSION_OFF
    )
}
