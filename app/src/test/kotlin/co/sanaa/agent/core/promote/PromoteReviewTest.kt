package co.sanaa.agent.core.promote

import org.junit.Assert.*
import org.junit.Test

class PromoteReviewTest {
    private val groups = (1..6).map { PromoteTarget(PromoteDestination.WHATSAPP_GROUPS, "group-$it", "phone") }
    private val tikTok = PromoteTarget(PromoteDestination.TIKTOK, "@example", "phone")
    private val draft = PromoteCampaign("fixture", "Shoe shop", "shoes", listOf("hat", "belt"),
        2_000_000_000_000L, 24 * 3_600_000L, 6, groups + tikTok, shopScope = "12:34")
    private fun review(plan: PromoteCampaign) = PromoteReview.from(plan) { it.targetId }

    @Test fun zeroAllocationsAndRepeatedVisitsMatchDispatch() {
        val rows = review(draft).rows
        assertEquals(mapOf("label" to "@example", "count" to 0), rows[6])
        assertEquals(mapOf("supportId" to "hat", "count" to 1), rows[7])
        assertEquals(mapOf("supportId" to "belt", "count" to 0), rows[8])
        for (n in 1..36) {
            val plan = draft.copy(targetAdCount = n)
            val actual = PromoteSchedule.slots(plan)
            val counts = plan.targets.map { t -> actual.count { it.target == t } } +
                plan.supportingListingIds.map { id -> actual.count { it.supportingListingId == id } }
            assertEquals(counts, review(plan).rows.map { it["count"] })
        }
    }

    @Test fun reviewStillWorksForAnUnusableDraft() {
        val noTargets = draft.copy(targets = emptyList())
        assertTrue(review(noTargets).rows.all { it["count"] == 0 })
        val tooFast = draft.copy(targets = groups.take(1), durationMillis = 3_600_000L)
        assertNotNull(tooFast.validationError())
        assertEquals(6, review(tooFast).rows.first()["count"])
        assertThrows(IllegalArgumentException::class.java) { PromoteSchedule.slots(tooFast) }
    }

    @Test fun missingOrChangedReviewRequiresFreshConfirmation() {
        val original = review(draft)
        review(draft.copy()).requireCurrent(original.key)
        assertThrows(IllegalStateException::class.java) { original.requireCurrent(null) }
        val changes = listOf(draft.copy(shopScope = "12:35"), draft.copy(targetAdCount = 8),
            draft.copy(targets = groups), draft.copy(targets = draft.targets.reversed()),
            draft.copy(targets = groups + tikTok.copy(deviceId = "other")),
            draft.copy(targets = groups + tikTok.copy(targetId = "@Example")),
            draft.copy(targets = groups + tikTok.copy(minIntervalMillis = 600_000)),
            draft.copy(supportingListingIds = listOf("belt", "hat")))
        for (changed in changes) {
            assertThrows(IllegalStateException::class.java) { review(changed).requireCurrent(original.key) }
        }
        assertThrows(IllegalStateException::class.java) {
            PromoteReview.from(draft) { "Renamed" }.requireCurrent(original.key)
        }
    }
}
