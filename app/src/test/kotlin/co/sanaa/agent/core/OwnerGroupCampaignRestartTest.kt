package co.sanaa.agent.core

import org.junit.Assert.*
import org.junit.Test

class OwnerGroupCampaignRestartTest {
    @Test fun oldArchiveCannotReleaseNewUncertaintyOrAnUnknownHoldKey() {
        val newer = old.copy(idempotencyKey="new-send", createdAt=201, updatedAt=220)
        val archived: (SideEffectTransaction) -> Boolean = { it.idempotencyKey == old.idempotencyKey }
        assertTrue(OwnerGroupCampaignRestart.canResumeArchivedHold(old.idempotencyKey, listOf(old), archived))
        assertFalse(OwnerGroupCampaignRestart.canResumeArchivedHold(newer.idempotencyKey, listOf(old,newer), archived))
        assertFalse(OwnerGroupCampaignRestart.canResumeArchivedHold(old.idempotencyKey, listOf(old,newer), archived))
        assertFalse(OwnerGroupCampaignRestart.canResumeArchivedHold("", listOf(old), archived))
        assertFalse(OwnerGroupCampaignRestart.canResumeArchivedHold("missing", listOf(old), archived))
    }
    @Test fun archivedGroupHoldCannotResumeDuringAnActiveSend() {
        for (state in listOf(SideEffectState.CLAIMED,SideEffectState.ACTING,SideEffectState.VERIFICATION_PENDING)) {
            val active=old.copy(idempotencyKey="active", state=state)
            assertFalse(OwnerGroupCampaignRestart.canResumeArchivedHold(old.idempotencyKey,listOf(old,active)) { it==old })
        }
    }
    private val old = SideEffectTransaction("old-key", CapabilityIds.BROADCAST_GROUP_WHATSAPP,
        "Naalya E-Trade", "old-content", null, SideEffectState.UNCERTAIN, 100, 150, "Unknown")
    private val restart = OwnerGroupCampaignRestart.Restart("group-1", "708:128", 200,
        setOf(OwnerGroupCampaignRestart.fingerprint(old)), setOf("old-product"), setOf("old-caption"))
    private fun allowed(effect: SideEffectTransaction = old, group: String = "group-1", scope: String = "708:128",
        at: Long = 201) = OwnerGroupCampaignRestart.permits(restart, group, scope, at, effect)

    @Test fun ownerRetirementAllowsOnlyFreshWorkAndPreservesUnknownState() {
        assertTrue(allowed())
        assertEquals(SideEffectState.UNCERTAIN, old.state)
        assertFalse(allowed(at = 199))
    }
    @Test fun restartCannotMoveToAnotherGroupOrShop() {
        assertFalse(allowed(group = "group-2")); assertFalse(allowed(scope = "708:129"))
        assertFalse(OwnerGroupCampaignRestart.permits(null, "group-1", "708:128", 201, old))
    }
    @Test fun inFlightAndNewUnknownSendsStillHold() {
        assertFalse(allowed(old.copy(state = SideEffectState.ACTING)))
        assertFalse(allowed(old.copy(state = SideEffectState.VERIFICATION_PENDING)))
        assertFalse(allowed(old.copy(idempotencyKey = "new-key", createdAt = 201)))
    }
    @Test fun receiptIdentityCannotBeSubstituted() {
        assertFalse(allowed(old.copy(target = "Other group")))
        assertFalse(allowed(old.copy(contentHash = "different-content")))
        assertFalse(allowed(old.copy(capability = CapabilityIds.REPLY_WHATSAPP)))
    }
}
