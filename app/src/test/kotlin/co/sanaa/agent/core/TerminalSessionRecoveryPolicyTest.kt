package co.sanaa.agent.core
import org.junit.Assert.*
import org.junit.Test
class TerminalSessionRecoveryPolicyTest {
    @Test fun updatedNavigationCanRecoverFromSignedShopEvidence() {
        assertTrue(TerminalSessionRecoveryPolicy.ready(false,false,true))
    }
    @Test fun missingOrExpiredProofCannotReplaceMissingHome() {
        assertFalse(TerminalSessionRecoveryPolicy.ready(false,false,false))
    }
    @Test fun staffLoginCannotUseAnEarlierSignedProofToBypassItsLock() {
        assertFalse(TerminalSessionRecoveryPolicy.ready(false,true,true))
        assertFalse(TerminalSessionRecoveryPolicy.ready(false,true,false))
    }
    @Test fun existingSuccessfulHomeAndStaffUnlockPathsRemainValid() {
        assertTrue(TerminalSessionRecoveryPolicy.ready(true,false,false))
        assertTrue(TerminalSessionRecoveryPolicy.ready(true,true,false))
    }
}
