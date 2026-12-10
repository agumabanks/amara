package co.sanaa.agent.core.work

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

/** Timing only. Catalogue/creative selection remains in the existing executors. */
data class DailyPostingConfig(
    val dailyMin: Int = 40,
    val dailyMax: Int = 50,
    val dailyCeiling: Int = 50,
    val quietStart: String = "23:00",
    val quietEnd: String = "06:00",
    val hourWeights: List<Double> = DEFAULT_WEIGHTS,
    val minGapMinutes: Int = 10,
    val hourlyCap: Int = 5,
    val failureKeepFraction: Double = 0.5,
    val pauseAfterFailures: Int = 3,
    val timezone: String = "Africa/Kampala",
) {
    // Saved plans retain every original timestamp; admission also honors this floor.
    val effectiveMinGapMinutes: Int get() = minGapMinutes.coerceAtLeast(10)
    fun validate(): DailyPostingConfig {
        require(dailyMin >= 0 && dailyMax >= dailyMin && dailyMax <= dailyCeiling && dailyCeiling in 1..1440)
        require(minGapMinutes in 1..1440 && hourlyCap in 1..60)
        require(hourWeights.size == 24 && hourWeights.all { it.isFinite() && it >= 0 } && hourWeights.any { it > 0 })
        LocalTime.parse(quietStart); LocalTime.parse(quietEnd); ZoneId.of(timezone)
        require(failureKeepFraction in 0.0..1.0 && pauseAfterFailures in 1..10)
        return this
    }
    fun quiet(time: LocalTime): Boolean {
        val start = LocalTime.parse(quietStart); val end = LocalTime.parse(quietEnd)
        return when { start == end -> false; start < end -> time >= start && time < end; else -> time >= start || time < end }
    }
    companion object {
        val DEFAULT_WEIGHTS = listOf(0.0,0.0,0.0,0.0,0.0,0.0,1.0,3.0,4.0,3.0,1.0,2.0,4.0,4.0,2.0,1.0,2.0,3.0,4.0,5.0,5.0,3.0,1.0,0.0)
        fun defaults(platform: String) = if(platform == "youtube") DailyPostingConfig(dailyMin=1,dailyMax=2,dailyCeiling=2,minGapMinutes=240,hourlyCap=1) else DailyPostingConfig()
    }
}

data class GeneratedDailyPlan(val requested: Int, val timestamps: List<Long>, val reductionReason: String?)

object DailyPostingPlanner {
    /** Weighted sampling without replacement, followed by hard gap/hour validation.
     * Several bounded candidates avoid needlessly reducing a feasible plan. */
    fun generate(day: LocalDate, config: DailyPostingConfig, random: Random = Random.Default): GeneratedDailyPlan {
        config.validate()
        val requested = random.nextInt(config.dailyMin, config.dailyMax + 1)
        val zone = ZoneId.of(config.timezone)
        val candidates = (0 until 1440).filter {
            val time=LocalTime.of(it / 60,it % 60)
            !config.quiet(time) && config.hourWeights[it / 60] > 0
        }
        var best = emptyList<Int>()
        repeat(24) {
            val pool = candidates.toMutableList()
            val chosen = mutableListOf<Int>()
            val hours = IntArray(24)
            while(chosen.size < requested && pool.isNotEmpty()) {
                val total=pool.sumOf { config.hourWeights[it / 60] }
                var draw=random.nextDouble() * total
                val minute=pool.firstOrNull { draw -= config.hourWeights[it / 60]; draw < 0 } ?: pool.last()
                chosen.add(minute); hours[minute / 60]++
                pool.removeAll { kotlin.math.abs(it-minute) < config.effectiveMinGapMinutes || hours[it / 60] >= config.hourlyCap }
            }
            if(chosen.size > best.size) best=chosen.sorted()
        }
        return GeneratedDailyPlan(requested, best.map {
            day.atTime(it / 60,it % 60).atZone(zone).toInstant().toEpochMilli()
        }, if(best.size < requested) "Requested $requested; generated ${best.size}: quiet window, weights, minimum gap and hourly cap limit capacity" else null)
    }
}
