package co.sanaa.agent.core.work

import java.time.Instant
import java.time.ZoneId

/** Rebuild only unclaimed opportunities inside the remaining owner-approved day. */
internal object RecoveryPostingPlanner {
    data class Plan(val times:List<Long>,val shortfall:Int)
    fun plan(now:Long,count:Int,config:DailyPostingConfig, occupied:List<Long> = emptyList()):Plan {
        require(count>=0)
        val zone=ZoneId.of(config.timezone)
        val local=Instant.ofEpochMilli(now).atZone(zone)
        val end=local.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val gap=config.effectiveMinGapMinutes*60_000L
        var at=now+gap
        val times=mutableListOf<Long>()
        val hours=mutableMapOf<Int,Int>()
        occupied.forEach { stamp ->
            val t=Instant.ofEpochMilli(stamp).atZone(zone)
            if(t.toLocalDate()==local.toLocalDate()) hours[t.hour]=(hours[t.hour] ?: 0)+1
        }
        while(at<end && times.size<count) {
            val t=Instant.ofEpochMilli(at).atZone(zone)
            if(occupied.none { kotlin.math.abs(it-at)<gap } && !config.quiet(t.toLocalTime()) && config.hourWeights[t.hour]>0 && (hours[t.hour] ?: 0)<config.hourlyCap) {
                times.add(at);hours[t.hour]=(hours[t.hour] ?: 0)+1;at+=gap
            } else at+=60_000L
        }
        return Plan(times,count-times.size)
    }
}
