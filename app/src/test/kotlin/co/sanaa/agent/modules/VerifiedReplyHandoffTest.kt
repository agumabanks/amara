package co.sanaa.agent.modules

import co.sanaa.agent.core.SideEffectOutcome
import co.sanaa.agent.core.VerificationEvidence
import co.sanaa.agent.core.work.WorkExecutor
import org.junit.Assert.*
import org.junit.Test

class VerifiedReplyHandoffTest {
    @Test fun failedManagerHandoffDoesNotEraseVerifiedOutgoingAcknowledgement() {
        val proof = SideEffectOutcome.Verified(VerificationEvidence(true, 1.0, "com.whatsapp", "synthetic outgoing row", 1000))
        val result = ReplyResult.verifiedOwnerHandoff(proof, "Synthetic acknowledgement", "Manager handoff unavailable", false)
        assertEquals(listOf("Synthetic acknowledgement"), result.messages)
        assertTrue(result.ownerResponsePending)
        assertFalse(result.managerHandoffSaved)
        assertFalse(WorkExecutor.settlesCustomerRecovery(result))
    }
    @Test fun savedManagerReportStillDoesNotProveTheOwnerAnsweredCustomer() {
        val proof = SideEffectOutcome.Verified(VerificationEvidence(true, 1.0, "com.whatsapp", "synthetic outgoing row", 1000))
        val result = ReplyResult.verifiedOwnerHandoff(proof, "Synthetic acknowledgement", "Owner detail required", true)
        assertTrue(result.managerHandoffSaved)
        assertTrue(result.ownerResponsePending)
        assertFalse(WorkExecutor.settlesCustomerRecovery(result))
    }
    @Test fun unverifiedEvidenceCannotBeClassifiedAsVerifiedAcknowledgement() {
        try {
            ReplyResult.verifiedOwnerHandoff(SideEffectOutcome.Verified(VerificationEvidence.impossible("Synthetic missing row")),
                "Synthetic acknowledgement", "Unproven", false)
            fail("Unverified proof must not authorize delivered state")
        } catch (expected: IllegalArgumentException) { }
    }
}
