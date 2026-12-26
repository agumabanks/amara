package co.sanaa.agent.core.shorts

import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import co.sanaa.agent.core.SideEffectOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ShortsCadenceTest {
    private fun receipt(at: Long, state: SideEffectState, target: String = "@shop") = SideEffectTransaction(
        "youtube:source:$at", CapabilityIds.POST_YOUTUBE_SHORT, target, "hash", null,
        state, at, at, "test",
    )

    @Test fun uncertainUploadConsumesIntervalAcrossRestartButPreflightFailureDoesNot() {
        val at = 1_800_000_000_000L
        val receipts = listOf(receipt(at - 60_000, SideEffectState.FAILED),
            receipt(at, SideEffectState.UNCERTAIN).copy(updatedAt = at + 120_000),
            receipt(at + 30_000, SideEffectState.VERIFIED, "@other"))
        assertEquals(at + 120_000 + (240 + ShortsCadence.timingVarianceMinutes("youtube:source:$at")) * 60_000L, ShortsCadence.nextAt(receipts, "@shop", 240, 0))
        assertEquals(at + 300 * 60_000L, ShortsCadence.nextAt(receipts, "@shop", 240, at + 300 * 60_000L))
        assertEquals(0L, ShortsCadence.nextAt(listOf(receipt(at, SideEffectState.FAILED)), "@shop", 240, 0))
    }

    @Test fun dailyCapUsesChannelAndLocalDayBoundaryIncludingDst() {
        val zone = ZoneId.of("Europe/Berlin")
        val now = Instant.parse("2026-03-29T21:30:00Z").toEpochMilli()
        val today = Instant.parse("2026-03-28T23:00:00Z").toEpochMilli()
        val tomorrow = Instant.parse("2026-03-29T22:00:00Z").toEpochMilli()
        val receipts = listOf(
            receipt(today - 1, SideEffectState.VERIFIED),
            receipt(today, SideEffectState.UNCERTAIN),
            receipt(now, SideEffectState.VERIFIED),
            receipt(now, SideEffectState.FAILED),
            receipt(now, SideEffectState.VERIFIED, "@other"),
            receipt(tomorrow, SideEffectState.VERIFIED),
        )
        assertEquals(2, ShortsCadence.dailyDispatches(receipts, "@shop", now, zone))
    }

    @Test fun onlyPossibleExternalUploadsConsumeAnOpportunity() {
        assertFalse(ShortsCadence.consumes(SideEffectOutcome.Failed("preflight")))
        assertFalse(ShortsCadence.consumes(SideEffectOutcome.Rejected("scope")))
        assertFalse(ShortsCadence.consumes(SideEffectOutcome.DuplicateBlocked(SideEffectState.FAILED)))
        assertTrue(ShortsCadence.consumes(SideEffectOutcome.Uncertain("upload tap accepted")))
        assertTrue(ShortsCadence.consumes(SideEffectOutcome.DuplicateBlocked(SideEffectState.ACTING)))
    }
    @Test fun finalRateGuardExcludesItsOwnActingReceiptButCountsOtherPossibleUploads() {
        val now=1_800_000_000_000L;val zone=ZoneId.of("UTC")
        val current=receipt(now,SideEffectState.ACTING)
        val prior=receipt(now-60_000,SideEffectState.UNCERTAIN)
        assertFalse(ShortsCadence.rateCapReached(listOf(prior,current),"@shop",current.idempotencyKey,now,zone,2))
        val second=receipt(now-120_000,SideEffectState.VERIFIED)
        assertTrue(ShortsCadence.rateCapReached(listOf(prior,second,current),"@shop",current.idempotencyKey,now,zone,2))
        assertTrue(ShortsCadence.rateCapReached(listOf(prior,current),"@shop",current.idempotencyKey,now,zone,1))
        assertFalse(ShortsCadence.rateCapReached(listOf(prior,second),"@different","fresh",now,zone,2))
    }

    @Test fun youtubeDailyPlanStartsConservativelyWithoutChangingOtherPlatforms() {
        val youtube=co.sanaa.agent.core.work.DailyPostingConfig.defaults("youtube")
        assertEquals(1,youtube.dailyMin);assertEquals(2,youtube.dailyMax);assertEquals(2,youtube.dailyCeiling)
        assertEquals(co.sanaa.agent.core.work.DailyPostingConfig(),co.sanaa.agent.core.work.DailyPostingConfig.defaults("tiktok"))
    }

    @Test fun intervalVarianceIsBoundedVariedAndStableAcrossReevaluation() {
        val values=(0..100).map { ShortsCadence.timingVarianceMinutes("source-$it") }
        assertTrue(values.all { it in 5..35 });assertTrue(values.distinct().size>10)
        assertEquals(values,(0..100).map { ShortsCadence.timingVarianceMinutes("source-$it") })
    }

    @Test fun preparationBeforeMidnightCannotEscapeTheDispatchDayCap() {
        val zone=ZoneId.of("UTC")
        val midnight=Instant.parse("2026-10-28T00:00:00Z").toEpochMilli()
        val crossing=receipt(midnight-60_000,SideEffectState.UNCERTAIN).copy(updatedAt=midnight+60_000)
        assertEquals(1,ShortsCadence.dailyDispatches(listOf(crossing),"@shop",midnight-1,zone))
        assertEquals(1,ShortsCadence.dailyDispatches(listOf(crossing),"@shop",midnight+120_000,zone))
        assertTrue(ShortsCadence.rateCapReached(listOf(crossing),"@shop","new-work",midnight+120_000,zone,1))
        assertFalse(ShortsCadence.rateCapReached(listOf(crossing),"@shop",crossing.idempotencyKey,midnight+120_000,zone,1))
    }

    @Test fun lateReconciliationReservesTheUncertainSpanAndPreservesHalfOpenDayBounds() {
        val zone=ZoneId.of("UTC")
        val midnight=Instant.parse("2026-10-28T00:00:00Z").toEpochMilli()
        val day=86_400_000L
        val late=receipt(midnight-day,SideEffectState.VERIFIED).copy(updatedAt=midnight+day)
        assertEquals(1,ShortsCadence.dailyDispatches(listOf(late),"@shop",midnight+1,zone))
        assertEquals(1,ShortsCadence.dailyDispatches(listOf(late),"@shop",midnight+day,zone))
        assertEquals(0,ShortsCadence.dailyDispatches(listOf(late),"@shop",midnight+2*day,zone))
        assertEquals(0,ShortsCadence.dailyDispatches(listOf(receipt(midnight+day,SideEffectState.ACTING)),"@shop",midnight,zone))
        assertEquals(0,ShortsCadence.dailyDispatches(listOf(late),"@other",midnight,zone))
    }

}
