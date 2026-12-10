package co.sanaa.agent.core.market
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class MarketEvidenceDashboardTest {
    @Test fun actualCatalogueSummaryProducesComparisonsAndStaleEvidenceCannotPriceOrTrend() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_market.db")
        MarketDatabase(c).use { db ->
            val now=System.currentTimeMillis()
            repeat(3) { i ->
                for(old in listOf(false,true)) db.writableDatabase.execSQL("INSERT INTO jiji_listings(listing_key,title,price_ugx,category,source,scraped_at,first_seen,last_seen,description,seller_name,location) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any>("$old-$i",if(old) "Office Chair" else "Laser Printer 123",if(old) 999999 else 100000+i*1000,"General","JIJI",now,now,if(old) now-8*86400000L else now,"","Seller $i","Kampala"))
            }
            val m=MarketAnalyzer(c,db)
            val offering=SokoListing("printer","Laser Printer 123","",99000,"General",1,0,1,null,JSONObject())
            assertEquals("Laser Printer 123" to 99000,m.parseSokoProduct(offering.summary()))
            assertEquals("Office Chair" to 90000,m.parseSokoProduct("Office Chair (UGX 90,000)"))
            val dashboard=m.dashboard(listOf(offering.summary(),"Office Chair — UGX 90,000"))
            val coverage=dashboard["coverage"] as Map<*,*>
            assertEquals(2,coverage["comparedOfferings"]);assertEquals(1,coverage["sufficientComparisons"])
            val source=(dashboard["sources"] as List<*>).first() as Map<*,*>
            assertEquals(3,source["recentListings"]);assertEquals(3,source["staleListings"]);assertEquals(101000,source["averagePriceUgx"])
            assertEquals(setOf("printer"),m.groundedTrendListingIds(listOf(offering,offering.copy(id="chair",title="Office Chair"))))
            assertEquals(0,m.compareOurProduct("Office Chair",90000).competitorCount)
        }
    }
    @Test fun genericRepeatedWordDoesNotBecomeDemandForAnotherOffering() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_market.db")
        MarketDatabase(c).use { db ->
            val now=System.currentTimeMillis()
            repeat(3) { i -> db.writableDatabase.execSQL("INSERT INTO jiji_listings(listing_key,title,price_ugx,category,source,scraped_at,first_seen,last_seen) VALUES(?,?,?,?,?,?,?,?)",
                arrayOf<Any>("$i","Professional computer repair",10000,"Services","JIJI",now,now,now)) }
            val m=MarketAnalyzer(c,db)
            assertTrue(m.groundedTrendListingIds(listOf(SokoListing("logo","Professional logo design","",50000,"Services",1,0,1,null,JSONObject()))).isEmpty())
            assertNull(m.parseSokoProduct("Unknown — UGX 0"))
        }
    }
}
