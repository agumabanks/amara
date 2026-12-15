package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class TikTokCommunityBudgetTest {
    @org.junit.Test fun slowProfileLeavesReconciliationUnclaimed() {
        val budget=TikTokCommunityBudget(1000)
        org.junit.Assert.assertTrue(budget.canReconcile(21000))
        assertEquals(45000L,budget.discoveryAllowance(21000+45000L,true))
        org.junit.Assert.assertFalse(budget.canReconcile(21001))
        assertEquals(55000L,budget.discoveryAllowance(56000,true))
    }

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
