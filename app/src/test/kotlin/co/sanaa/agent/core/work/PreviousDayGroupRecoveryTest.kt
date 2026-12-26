package co.sanaa.agent.core.work

import co.sanaa.agent.core.*
import org.junit.Assert.*
import org.junit.Test

class PreviousDayGroupRecoveryTest {
    private val binding = ContentHashing.hash("g:Group")
    private val old = SideEffectTransaction("legacy", CapabilityIds.BROADCAST_GROUP_WHATSAPP,
        "Group", "old-content", null, SideEffectState.UNCERTAIN, 10, 20, "")
    private val verified = old.copy(idempotencyKey = "wa-group-period:30:$binding",
        createdAt = 30, updatedAt = 40, state = SideEffectState.VERIFIED)
    private val key = "wa-group-period:50:$binding"
    private fun proves(last: String = key, state: String = "NOT_STARTED",
        history: List<SideEffectTransaction> = listOf(old), ledger: List<SideEffectTransaction> = listOf(old, verified)) =
        laterDeliveryProven("g", "Group", last, state, 55, history, ledger)

    @Test fun laterExactDeliveryStillCountsAfterAProvenPreSendFailure() {
        assertTrue(proves())
        assertTrue(proves(verified.idempotencyKey, "VERIFIED"))
        assertEquals(SideEffectState.UNCERTAIN, old.state)
    }

    @Test fun activeNewerAmbiguousAndForeignEvidenceCannotReleaseHistory() {
        assertFalse(proves(state = "VERIFIED"))
        assertFalse(proves(state = "UNKNOWN"))
        assertFalse(proves(last = "wa-group-period:50:other"))
        assertFalse(proves(history = listOf(old, old.copy(updatedAt = 31))))
        assertFalse(proves(history = listOf(old.copy(state = SideEffectState.ACTING))))
        assertFalse(proves(history = listOf(old.copy(target = "Other"))))
        assertFalse(proves(ledger = listOf(verified, old.copy(idempotencyKey = key))))
        for (invalid in listOf(verified.copy(capability = "other"), verified.copy(target = "Other"),
            verified.copy(updatedAt = 56), verified.copy(state = SideEffectState.UNCERTAIN),
            verified.copy(idempotencyKey = "wa-group-period:30:other"))) {
            assertFalse(proves(ledger = listOf(invalid)))
        }
    }
}
