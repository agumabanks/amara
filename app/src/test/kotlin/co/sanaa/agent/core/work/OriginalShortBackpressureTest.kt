package co.sanaa.agent.core.work
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class OriginalShortBackpressureTest {
 private fun item(key:String,channel:String="@shop",scope:String="708:128",attempt:Int=0)=WorkItem(key,Domain.YOUTUBE,WorkKind.YOUTUBE_SHORT_PUBLISH,
   JSONObject().put("catalogue_cycle",true).put("source_post_key",key).put("youtube_channel",channel).put("shop_scope",scope),
   220.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=180,attempt=attempt,requires=setOf(Capability.SCREEN))
 @Test fun pausedPhoneKeepsOneFreshUntouchedOpportunityAndPreservesReceiptKeysAcrossRestart() {
  val context=RuntimeEnvironment.getApplication()
  WorkQueue(context).use { q ->
   q.offer(item("youtube-original:prepared").also{it.payload.put("listing_id","42")})
   q.offer(item("youtube-original:retry",attempt=1))
   q.offer(item("youtube-original:owner").also{it.payload.put("owner_command",true)})
   q.offer(item("youtube-original:daily").also{it.payload.put("daily_slot",123)})
   q.offer(item("youtube-original:other-channel",channel="@other"))
   q.offer(item("youtube-original:other-shop",scope="328:41"))
   repeat(40) { assertEquals(WorkQueue.OfferResult.ACCEPTED,q.offer(item("youtube-original:bucket-$it"))) }
  }
  WorkQueue(context).use { q ->
   assertEquals(setOf("youtube-original:prepared","youtube-original:retry","youtube-original:owner","youtube-original:daily","youtube-original:other-channel","youtube-original:other-shop","youtube-original:bucket-39"),q.allPending().map{it.dedupeKey}.toSet())
   assertEquals(WorkQueue.OfferResult.DEDUPED,q.offer(item("youtube-original:bucket-0")))
   assertEquals(7,q.allPending().size)
  }
 }
 @Test fun postingUsesOwnerBatteryFloorAndInternetAcrossEveryThermalState() {
  val context=RuntimeEnvironment.getApplication()
  val budget=PhoneTimeBudgeter(context,config={1440})
  val world=WorldSnapshot(false,true,47,ThermalState.WARM,true,21,false,0,0,0)
  for(kind in listOf(WorkKind.TIKTOK_POST_PUBLISH,WorkKind.YOUTUBE_SHORT_PUBLISH,WorkKind.TIKTOK_STORY_PUBLISH,WorkKind.WA_BROADCAST)) {
   val post=item("youtube-original:due").copy(kind=kind)
   for(heat in ThermalState.values()) {
    for(charge in listOf(16,19,20,46,50,51,100)) {
     val live=world.copy(thermalState=heat,batteryPercent=charge)
     assertNotNull(budget.requestSession(live,post))
     assertFalse(AmaraWorkLoop.shouldStopForDeviceHealth(live,post))
    }
    assertNull(budget.requestSession(world.copy(thermalState=heat,batteryPercent=15),post))
    assertTrue(AmaraWorkLoop.shouldStopForDeviceHealth(world.copy(thermalState=heat,batteryPercent=15),post))
    assertNotNull(budget.requestSession(world.copy(thermalState=heat,batteryPercent=16),post))
    assertNull(budget.requestSession(world.copy(thermalState=heat,networkAvailable=false),post))
    assertTrue(AmaraWorkLoop.shouldStopForDeviceHealth(world.copy(thermalState=heat,networkAvailable=false),post))
   }
   assertNull(budget.requestSession(world.copy(ownerActive=true),post))
  }
  val persisted=BatteryWorkHold(context)
  assertTrue(persisted.observe(15));assertTrue(BatteryWorkHold(context).isHeld())
  assertFalse(BatteryWorkHold(context).observe(16))
 }
}
