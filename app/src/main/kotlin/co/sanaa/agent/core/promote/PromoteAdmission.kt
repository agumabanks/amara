package co.sanaa.agent.core.promote

import java.time.Instant
import java.time.ZoneId

/** A forecast uses the same cadence receipts as dispatch. It never grants permission to publish. */
object PromoteAdmission {
    data class Plan(val startsAt: Long, val endsAt: Long, val blocker: String?, val remainingToday: Int?)
    private fun preparation(target: PromoteTarget)=if(target.destination==PromoteDestination.TIKTOK) 480_000L else 240_000L
    fun key(target: PromoteTarget) = "${target.destination}:${target.deviceId}:${target.targetId.lowercase()}"
    fun plan(campaign: PromoteCampaign, now: Long, eligibleAt: Map<String,Long>,
        reserved: List<PromoteSlot> = emptyList(), claimed: Set<Int> = emptySet(),
        dispatchTimes: List<Long> = emptyList(), dailyCap: Int? = null, timezone: String = "Africa/Kampala",
        quietStart: String? = null, quietEnd: String? = null, quietTimezone: String = timezone,
        batteryPercent: Int? = null, batteryHeld: Boolean = false,
    ): Plan {
        fun result(start: Long, blocker: String?, remaining: Int? = null) = Plan(start,start+campaign.durationMillis,blocker,remaining)
        if (batteryPercent != null && batteryPercent in 0..15 || batteryHeld && (batteryPercent == null || batteryPercent < 16))
            return result(campaign.startsAtMillis,"Charge this phone to at least 16% before starting or resuming a boost.")
        campaign.validationError()?.let { return result(campaign.startsAtMillis,it) }
        val quick=campaign.status==PromoteStatus.DRAFT && campaign.startOnActivation
        val interval=campaign.durationMillis/campaign.targetAdCount
        var start=if(quick) now else campaign.startsAtMillis
        if(quick) campaign.targets.forEachIndexed { index,target ->
            val after=reserved.filter { key(it.target)==key(target) }.maxOfOrNull { it.scheduledAtMillis+preparation(it.target)+target.minIntervalMillis } ?: now
            start=maxOf(start,maxOf(eligibleAt[key(target)] ?: now,after)-index*interval)
        }
        val quietZone=ZoneId.of(quietTimezone)
        val from=quietStart?.let { runCatching { java.time.LocalTime.parse(it) }.getOrDefault(java.time.LocalTime.of(22,0)) }
        val until=quietEnd?.let { runCatching { java.time.LocalTime.parse(it) }.getOrDefault(java.time.LocalTime.of(6,0)) }
        fun quiet(at: Long): Boolean {
            if(from==null || until==null || from==until) return false
            val time=Instant.ofEpochMilli(at).atZone(quietZone).toLocalTime()
            return if(from<until) time>=from && time<until else time>=from || time<until
        }
        if(quick && quiet(start)) {
            val local=Instant.ofEpochMilli(start).atZone(quietZone)
            var open=local.toLocalDate().atTime(until!!).atZone(quietZone)
            if(open.toInstant().toEpochMilli()<=start) open=open.plusDays(1)
            start=open.toInstant().toEpochMilli()
        }
        if(start>Long.MAX_VALUE-campaign.durationMillis) return result(campaign.startsAtMillis,"Choose an earlier start time.")
        val planned=campaign.copy(startsAtMillis=start)
        if(planned.endsAtMillis<=now) return result(start,"This boost has ended. Create a new one.")
        val late = PromoteSchedule.claimWindowMillis(planned)
        val unclaimed = PromoteSchedule.slots(planned).filter { it.index !in claimed }
        val future = unclaimed.filter { now - it.scheduledAtMillis < late }
        if (future.isEmpty() && unclaimed.isNotEmpty())
            return result(start, "All remaining posting windows have passed. Create a new boost.")
        var phoneFree=now
        val lastFinished=mutableMapOf<String,Long>()
        val forecasts = mutableListOf<PromoteSlot>()
        for(slot in future) {
            val target=key(slot.target)
            val prior=lastFinished[target]
            val claimAt=maxOf(slot.scheduledAtMillis,phoneFree,eligibleAt[target] ?: now,
                if(prior==null) now else prior+slot.target.minIntervalMillis)
            if(claimAt>=slot.scheduledAtMillis+late)
                return result(start,"Allow more time to prepare and verify each ad. Extend the boost or choose fewer ads.")
            forecasts.add(slot.copy(scheduledAtMillis = claimAt))
            phoneFree=claimAt+preparation(slot.target)
            lastFinished[target]=phoneFree
        }
        if((future + forecasts).any { slot -> reserved.any { key(it.target)==key(slot.target) &&
            kotlin.math.abs(it.scheduledAtMillis-slot.scheduledAtMillis)<maxOf(it.target.minIntervalMillis,slot.target.minIntervalMillis) } })
            return result(start,"Another boost uses this account at that time. Choose a later start.")
        val zone=ZoneId.of(timezone)
        fun day(at: Long)=Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        val accounts=campaign.targets.filter { it.destination==PromoteDestination.TIKTOK }.map { it.targetId.lowercase() }.toSet()
        val reservations=reserved.filter { it.target.destination==PromoteDestination.TIKTOK && it.target.targetId.lowercase() in accounts }
        val usedToday=dispatchTimes.count { day(it)==day(now) }
        val remaining=dailyCap?.let { (it-usedToday-reservations.count { slot -> day(slot.scheduledAtMillis)==day(now) }).coerceAtLeast(0) }
        if(dailyCap!=null) {
            val plannedTimes=(forecasts+reservations).filter { it.target.destination==PromoteDestination.TIKTOK }.map { it.scheduledAtMillis }
            val totals=(dispatchTimes+plannedTimes).groupingBy(::day).eachCount()
            if(plannedTimes.any { (totals[day(it)] ?: 0)>dailyCap })
                return result(start,"The TikTok daily limit cannot fit this boost. Lower the ad count or choose another day.",remaining)
        }
        if((future + forecasts).any { quiet(it.scheduledAtMillis) })
            return result(start,"This boost overlaps quiet hours. Shorten it or change posting hours in Settings.",remaining)
        return result(start,null,remaining)
    }
}
