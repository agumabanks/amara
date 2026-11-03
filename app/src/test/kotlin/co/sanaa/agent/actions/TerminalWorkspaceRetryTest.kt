package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class TerminalWorkspaceRetryTest {
    private val app="com.soko24.soko_seller_terminal"
    @Test fun retriesOnlyTheWorkspaceLoadErrorOnce() {
        val labels=listOf("Unable to open workspace", "Try again")
        assertTrue(TerminalWorkspaceRetry.eligible(app,labels,false))
        assertFalse(TerminalWorkspaceRetry.eligible(app,labels,true))
    }
    @Test fun rejectsOtherAppsAndUnrelatedRetryButtons() {
        assertFalse(TerminalWorkspaceRetry.eligible("com.whatsapp",listOf("Workspace failed","Try again"),false))
        assertFalse(TerminalWorkspaceRetry.eligible(app,listOf("Payment failed","Try again"),false))
        assertFalse(TerminalWorkspaceRetry.eligible(app,listOf("Workspace","Try again"),false))
    }
    @Test fun neverRetriesAccountVerificationOrPayment() {
        for (protected in listOf("OTP", "Enter your phone number", "Payment", "Confirm sale"))
            assertFalse(TerminalWorkspaceRetry.eligible(app,listOf("Workspace failed",protected,"Try again"),false))
    }
    @Test fun restartDoesNotDiscardPaymentOrCredentialScreens() {
        assertTrue(TerminalWorkspaceRetry.protectsSession(listOf("Payment failed", "Retry")))
        assertTrue(TerminalWorkspaceRetry.protectsSession(listOf("Password", "Try again")))
        assertFalse(TerminalWorkspaceRetry.protectsSession(listOf("Could not connect", "Try again")))
    }
    @Test fun requiresAnExactRetryLabelAndErrorContext() {
        assertFalse(TerminalWorkspaceRetry.eligible(app,listOf("Workspace error","Try again later"),false))
        assertTrue(TerminalWorkspaceRetry.eligible(app,listOf("Could not load your workspace","TRY AGAIN"),false))
    }
}
