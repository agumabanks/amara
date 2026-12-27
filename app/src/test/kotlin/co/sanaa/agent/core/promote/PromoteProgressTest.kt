package co.sanaa.agent.core.promote

import org.junit.Assert.*
import org.junit.Test

class PromoteProgressTest {
    private val start = 2_000_000_000_000L
    private val campaign = PromoteCampaign("boost", "Fixture boost", "cards", startsAtMillis = start,
        durationMillis = 3 * 3_600_000L, targetAdCount = 6,
        targets = listOf(PromoteTarget(PromoteDestination.TIKTOK, "@fixture_shop", "device", 30 * 60_000L)),
        status = PromoteStatus.ACTIVE)

    @Test fun expiredUnclaimedWindowIsMissedAtItsExactBoundary() {
        val before = PromoteProgress.from(campaign, emptyList(), start + 15 * 60_000L - 1)
        assertEquals(6, before.pending)
        val after = PromoteProgress.from(campaign, emptyList(), start + 15 * 60_000L)
        assertEquals(1, after.missed)
        assertEquals(5, after.pending)
    }

    @Test fun claimedWorkStaysPendingAndEverySlotIsAccountedFor() {
        val states = listOf(SlotOutcome.VERIFIED, SlotOutcome.UNCERTAIN, SlotOutcome.FAILED, SlotOutcome.HELD, SlotOutcome.CLAIMED)
        val receipts = states.mapIndexed { index, state -> PromoteSlotReceipt(index, "target", start, state, "") }
        val p = PromoteProgress.from(campaign, receipts, campaign.endsAtMillis)
        assertEquals(6, p.planned)
        assertEquals(1, p.verified)
        assertEquals(1, p.uncertain)
        assertEquals(1, p.failed)
        assertEquals(1, p.held)
        assertEquals(1, p.missed)
        assertEquals(1, p.pending)
    }

    @Test fun completedCampaignReportsUnresolvedClaimsForReviewAndAcceptsLateProof() {
        val ended = campaign.copy(status = PromoteStatus.COMPLETED)
        val claims = listOf(SlotOutcome.CLAIMED, SlotOutcome.QUEUED).mapIndexed { index, state ->
            PromoteSlotReceipt(index, "target", start, state, "")
        }
        val progress = PromoteProgress.from(ended, claims, ended.endsAtMillis)
        assertEquals(2, progress.uncertain)
        assertEquals(4, progress.missed)
        assertEquals(0, progress.pending)
        assertEquals(SlotOutcome.CLAIMED, claims.first().outcome)
        val verified = claims.first().copy(outcome = SlotOutcome.VERIFIED)
        val corrected = PromoteProgress.from(ended, listOf(verified, claims.last()), ended.endsAtMillis + 1)
        assertEquals(1, corrected.verified)
        assertEquals(1, corrected.uncertain)
    }

    @Test fun stoppedBoostNeedsReviewUntilTheOriginalClaimsHaveProof() {
        val stopped = campaign.copy(status = PromoteStatus.CANCELLED)
        val claims = listOf(SlotOutcome.CLAIMED, SlotOutcome.QUEUED).mapIndexed { index, state ->
            PromoteSlotReceipt(index, "target", start, state, "")
        }
        val progress = PromoteProgress.from(stopped, claims, start + 1)
        assertEquals(2, progress.uncertain)
        assertEquals(4, progress.held)
        assertEquals(0, progress.pending)
        val corrected = PromoteProgress.from(stopped, listOf(claims.first().copy(outcome = SlotOutcome.VERIFIED),
            claims.last()), stopped.endsAtMillis + 1)
        assertEquals(1, corrected.verified)
        assertEquals(1, corrected.uncertain)
        assertEquals(SlotOutcome.CLAIMED, claims.first().outcome)
        assertTrue(PromoteSchedule.dueSlots(stopped, start).isEmpty())
    }

    @Test fun timelyClaimCanFinishVerificationAfterItsPostingWindow() {
        val late = start + 20 * 60_000L
        val receipt = PromoteSlotReceipt(0, "target", start + 1, SlotOutcome.VERIFIED, "Exact original transaction verified")
        val progress = PromoteProgress.from(campaign, listOf(receipt), late)
        assertEquals(1, progress.verified)
        assertEquals(0, progress.missed)
        assertEquals(5, progress.pending)
    }

    @Test fun draftHasNoMissedDeliveriesBeforeActivation() {
        val p = PromoteProgress.from(campaign.copy(status = PromoteStatus.DRAFT), emptyList(), campaign.endsAtMillis + 1)
        assertEquals(0, p.missed)
        assertEquals(6, p.pending)
    }
}
