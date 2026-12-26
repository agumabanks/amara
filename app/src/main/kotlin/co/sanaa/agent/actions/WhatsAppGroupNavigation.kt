package co.sanaa.agent.actions

/**
 * WG-03: Exact group navigation with structured outcomes and identity binding.
 * Passes group ID/package/expected identity through open and verification.
 * Read-only verification is separate from send-authorized composer checks.
 */
object WhatsAppGroupNavigation {
    /** One additional lookup when the search button or editor failed before selection.
     * Never repeat a publication, uncertain result selection or ambiguous contact lookup. */
    internal suspend fun recoverSearchSurface(
        lookup: suspend () -> Boolean,
        failure: () -> String,
        permitted: () -> Boolean,
        settle: suspend () -> Unit,
        exact: suspend () -> Boolean,
    ): Boolean {
        if (lookup()) return true
        val reason = failure()
        if (!(reason.startsWith("search_surface:") || reason.startsWith("search_input:")) || !permitted()) return false
        settle()
        if (!permitted()) return false
        if (exact()) return true
        return permitted() && lookup()
    }

    // Retain the existing navigation contract for callers that only need verified success.
    suspend fun open(exact: suspend () -> Boolean, route: suspend () -> Boolean,
        settle: suspend () -> Unit, search: suspend () -> Boolean): Boolean =
        open("", "com.whatsapp", "", exact, route, settle, search) is
            WhatsAppNavigationOutcome.NavigationResult.Success


    /**
     * Open a specific group conversation with full identity binding.
     * Returns structured outcome — never a bare Boolean.
     *
     * @param groupIdHash Hashed stable group directory ID
     * @param targetPackage Expected package (com.whatsapp or com.whatsapp.w4b)
     * @param expectedName Expected display name for verification
     * @param exact Lambda: check if current screen is already the exact target
     * @param route Lambda: attempt notification route navigation
     * @param settle Lambda: wait for UI to settle
     * @param search Lambda: attempt search-based navigation
     */
    suspend fun open(
        groupIdHash: String,
        targetPackage: String,
        expectedName: String,
        exact: suspend () -> Boolean,
        route: suspend () -> Boolean,
        settle: suspend () -> Unit,
        search: suspend () -> Boolean
    ): WhatsAppNavigationOutcome.NavigationResult {
        // Step 1: Check if we're already on the exact target
        if (exact()) {
            return WhatsAppNavigationOutcome.NavigationResult.Success(
                WhatsAppNavigationOutcome.NavigationMethod.EXACT_MATCH
            )
        }

        // Step 2: Try notification route (bounded retries)
        if (route()) {
            repeat(12) {
                settle()
                if (exact()) {
                    return WhatsAppNavigationOutcome.NavigationResult.Success(
                        WhatsAppNavigationOutcome.NavigationMethod.NOTIFICATION_ROUTE
                    )
                }
            }
        }

        // Step 3: Fall back to search
        // Opening a read-only group can return false from a composer-oriented
        // search helper even though its exact header is now mounted.
        search()
        if (exact()) return WhatsAppNavigationOutcome.NavigationResult.Success(
            WhatsAppNavigationOutcome.NavigationMethod.SEARCH_RESULT
        )

        return WhatsAppNavigationOutcome.NavigationResult.Failure(
            WhatsAppNavigationOutcome.FailureCode.TARGET_MISMATCH,
            "Could not verify the exact group conversation"
        )
    }

    /**
     * Read-only verification: can we read this conversation's history?
     * Does NOT imply posting permission.
     */
    suspend fun verifyReadable(
        expectedName: String,
        checkTitle: suspend () -> String?,
        checkComposer: suspend () -> Boolean
    ): WhatsAppNavigationOutcome.ReadVerification {
        val title = checkTitle()
        if (title == null) {
            return WhatsAppNavigationOutcome.ReadVerification.Unreadable(
                WhatsAppNavigationOutcome.FailureCode.GROUP_NOT_FOUND,
                "Could not read conversation title"
            )
        }
        if (!WhatsAppTargetMatching.matches(title, expectedName)) {
            return WhatsAppNavigationOutcome.ReadVerification.Unreadable(
                WhatsAppNavigationOutcome.FailureCode.TARGET_MISMATCH,
                "Title mismatch: expected $expectedName"
            )
        }
        val hasComposer = checkComposer()
        return if (hasComposer) {
            WhatsAppNavigationOutcome.ReadVerification.Readable(expectedName, hasComposer = true)
        } else {
            WhatsAppNavigationOutcome.ReadVerification.ReadOnly(expectedName)
        }
    }

    /**
     * Send authorization: requires fresh permission + exact target.
     * This is the writable/send-authorized check, separate from read verification.
     */
    suspend fun authorizeSend(
        targetPackage: String,
        expectedName: String,
        checkDirectory: suspend () -> Boolean,
        checkOwnerPermission: suspend () -> Boolean,
        checkExactTarget: suspend () -> Boolean
    ): WhatsAppNavigationOutcome.SendAuthorization {
        if (!checkDirectory()) {
            return WhatsAppNavigationOutcome.SendAuthorization.Denied(
                WhatsAppNavigationOutcome.FailureCode.PERMISSION_DENIED,
                "Directory permission not available"
            )
        }
        if (!checkOwnerPermission()) {
            return WhatsAppNavigationOutcome.SendAuthorization.Denied(
                WhatsAppNavigationOutcome.FailureCode.PERMISSION_DENIED,
                "Owner permission revoked"
            )
        }
        if (!checkExactTarget()) {
            return WhatsAppNavigationOutcome.SendAuthorization.Denied(
                WhatsAppNavigationOutcome.FailureCode.TARGET_MISMATCH,
                "Exact target conversation not confirmed"
            )
        }
        return WhatsAppNavigationOutcome.SendAuthorization.Authorized(targetPackage)
    }
}
