package co.sanaa.agent.core.growth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GuardedGrowthReviewTest {
    @Test fun verifiedReviewReturnsItsActualReport() = runBlocking {
        val report = JSONObject().put("shop_scope", "708:128")
        val result = GuardedGrowthReview.run { report }
        assertSame(report, (result as GuardedGrowthReview.Outcome.Complete).report)
    }
    @Test fun sessionFailureHoldsBeforeReviewAndKeepsCallerAlive() = runBlocking {
        var reviewed = false
        fun fetch(): JSONObject = throw IllegalStateException("Shop session unavailable")
        val result = GuardedGrowthReview.run {
            val catalogue = fetch()
            reviewed = true
            catalogue
        }
        assertEquals("IllegalStateException", (result as GuardedGrowthReview.Outcome.Held).reasonCode)
        assertFalse(reviewed)
    }
    @Test fun invalidCatalogueRemainsHeldWithoutAReport() = runBlocking {
        val result = GuardedGrowthReview.run {
            MarketGrowthReview.catalogueScope(emptyList())
            JSONObject()
        }
        assertTrue(result is GuardedGrowthReview.Outcome.Held)
    }
    @Test fun cancellationIsNeverReportedAsACompletedOrBlockedReview() = runBlocking {
        val cancelled = CancellationException("Owner interrupted diagnostic")
        try {
            GuardedGrowthReview.run { throw cancelled }
            fail("Cancellation must propagate")
        } catch (actual: CancellationException) {
            assertSame(cancelled, actual)
        }
    }
}
