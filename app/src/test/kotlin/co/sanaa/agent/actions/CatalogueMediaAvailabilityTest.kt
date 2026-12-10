package co.sanaa.agent.actions
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class CatalogueMediaAvailabilityTest {
 private lateinit var context:Context
 @Before fun reset() {context=ApplicationProvider.getApplicationContext();context.getSharedPreferences("catalogue_media_availability",0).edit().clear().commit()}
 @Test fun failedCandidateIsSkippedAcrossRestartButRetriedAfterAnHour() {
  CatalogueMediaAvailability(context).record("shop-a:list:gallery-a",false,1000L)
  val next=CatalogueMediaAvailability(context)
  assertEquals(false,next.remembered("shop-a:list:gallery-a",2000L))
  assertNull(next.remembered("shop-a:list:gallery-a",1000L+60*60_000L))
 }
 @Test fun changedGalleryAndOtherShopAreNotHeldByOldFailure() {
  val store=CatalogueMediaAvailability(context);store.record("shop-a:gallery-a",false,1000L)
  assertNull(store.remembered("shop-a:gallery-b",2000L));assertNull(store.remembered("shop-b:gallery-a",2000L))
 }
 @Test fun successExpiresSoonAndClockRollbackInvalidatesCache() {
  val store=CatalogueMediaAvailability(context);store.record("photo",true,1000L)
  assertEquals(true,store.remembered("photo",2000L))
  assertNull(store.remembered("photo",1000L+5*60_000L));assertNull(store.remembered("photo",999L))
 }
 @Test fun cacheRetentionIsBoundedAndKeepsRecentFailures() {
  val store=CatalogueMediaAvailability(context)
  for(i in 1..140)store.record("listing:$i",false,i*1000L)
  assertEquals(128,context.getSharedPreferences("catalogue_media_availability",0).all.size)
  assertNull(store.remembered("listing:1",141000L));assertEquals(false,store.remembered("listing:140",141000L))
 }
}
