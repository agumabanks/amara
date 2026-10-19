package co.sanaa.agent.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WG-03: Tests for structured navigation outcomes.
 */
class WhatsAppNavigationOutcomeTest {

    @Test
    fun `navigation result success contains method`() {
        val result = WhatsAppNavigationOutcome.NavigationResult.Success(
            WhatsAppNavigationOutcome.NavigationMethod.EXACT_MATCH
        )
        assertTrue(result is WhatsAppNavigationOutcome.NavigationResult.Success)
        assertEquals(WhatsAppNavigationOutcome.NavigationMethod.EXACT_MATCH,
            (result as WhatsAppNavigationOutcome.NavigationResult.Success).method)
    }

    @Test
    fun `navigation result failure contains code and detail`() {
        val result = WhatsAppNavigationOutcome.NavigationResult.Failure(
            WhatsAppNavigationOutcome.FailureCode.NO_RESULT,
            "No matching group found"
        )
        assertTrue(result is WhatsAppNavigationOutcome.NavigationResult.Failure)
        val failure = result as WhatsAppNavigationOutcome.NavigationResult.Failure
        assertEquals(WhatsAppNavigationOutcome.FailureCode.NO_RESULT, failure.code)
        assertEquals("No matching group found", failure.detail)
    }

    @Test
    fun `read verification readable indicates composer presence`() {
        val readable = WhatsAppNavigationOutcome.ReadVerification.Readable("Test Group", hasComposer = true)
        assertTrue(readable is WhatsAppNavigationOutcome.ReadVerification.Readable)
        assertEquals(true, (readable as WhatsAppNavigationOutcome.ReadVerification.Readable).hasComposer)
    }

    @Test
    fun `read verification read-only indicates no composer`() {
        val readOnly = WhatsAppNavigationOutcome.ReadVerification.ReadOnly("Test Group")
        assertTrue(readOnly is WhatsAppNavigationOutcome.ReadVerification.ReadOnly)
    }

    @Test
    fun `read verification unreadable contains failure code`() {
        val unreadable = WhatsAppNavigationOutcome.ReadVerification.Unreadable(
            WhatsAppNavigationOutcome.FailureCode.GROUP_NOT_FOUND,
            "Group not found in conversation list"
        )
        assertTrue(unreadable is WhatsAppNavigationOutcome.ReadVerification.Unreadable)
        val failure = unreadable as WhatsAppNavigationOutcome.ReadVerification.Unreadable
        assertEquals(WhatsAppNavigationOutcome.FailureCode.GROUP_NOT_FOUND, failure.code)
    }

    @Test
    fun `send authorization authorized contains target package`() {
        val authorized = WhatsAppNavigationOutcome.SendAuthorization.Authorized("com.whatsapp")
        assertTrue(authorized is WhatsAppNavigationOutcome.SendAuthorization.Authorized)
        assertEquals("com.whatsapp", (authorized as WhatsAppNavigationOutcome.SendAuthorization.Authorized).targetPackage)
    }

    @Test
    fun `send authorization denied contains failure code`() {
        val denied = WhatsAppNavigationOutcome.SendAuthorization.Denied(
            WhatsAppNavigationOutcome.FailureCode.PERMISSION_DENIED,
            "Directory permission not available"
        )
        assertTrue(denied is WhatsAppNavigationOutcome.SendAuthorization.Denied)
        val failure = denied as WhatsAppNavigationOutcome.SendAuthorization.Denied
        assertEquals(WhatsAppNavigationOutcome.FailureCode.PERMISSION_DENIED, failure.code)
    }

    @Test
    fun `retryable failure codes are correct`() {
        assertTrue(WhatsAppNavigationOutcome.isRetryable(WhatsAppNavigationOutcome.FailureCode.NO_FOREGROUND))
        assertTrue(WhatsAppNavigationOutcome.isRetryable(WhatsAppNavigationOutcome.FailureCode.STALE_TEXT_READBACK))
        assertTrue(WhatsAppNavigationOutcome.isRetryable(WhatsAppNavigationOutcome.FailureCode.SEARCH_SURFACE_UNAVAILABLE))
        assertTrue(WhatsAppNavigationOutcome.isRetryable(WhatsAppNavigationOutcome.FailureCode.SEARCH_TRANSITION_FAILED))
    }

    @Test
    fun `non-retryable failure codes are correct`() {
        assertFalse(WhatsAppNavigationOutcome.isRetryable(WhatsAppNavigationOutcome.FailureCode.NO_RESULT))
        assertFalse(WhatsAppNavigationOutcome.isRetryable(WhatsAppNavigationOutcome.FailureCode.MULTIPLE_EXACT_CANDIDATES))
        assertFalse(WhatsAppNavigationOutcome.isRetryable(WhatsAppNavigationOutcome.FailureCode.PERMISSION_DENIED))
        assertFalse(WhatsAppNavigationOutcome.isRetryable(WhatsAppNavigationOutcome.FailureCode.TARGET_MISMATCH))
    }

    @Test
    fun `permission issue failure codes are correct`() {
        assertTrue(WhatsAppNavigationOutcome.isPermissionIssue(WhatsAppNavigationOutcome.FailureCode.POSTING_RESTRICTED))
        assertTrue(WhatsAppNavigationOutcome.isPermissionIssue(WhatsAppNavigationOutcome.FailureCode.PERMISSION_DENIED))
        assertTrue(WhatsAppNavigationOutcome.isPermissionIssue(WhatsAppNavigationOutcome.FailureCode.MULTIPLE_EXACT_CANDIDATES))
    }

    @Test
    fun `all failure codes are distinct`() {
        val codes = WhatsAppNavigationOutcome.FailureCode.values()
        assertEquals(codes.size, codes.toSet().size)
    }
    @org.junit.Test fun readonlyGroupSearchMountsAnExactHeaderWithoutGrantingSend() = kotlinx.coroutines.runBlocking {
        var mounted=false
        val result=WhatsAppGroupNavigation.open("stable-id","com.whatsapp","Exact group",
            exact={mounted},route={false},settle={},search={mounted=true;false})
        org.junit.Assert.assertTrue(result is WhatsAppNavigationOutcome.NavigationResult.Success)
        val readable=WhatsAppGroupNavigation.verifyReadable("Exact group",checkTitle={"Exact group"},checkComposer={false})
        org.junit.Assert.assertTrue(readable is WhatsAppNavigationOutcome.ReadVerification.ReadOnly)
        val send=WhatsAppGroupNavigation.authorizeSend("com.whatsapp","Exact group",checkDirectory={true},
            checkOwnerPermission={false},checkExactTarget={mounted})
        org.junit.Assert.assertTrue(send is WhatsAppNavigationOutcome.SendAuthorization.Denied)
    }

}
