package co.sanaa.agent.core.work
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class TikTokActiveProfileSourceTest {
 private val snapshot=WorldSnapshot(false,true,80,ThermalState.NORMAL,true,12,false,0,0,0)
 @Test fun pausedDailyPlanningDoesNotPreventNonPostingNativeProfileCheck() = runBlocking {
  val s=TikTokActiveProfileSource({true},{false},{PostingAccount("tiktok","@owner","1:2")},{1800000L})
  val job=s.propose(snapshot).single()
  assertEquals(WorkKind.INTERNAL_HEALTH_CHECK,job.kind)
  assertTrue(job.payload.getBoolean("tiktok_profile_observe"))
  assertTrue(Capability.SCREEN in job.requires)
  assertFalse(job.kind==WorkKind.TIKTOK_POST_PUBLISH)
  assertEquals(job.dedupeKey,s.propose(snapshot).single().dedupeKey)
 }
 @Test fun ownerActivityOfflineDisabledAndQuietHoursNeverProposeScreenWork() = runBlocking {
  val s=TikTokActiveProfileSource({true},{false},{PostingAccount("tiktok","@owner","1:2")})
  assertTrue(s.propose(snapshot.copy(ownerActive=true)).isEmpty())
  assertTrue(s.propose(snapshot.copy(networkAvailable=false)).isEmpty())
  assertTrue(s.propose(snapshot.copy(quietHours=true)).isEmpty())
  assertTrue(TikTokActiveProfileSource({false},{true},{PostingAccount("tiktok","@owner","1:2")}).propose(snapshot).isEmpty())
  assertTrue(TikTokActiveProfileSource({true},{true},{null}).propose(snapshot).isEmpty())
 }
 @Test fun alwaysOnOnlyOverridesQuietHoursAndNewBucketNeverPosts() = runBlocking {
  var now=1800000L
  val s=TikTokActiveProfileSource({true},{true},{PostingAccount("tiktok","@owner","1:2")},{now})
  val old=s.propose(snapshot.copy(quietHours=true)).single()
  now+=900000
  val next=s.propose(snapshot.copy(quietHours=true)).single()
  assertNotEquals(old.dedupeKey,next.dedupeKey)
  assertEquals(WorkKind.INTERNAL_HEALTH_CHECK,next.kind)
  assertTrue(s.propose(snapshot.copy(ownerActive=true,quietHours=true)).isEmpty())
 }
}
