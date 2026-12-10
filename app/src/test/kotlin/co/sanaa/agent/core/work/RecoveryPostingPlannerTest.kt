package co.sanaa.agent.core.work
import org.junit.Test
import org.junit.Assert.*
import java.time.ZonedDateTime
class RecoveryPostingPlannerTest {
 @Test fun recoveryFitsOnlyRemainingDayAndReportsShortfall() {
  val now=ZonedDateTime.parse("2026-10-09T22:30:00+03:00[Africa/Kampala]").toInstant().toEpochMilli()
  val result=RecoveryPostingPlanner.plan(now,20,DailyPostingConfig())
  assertEquals(2,result.times.size);assertEquals(18,result.shortfall)
  assertTrue(result.times.zipWithNext().all { it.second-it.first>=600000 })
 }
 @Test fun recoveryIncludesExistingDispatchesInHourLimitAndGap() {
  val now=ZonedDateTime.parse("2026-10-09T12:30:00+03:00[Africa/Kampala]").toInstant().toEpochMilli()
  val occupied=listOf(now-25*60000,now-20*60000,now-15*60000,now-10*60000,now-5*60000)
  val result=RecoveryPostingPlanner.plan(now,3,DailyPostingConfig(),occupied)
  assertEquals(3,result.times.size)
  assertTrue(result.times.first()>=now+30*60000)
 }
 @Test fun recoveryWaitsForQuietHoursToEnd() {
  val now=ZonedDateTime.parse("2026-10-09T05:00:00+03:00[Africa/Kampala]").toInstant().toEpochMilli()
  val result=RecoveryPostingPlanner.plan(now,4,DailyPostingConfig())
  assertEquals(4,result.times.size);assertEquals(0,result.shortfall)
  assertTrue(result.times.first()>=now+3600000)
 }
}
