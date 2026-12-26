package co.sanaa.agent.modules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WG-02: Tests for typed group recovery states.
 */
class GroupRecoveryStateTest {

    @Test fun blankReasonDoesNotInventAnUnresolvedSend() {
        val code = GroupRecoveryState.classify("  ")
        assertEquals(GroupRecoveryState.ReasonCode.NO_FAILURE, code)
        assertFalse(GroupRecoveryState.isUncertain(code))
        assertFalse(GroupRecoveryPolicy.shouldHold(code))
    }

    @Test fun negativeVerificationTextNeverBecomesSuccess() {
        for (reason in listOf("not verified", "unverified", "No verified offering", "could not be verified"))
            assertFalse(GroupRecoveryState.classify(reason) == GroupRecoveryState.ReasonCode.VERIFIED)
    }

    @Test
    fun `classify maps pre-send transient reasons`() {
        val code = GroupRecoveryState.classify("Pre-send catalogue network failure; no send attempted")
        assertEquals(GroupRecoveryState.ReasonCode.PRE_SEND_TRANSIENT, code)
    }

    @Test
    fun `classify maps recipient unavailable reasons`() {
        val code = GroupRecoveryState.classify("Group publication: recipient_unavailable")
        assertEquals(GroupRecoveryState.ReasonCode.DESTINATION_NOT_FOUND, code)
    }

    @Test
    fun `classify maps recipient not unique reasons`() {
        val code = GroupRecoveryState.classify("Group publication: recipient_not_unique")
        assertEquals(GroupRecoveryState.ReasonCode.DESTINATION_AMBIGUOUS, code)
    }

    @Test
    fun `classify maps uncertain dispatch reasons`() {
        val code = GroupRecoveryState.classify("Prior group effect may have been dispatched; review or reconcile its receipt before retry")
        assertEquals(GroupRecoveryState.ReasonCode.DISPATCH_UNCERTAIN, code)
    }

    @Test
    fun `classify maps terminal unavailable reasons`() {
        val code = GroupRecoveryState.classify("Terminal shop verification unavailable after bounded recovery")
        assertEquals(GroupRecoveryState.ReasonCode.DEVICE_NOT_READY, code)
    }

    @Test fun `known pre-send search and terminal refresh failures are recoverable device blockers`() {
        val reasons = listOf(
            "Exact group conversation unavailable before send: search_surface: search control unavailable after bounded recovery; no send attempted",
            "Fresh group campaign could not start: Terminal shop verification could not refresh; open Terminal to restore its session.; no send attempted",
        )
        reasons.forEach { reason ->
            val code = GroupRecoveryState.classify(reason)
            assertEquals(GroupRecoveryState.ReasonCode.DEVICE_NOT_READY, code)
            assertFalse("A known pre-send failure must not be treated as an uncertain delivery", GroupRecoveryState.isUncertain(code))
            assertTrue("The existing recovery check must wait for device/session readiness", GroupRecoveryPolicy.shouldHold(code))
        }
    }

    @Test
    fun `classify maps permission unavailable reasons`() {
        val code = GroupRecoveryState.classify("Group send permission is unavailable")
        assertEquals(GroupRecoveryState.ReasonCode.PERMISSION_OFF, code)
    }

    @Test
    fun `classify maps unknown reasons to reconciliation unresolved`() {
        val code = GroupRecoveryState.classify("Some completely unknown error")
        assertEquals(GroupRecoveryState.ReasonCode.RECONCILIATION_UNRESOLVED, code)
    }

    @Test
    fun `proven pre-send group failure keeps future cadence while uncertain delivery holds`() {
        assertEquals(GroupRecoveryState.ReasonCode.PRE_SEND_TRANSIENT,
            GroupRecoveryState.classify("Group publication: Failed(reason=external trigger was never dispatched.)"))
        assertEquals(GroupRecoveryState.ReasonCode.PRE_SEND_TRANSIENT,
            GroupRecoveryState.classify("Group publication: recipient_composer_unverified"))
        assertTrue(GroupRecoveryState.isUncertain(GroupRecoveryState.classify(
            "Group publication: Uncertain(reason=Could not prove whether the action took effect.)")))
    }

    @Test
    fun `uncertain codes include dispatch uncertain and verify pending`() {
        assertTrue(GroupRecoveryState.isUncertain(GroupRecoveryState.ReasonCode.DISPATCH_UNCERTAIN))
        assertTrue(GroupRecoveryState.isUncertain(GroupRecoveryState.ReasonCode.VERIFY_PENDING))
        assertTrue(GroupRecoveryState.isUncertain(GroupRecoveryState.ReasonCode.RECONCILIATION_UNRESOLVED))
    }

    @Test
    fun `permission blocks include posting restricted and permission off`() {
        assertTrue(GroupRecoveryState.isPermissionBlock(GroupRecoveryState.ReasonCode.POSTING_RESTRICTED))
        assertTrue(GroupRecoveryState.isPermissionBlock(GroupRecoveryState.ReasonCode.PERMISSION_OFF))
    }

    @Test
    fun `verified and pre-send transient do not hold`() {
        assertFalse(GroupRecoveryPolicy.shouldHold(GroupRecoveryState.ReasonCode.VERIFIED))
        assertFalse(GroupRecoveryPolicy.shouldHold(GroupRecoveryState.ReasonCode.PRE_SEND_TRANSIENT))
    }

    @Test
    fun `uncertain and permission codes hold`() {
        assertTrue(GroupRecoveryPolicy.shouldHold(GroupRecoveryState.ReasonCode.DISPATCH_UNCERTAIN))
        assertTrue(GroupRecoveryPolicy.shouldHold(GroupRecoveryState.ReasonCode.PERMISSION_OFF))
        assertTrue(GroupRecoveryPolicy.shouldHold(GroupRecoveryState.ReasonCode.DESTINATION_NOT_FOUND))
    }
}
