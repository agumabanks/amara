package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class TikTokCommunityBudgetTest {
    @Test fun slowPreparationStillLeavesTimeForAModelDecision() {
        val b=TikTokCommunityBudget(1000)
        b.discoveryReady(91000)
        assertFalse(b.exhausted(91000))
        assertEquals(20000L,b.modelAllowance(91000))
        assertEquals(10000L,b.modelAllowance(131000))
        assertTrue(b.exhausted(141000))
    }
    @Test fun explorationIsBoundedSeparatelyAndRepeatedReadyDoesNotResetBudget() {
        val b=TikTokCommunityBudget(0)
        b.discoveryReady(20000)
        b.discoveryReady(75000)
        assertEquals(5000L,b.remaining(75000))
        assertTrue(b.exhausted(80000))
    }
    @Test fun noUnlimitedExtensionForVerySlowPreparationOrReversedClock() {
        val b=TikTokCommunityBudget(1000)
        b.discoveryReady(142000)
        assertTrue(b.exhausted(142000))
        assertEquals(0L,b.modelAllowance(142000))
        assertEquals(20000L,TikTokCommunityBudget(1000).modelAllowance(500))
    }
}
