package co.sanaa.agent.actions

/**
 * WG-03: Structured navigation outcomes for WhatsApp group operations.
 * Replaces Boolean-only navigation diagnostics with typed results.
 */
object WhatsAppNavigationOutcome {

    /** Result of a navigation attempt to a specific group. */
    sealed class NavigationResult {
        /** Successfully navigated to the exact target conversation. */
        data class Success(val method: NavigationMethod) : NavigationResult()

        /** Navigation failed with a specific, actionable reason. */
        data class Failure(val code: FailureCode, val detail: String) : NavigationResult()
    }

    /** How the navigation was achieved. */
    enum class NavigationMethod {
        EXACT_MATCH,
        NOTIFICATION_ROUTE,
        SEARCH_RESULT,
        DIRECTORY_LOOKUP
    }

    /** Structured failure codes — distinct from delivery outcomes. */
    enum class FailureCode {
        NO_RESULT,
        MULTIPLE_EXACT_CANDIDATES,
        MISSING_SEARCH_CONTROL,
        STALE_TEXT_READBACK,
        UNSUPPORTED_LAYOUT,
        NO_FOREGROUND,
        POSTING_RESTRICTED,
        SEARCH_SURFACE_UNAVAILABLE,
        SEARCH_TRANSITION_FAILED,
        OWNER_INTERRUPTED,
        TARGET_MISMATCH,
        GROUP_NOT_FOUND,
        ARCHIVED_GROUP,
        PERMISSION_DENIED
    }

    /** Read-only verification result — does NOT imply posting permission. */
    sealed class ReadVerification {
        /** The exact conversation was found and is readable. */
        data class Readable(val title: String, val hasComposer: Boolean) : ReadVerification()

        /** The conversation was found but composer is absent (admin-only/read-only). */
        data class ReadOnly(val title: String) : ReadVerification()

        /** The conversation could not be verified as readable. */
        data class Unreadable(val code: FailureCode, val detail: String) : ReadVerification()
    }

    /** Send authorization result — requires fresh permission + exact target. */
    sealed class SendAuthorization {
        /** Fresh directory/owner permission verified, exact target confirmed. */
        data class Authorized(val targetPackage: String) : SendAuthorization()

        /** Send is not authorized — with specific reason. */
        data class Denied(val code: FailureCode, val detail: String) : SendAuthorization()
    }

    /** Whether a navigation failure is potentially recoverable with a retry. */
    fun isRetryable(code: FailureCode): Boolean = code in setOf(
        FailureCode.NO_FOREGROUND,
        FailureCode.STALE_TEXT_READBACK,
        FailureCode.SEARCH_SURFACE_UNAVAILABLE,
        FailureCode.SEARCH_TRANSITION_FAILED
    )

    /** Whether a navigation failure indicates a permission/policy issue (not retryable). */
    fun isPermissionIssue(code: FailureCode): Boolean = code in setOf(
        FailureCode.POSTING_RESTRICTED,
        FailureCode.PERMISSION_DENIED,
        FailureCode.MULTIPLE_EXACT_CANDIDATES
    )
}
