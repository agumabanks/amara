package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class GroupRecoveryPolicyTest {
    @Test fun typedAdmissionRequiresDurableDispatchEvidence() {
        assertTrue(GroupRecoveryPolicy.canRetryTyped("work", GroupRecoveryPolicy.DispatchEvidence.NOT_STARTED, false))
        assertFalse(GroupRecoveryPolicy.canRetryTyped("work", GroupRecoveryPolicy.DispatchEvidence.NOT_STARTED, true))
        assertFalse(GroupRecoveryPolicy.canRetryTyped("work", GroupRecoveryPolicy.DispatchEvidence.UNCERTAIN, false))
        assertFalse(GroupRecoveryPolicy.canRetry("work", "DEVICE_NOT_READY", false))
    }

    @Test fun onlyDurableNoEffectReceiptsAllowRecovery() {
        for(state in listOf("NOT_STARTED","CANCELLED","EXPIRED","FAILED")) {
            assertTrue(GroupRecoveryPolicy.canRetry("attempt-1",state,false))
            assertFalse(GroupRecoveryPolicy.canRetry("attempt-1",state,true))
            assertFalse(GroupRecoveryPolicy.canRetry("",state,false))
        }
        for(state in listOf("UNKNOWN","CLAIMED","ACTING","VERIFICATION_PENDING","UNCERTAIN","VERIFIED"))
            assertFalse(GroupRecoveryPolicy.canRetry("attempt-1",state,false))
    }
    @Test fun verifiedDeliveryAllowsFutureCadenceButNeverOriginalRetry() {
        assertFalse(GroupRecoveryPolicy.canRetry("delivered", "VERIFIED", false))
        assertTrue(GroupRecoveryPolicy.canResumeFuture("delivered", "VERIFIED", false, true))
        assertFalse(GroupRecoveryPolicy.canResumeFuture("delivered", "VERIFIED", false, false))
        assertFalse(GroupRecoveryPolicy.canResumeFuture("", "VERIFIED", false, true))
    }

    @Test fun futureCadenceNeverBypassesUnresolvedOrActiveDelivery() {
        assertFalse(GroupRecoveryPolicy.canResumeFuture("delivered", "VERIFIED", true, true))
        for (state in listOf("UNCERTAIN", "ACTING", "VERIFICATION_PENDING", "UNKNOWN"))
            assertFalse(GroupRecoveryPolicy.canResumeFuture("work", state, false, true))
    }
}
