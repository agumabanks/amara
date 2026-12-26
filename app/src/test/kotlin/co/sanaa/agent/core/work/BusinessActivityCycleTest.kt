package co.sanaa.agent.core.work
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class BusinessActivityCycleTest {
 @Test fun anOrdinaryTurnCannotSuppressAnOwnerBoostInTheSameThirtyEightMinuteBucket() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
  val cycle=BusinessActivityCycle(c){38};cycle.enable()
  val routine=item(WorkKind.TIKTOK_POST_PUBLISH)
  val boost=routine.copy(dedupeKey="promote:fixture:5:tiktok:@fixture",payload=JSONObject().put("promote_campaign_id","fixture"))
  val start=787980L*38*60_000L
  cycle.outcome(WorkResult(routine,WorkStatus.SKIPPED),start+60_000)
  assertTrue(cycle.completedTurn(routine,start+20*60_000))
  assertNull(BusinessActivityCycle.lane(boost))
  assertFalse(cycle.completedTurn(boost,start+20*60_000))
  assertFalse(cycle.retireFailedOccurrence(WorkResult(boost,WorkStatus.FAILED)))
 }
 @Test fun aProvedRoutineBoostWaitRetainsItsOpportunityAndConsumesNoTurn() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
  val cycle=BusinessActivityCycle(c){38};cycle.enable();val routine=item(WorkKind.TIKTOK_POST_PUBLISH)
  val wait=WorkResult(routine,WorkStatus.SKIPPED,noExternalAction=true,deferredForPromote=true,
   failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Owner boost wait",true,60_000))
  assertTrue(wait.isPromotePreparationWait)
  assertFalse(cycle.retireFailedOccurrence(wait))
  cycle.outcome(wait,1000)
  assertFalse(BusinessActivityCycle(c){38}.completedTurn(routine,2000))
 }
 @Test fun consecutiveBoostSlotsUseTheirScheduleAndLeaveRoutineRotationIntact() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
  val cycle=BusinessActivityCycle(c){38};cycle.enable()
  val first=item(WorkKind.TIKTOK_POST_PUBLISH,JSONObject().put("promote_campaign_id","fixture"))
  val next=first.copy(dedupeKey="next-boost-slot")
  cycle.outcome(WorkResult(first,WorkStatus.DONE),1000)
  assertFalse(cycle.completedTurn(next,30*60_000))
  val routine=item(WorkKind.TIKTOK_POST_PUBLISH)
  assertFalse(cycle.completedTurn(routine,2000))
  cycle.outcome(WorkResult(routine,WorkStatus.DONE),2000)
  assertTrue(cycle.completedTurn(routine,3000))
  assertFalse(cycle.completedTurn(next,3000))
 }
 @Test fun anUnprovedWaitFlagCannotHideAnOrdinaryFailedTurn() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
  val cycle=BusinessActivityCycle(c){38};cycle.enable();val routine=item(WorkKind.TIKTOK_POST_PUBLISH)
  val unproved=WorkResult(routine,WorkStatus.SKIPPED,deferredForPromote=true,
   failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Other hold",true,60_000))
  assertFalse(unproved.isPromotePreparationWait)
  assertTrue(cycle.retireFailedOccurrence(unproved))
  cycle.outcome(unproved,1000)
  assertTrue(cycle.completedTurn(routine,2000))
  assertFalse(cycle.completedTurn(item(WorkKind.YOUTUBE_SHORT_PUBLISH),2000))
 }
 @Test fun statusKeepsItsOwnSavedIntervalRatherThanTikToksBusinessTurn() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
  val cycle=BusinessActivityCycle(c){30};cycle.enable()
  val status=item(WorkKind.WA_BROADCAST,JSONObject().put("status_media",true))
  cycle.outcome(WorkResult(status,WorkStatus.DONE),1000)
  assertNull(BusinessActivityCycle.lane(status))
  assertFalse(cycle.completedTurn(status,2000))
  assertFalse(cycle.retireFailedOccurrence(WorkResult(status,WorkStatus.FAILED)))
 }
 private fun item(k:WorkKind,p:JSONObject=JSONObject())=WorkItem("key-$k",Domain.INTERNAL,k,p,1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
 @Test fun failedTurnSurvivesRestartButOtherLanesAndNextCycleContinue() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
  val cycle=BusinessActivityCycle(c){19};cycle.enable();val t=item(WorkKind.TIKTOK_POST_PUBLISH)
  cycle.outcome(WorkResult(t,WorkStatus.FAILED),1000)
  assertTrue(BusinessActivityCycle(c){19}.completedTurn(t,2000))
  assertFalse(cycle.completedTurn(item(WorkKind.YOUTUBE_SHORT_PUBLISH),2000))
  assertFalse(cycle.completedTurn(t,19*60000L))
 }
 @Test fun groupAndStatusTurnsAreIndependentAndCustomerRepliesNeverRotateOut() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
  val cycle=BusinessActivityCycle(c){30};cycle.enable()
  val group=item(WorkKind.WA_BROADCAST,JSONObject().put("group_target","Group"))
  cycle.outcome(WorkResult(group,WorkStatus.ESCALATED),1000)
  assertFalse(cycle.completedTurn(item(WorkKind.WA_BROADCAST,JSONObject().put("status_media",true)),2000))
  assertFalse(cycle.completedTurn(item(WorkKind.WA_REPLY_INBOUND),2000))
 }
 @Test fun groupIntervalsAreNeverConsumedByTheSharedBusinessTurn() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
  val cycle=BusinessActivityCycle(c){30};cycle.enable()
  fun group(id:String)=item(WorkKind.WA_BROADCAST,JSONObject().put("group_id",id).put("group_target","Group $id"))
  cycle.outcome(WorkResult(group("a"),WorkStatus.DONE),1000)
  assertFalse(cycle.completedTurn(group("a"),2000)) // its durable group due time controls spacing
  assertFalse(cycle.completedTurn(group("b"),2000))
  assertFalse(cycle.retireFailedOccurrence(WorkResult(group("b"),WorkStatus.FAILED)))
 }
 @Test fun overnightResetPreservesLifetimeEvidenceAndLeavesOtherBreakersAlone() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_safety.db")
  SafetyGovernor(c).use { g ->
   g.writableDatabase.execSQL("INSERT INTO kind_breakers(kind,last_trip_at,cooldown_until,consecutive_failures,trip_count,attempts_total,failures_total) VALUES('YOUTUBE_SHORT_PUBLISH',1,9999999999999,3,10,100,80)")
   g.resetPublishingBefore(2)
   assertFalse(g.isKindBreakerOpen(WorkKind.YOUTUBE_SHORT_PUBLISH))
   g.readableDatabase.rawQuery("SELECT attempts_total,failures_total FROM kind_breakers WHERE kind='YOUTUBE_SHORT_PUBLISH'",null).use { it.moveToFirst();assertEquals(100,it.getInt(0));assertEquals(80,it.getInt(1)) }
  }
 }
 @Test fun nextPlanDoesNotPretendThatMissingLanesFinished() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
  val cycle=BusinessActivityCycle(c){19};cycle.enable()
  cycle.observePlan(setOf("tiktok","youtube","market"),1000)
  cycle.outcome(WorkResult(item(WorkKind.TIKTOK_POST_PUBLISH),WorkStatus.FAILED),2000)
  cycle.observePlan(setOf("tiktok","youtube","market"),19*60000L)
  assertFalse(cycle.completedTurn(item(WorkKind.TIKTOK_POST_PUBLISH),19*60000L))
  assertEquals(1,c.getSharedPreferences("business_activity_cycle",0).getLong("plan_cycle",-1))
  assertEquals(0,c.getSharedPreferences("business_activity_cycle",0).getLong("turn:tiktok",-1))
 }

 @Test fun allActivityIntervalsRespectTheOwnersActiveWindow() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("tiktok_cadence",0).edit().clear().commit()
  val cadence=TikTokCadence(c);cadence.setActivityWindow(8,20,38,"Africa/Kampala")
  assertEquals(19L,cadence.effectiveIntervalMinutes(19,java.time.Instant.parse("2026-10-09T10:00:00Z").toEpochMilli()))
  assertEquals(38L,cadence.effectiveIntervalMinutes(19,java.time.Instant.parse("2026-10-09T18:00:00Z").toEpochMilli()))
 }

 @Test fun freshPromotionalOccurrencesReplaceFailedAttemptsButCustomerRecoveryRemains() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("business_activity_cycle",0).edit().clear().commit()
  val cycle=BusinessActivityCycle(c){19}
  val failed=WorkResult(item(WorkKind.YOUTUBE_SHORT_PUBLISH),WorkStatus.FAILED)
  assertFalse(cycle.retireFailedOccurrence(failed));cycle.enable();assertTrue(cycle.retireFailedOccurrence(failed))
  assertFalse(cycle.retireFailedOccurrence(WorkResult(item(WorkKind.WA_REPLY_INBOUND),WorkStatus.FAILED)))
 }

}
