package co.sanaa.agent.core.shorts

import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import co.sanaa.agent.core.SideEffectOutcome
import java.time.Instant
import java.time.ZoneId

/** Rebuild publishing limits from durable effect receipts after a process restart. */
internal object ShortsCadence {
    private val consumed = setOf(
        SideEffectState.ACTING, SideEffectState.VERIFICATION_PENDING,
        SideEffectState.UNCERTAIN, SideEffectState.VERIFIED,
    )

    private fun dispatched(receipts: List<SideEffectTransaction>, channel: String) = receipts.filter {
        it.capability == CapabilityIds.POST_YOUTUBE_SHORT && it.target.equals(channel, ignoreCase = true) &&
            it.state in consumed
    }

    fun consumes(outcome: SideEffectOutcome): Boolean = when (outcome) {
        is SideEffectOutcome.Verified, is SideEffectOutcome.Uncertain -> true
        is SideEffectOutcome.DuplicateBlocked -> outcome.existingState.noAutoRetry
        is SideEffectOutcome.Failed, is SideEffectOutcome.Rejected -> false
    }

    fun nextAt(receipts: List<SideEffectTransaction>, channel: String, intervalMinutes: Int, legacyNextAt: Long): Long {
        // updatedAt is at or after the attempted external trigger; createdAt can
        // precede media preparation by minutes and would shorten the interval.
        val latest = dispatched(receipts, channel).maxByOrNull { it.updatedAt }
        val fromReceipt = latest?.let { it.updatedAt +
            (intervalMinutes.coerceIn(10, 1440) + timingVarianceMinutes(it.idempotencyKey)) * 60_000L } ?: 0L
        return maxOf(legacyNextAt, fromReceipt)
    }

    /** Stable across restarts; always adds delay, never shortens the configured interval. */
    fun timingVarianceMinutes(workKey:String):Int=5+Math.floorMod(workKey.hashCode(),31)

    /** Current ACTING receipt is already present at the last UI guard, not a prior post. */
    fun rateCapReached(receipts: List<SideEffectTransaction>,channel:String,currentKey:String,now:Long,
                       zone:ZoneId,cap:Int):Boolean = dailyDispatches(
        receipts.filterNot { it.idempotencyKey==currentKey },channel,now,zone)>=cap.coerceIn(1,2)

    fun dailyDispatches(receipts: List<SideEffectTransaction>, channel: String, now: Long,
                        zone: ZoneId = ZoneId.systemDefault()): Int {
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        // The receipt has no immutable dispatch timestamp. Preparation may precede
        // midnight and verification may follow it. Reserve every intersecting day;
        // a late reconciliation must never reopen capacity for a possible upload.
        return dispatched(receipts, channel).count {
            minOf(it.createdAt, it.updatedAt) < end && maxOf(it.createdAt, it.updatedAt) >= start
        }
    }
}
