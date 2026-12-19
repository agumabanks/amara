package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class TerminalRecoveryObservationTest {
    private val app="com.soko24.soko_seller_terminal"
    @Test fun knownWorkspaceFailureRemainsOneAllowlistedRetry() {
        val text=listOf("Could not load your workspace","Try again")
        assertEquals("workspace_load_retry_available",TerminalRecoveryObservation.classify(app,text))
        assertTrue(TerminalWorkspaceRetry.eligible(app,text,false))
        assertFalse(TerminalWorkspaceRetry.eligible(app,text,true))
    }
    @Test fun unfamiliarRetryIsEvidenceAndNeverAuthorityToTap() {
        for(labels in listOf(listOf("Retry"),listOf("Temporarily unavailable","Retry"),listOf("Workspace failed","Retry"))) {
            assertEquals("unclassified_retry",TerminalRecoveryObservation.classify(app,labels))
            assertFalse(TerminalWorkspaceRetry.eligible(app,labels,false))
        }
    }
    @Test fun authenticationAndTransactionRetriesCannotBecomeWorkspaceRecovery() {
        assertEquals("account_authentication",TerminalRecoveryObservation.classify(app,listOf("Enter your phone number","Retry")))
        val text=listOf("Payment transaction failed in workspace","Try again")
        assertEquals("unclassified_retry",TerminalRecoveryObservation.classify(app,text))
        assertFalse(TerminalWorkspaceRetry.eligible(app,text,false))
    }
    @Test fun retryOrAuthenticationScreenCannotBeDeclaredReadyFromCachedShopEvidence() {
        for(state in listOf("foreign_app","account_authentication","staff_lock","workspace_load_retry_available","unclassified_retry"))
            assertTrue(TerminalRecoveryObservation.blocksSessionReady(state))
        assertFalse(TerminalRecoveryObservation.blocksSessionReady("point_of_sale"))
        assertFalse(TerminalRecoveryObservation.blocksSessionReady("unclassified"))
    }
    @Test fun distinguishesForeignAppStaffLockAndVerifiedHomeWithoutRawText() {
        assertEquals("foreign_app",TerminalRecoveryObservation.classify("com.whatsapp",listOf("Workspace failed","Try again")))
        assertEquals("staff_lock",TerminalRecoveryObservation.classify(app,listOf("Staff Login")))
        assertEquals("point_of_sale",TerminalRecoveryObservation.classify(app,listOf("Point of Sale","Synthetic private item")))
    }
    @Test fun alternateAccountPromptAndStaffLockOverrideSignedShopEvidence() {
        for (lead in listOf("We’ll", "We'll")) {
            val prompt=listOf("$lead check if you already have an account", "Continue")
            assertEquals("account_authentication",TerminalRecoveryObservation.classify(app,prompt))
            assertTrue(TerminalRecoveryObservation.blocksSessionReady(TerminalRecoveryObservation.classify(app,prompt)))
            assertFalse(TerminalWorkspaceRetry.eligible(app,prompt + listOf("Workspace failed","Try again"),false))
        }
        val lock = listOf(" Staff Login ", "Workspace failed", "Try again")
        assertEquals("staff_lock",TerminalRecoveryObservation.classify(app,lock))
        assertFalse(TerminalWorkspaceRetry.eligible(app,lock,false))
    }
}
