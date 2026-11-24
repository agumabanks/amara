package co.sanaa.agent.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupPromotionHealthTest {
    @Test fun overdueAlertFollowsSavedCadenceAndWaitsForTheGraceWindow() {
        val due = 10_000L
        assertFalse(GroupPromotionHealth.isOverdue(0, 10, due + 60 * 60_000))
        assertFalse(GroupPromotionHealth.isOverdue(due, 10, due + 5 * 60_000 - 1))
        assertTrue(GroupPromotionHealth.isOverdue(due, 10, due + 5 * 60_000))
        assertFalse(GroupPromotionHealth.isOverdue(due, 1440, due + 15 * 60_000 - 1))
        assertTrue(GroupPromotionHealth.isOverdue(due, 1440, due + 15 * 60_000))
    }
}
