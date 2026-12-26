package co.sanaa.agent.core.growth
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class TikTokProfileGrowthTest {
 @Test fun oneProfilesReceiptDoesNotInventExposureOnAnother() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_growth.db")
  val first=GrowthStore.tikTokAudience("1:2","@first.owner")
  val second=GrowthStore.tikTokAudience("1:2","@second.owner")
  val ad=SokoListing("chair","Office chair","Blue fabric",120000,"Furniture",1,0,2,
   "https://soko24.co/uploads/chair.jpg",JSONObject().put("slug","chair"))
  GrowthStore(c).use {
   it.bind("post-first",first,ad);it.outcome("post-first","VERIFIED")
   assertEquals(setOf("chair"),it.recentTikTokListingIds(first))
   assertTrue(it.recentTikTokListingIds(second).isEmpty())
   assertEquals("chair",it.selectForAudience(listOf(ad),second)?.id)
   assertTrue(it.selectForAudience(listOf(ad),first)==null)
  }
 }
 @Test fun unknownLegacyReceiptsAndUncertaintyRemainProtectiveAfterUpgrade() {
  val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_growth.db")
  val audience=GrowthStore.tikTokAudience("1:2","@current.owner")
  val ad=SokoListing("chair","Office chair","Blue fabric",120000,"Furniture",1,0,2,
   "https://soko24.co/uploads/chair.jpg",JSONObject().put("slug","chair"))
  GrowthStore(c).use {
   it.bind("legacy-success","tiktok:1:2",ad);it.outcome("legacy-success","VERIFIED")
   it.bind("legacy-uncertain","tiktok:1:2",ad.copy(id="unknown"));it.outcome("legacy-uncertain","UNCERTAIN")
   assertEquals(setOf("chair"),it.recentTikTokListingIds(audience))
   assertEquals(setOf("unknown"),it.unresolvedListingIds(audience))
   assertTrue(it.unresolvedListingIds(GrowthStore.tikTokAudience("1:3","@current.owner")).isEmpty())
   assertTrue(it.selectForAudience(listOf(ad,ad.copy(id="unknown")),audience)==null)
   assertEquals("fresh",it.selectForAudience(listOf(ad,ad.copy(id="fresh")),audience)?.id)
  }
 }
}
