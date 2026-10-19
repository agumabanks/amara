package co.sanaa.agent.core.work

import org.junit.Assert.*
import org.junit.Test
import java.time.*
import kotlin.random.Random

class DailyPostingPlanTest {
    @Test fun fourteenDaySimulationForEveryAccount() {
        val zone=ZoneId.of("Africa/Kampala")
        val start=LocalDate.of(2026,10,1)
        for((name,platform) in listOf("Soko24-Hosa" to "tiktok","Sanaa-Media" to "tiktok","YouTube-Shorts" to "youtube")) {
            val config=DailyPostingConfig.defaults(platform)
            val counts=mutableListOf<Int>()
            repeat(14) { i ->
                val day=start.plusDays(i.toLong())
                val plan=DailyPostingPlanner.generate(day,config,Random(20260930+name.hashCode()+i))
                assertNull(plan.reductionReason)
                assertTrue(plan.requested in config.dailyMin..config.dailyMax)
                assertEquals(plan.requested,plan.timestamps.size)
                assertEquals(plan.timestamps.size,plan.timestamps.distinct().size)
                val locals=plan.timestamps.map { Instant.ofEpochMilli(it).atZone(zone) }
                assertTrue(locals.all { it.toLocalDate()==day && !config.quiet(it.toLocalTime()) })
                assertTrue(plan.timestamps.zipWithNext().all { (a,b) -> b-a>=config.minGapMinutes*60_000L })
                assertTrue(locals.groupingBy { it.hour }.eachCount().values.all { it<=config.hourlyCap })
                counts.add(plan.timestamps.size)
            }
            assertTrue(counts.distinct().size > 1)
            println("SIMULATION account=$name days=14 counts=$counts quiet_violations=0 gap_violations=0 hourly_cap_violations=0")
        }
    }
    @Test fun impossibleVolumeReducedAndLoggedNotForced() {
        val config=DailyPostingConfig(40,50,50,quietStart="01:00",quietEnd="23:00",hourlyCap=1)
        val plan=DailyPostingPlanner.generate(LocalDate.of(2026,10,1),config,Random(1))
        assertTrue(plan.timestamps.size<=2)
        assertNotNull(plan.reductionReason)
    }
    @Test fun partialQuietHoursAndZeroWeightsAreRespected() {
        val config=DailyPostingConfig(3,3,3,quietStart="08:30",quietEnd="12:15",hourWeights=List(24) { if(it in 8..12) 1.0 else 0.0 })
        val plan=DailyPostingPlanner.generate(LocalDate.of(2026,10,1),config,Random(7))
        assertEquals(3,plan.timestamps.size)
        assertTrue(plan.timestamps.all { val t=Instant.ofEpochMilli(it).atZone(ZoneId.of(config.timezone)).toLocalTime();t.hour in 8..12 && !config.quiet(t) })
    }
    @Test fun invalidConfigIsRejectedInsteadOfSilentlyClamped() {
        assertTrue(runCatching { DailyPostingConfig(dailyMax=80).validate() }.isFailure)
        assertTrue(runCatching { DailyPostingConfig(hourWeights=List(24) { 0.0 }).validate() }.isFailure)
        assertTrue(runCatching { DailyPostingConfig(hourWeights=listOf(1.0)).validate() }.isFailure)
        assertTrue(runCatching { DailyPostingConfig(timezone="wrong").validate() }.isFailure)
    }
}
