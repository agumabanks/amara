package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class InstagramAccountBindingPolicyTest {
    @Test fun reelEditorWithoutUsernameNeedsFreshOwnProfileAndUnchangedWindow() {
        assertTrue(InstagramAccountBindingPolicy.matches("shop","shop",40_000,7,7,emptyList(),false))
        assertFalse(InstagramAccountBindingPolicy.matches("shop","",40_000,7,7,emptyList(),false))
    }
    @Test fun wrongProfileOrExplicitDifferentDestinationCannotPublish() {
        assertFalse(InstagramAccountBindingPolicy.matches("shop","other",40_000,7,7,emptyList(),false))
        assertFalse(InstagramAccountBindingPolicy.matches("shop","shop",40_000,7,7,listOf("other"),false))
        assertFalse(InstagramAccountBindingPolicy.matches("shop","shop",40_000,7,7,listOf("shop","other"),false))
    }
    @Test fun staleProofChangedWindowAndSwitcherAreRejected() {
        assertFalse(InstagramAccountBindingPolicy.matches("shop","shop",120_001,7,7,emptyList(),false))
        assertFalse(InstagramAccountBindingPolicy.matches("shop","shop",40_000,7,8,emptyList(),false))
        assertFalse(InstagramAccountBindingPolicy.matches("shop","shop",40_000,7,7,emptyList(),true))
    }
    @Test fun missingWindowsAndInvalidClockDoNotReuseProfileProof() {
        assertFalse(InstagramAccountBindingPolicy.matches("shop","shop",-1,7,7,emptyList(),false))
        assertFalse(InstagramAccountBindingPolicy.matches("shop","shop",40_000,-1,-1,emptyList(),false))
        assertTrue(InstagramAccountBindingPolicy.matches("SHOP","shop",40_000,7,7,listOf("shop"),false))
    }
}
