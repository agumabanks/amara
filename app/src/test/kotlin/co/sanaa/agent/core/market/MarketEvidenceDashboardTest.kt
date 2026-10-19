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
    @Test fun oneSellerCannotEstablishMarketAndExtremePriceCannotDriveThePosition() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_market.db")
        MarketDatabase(c).use { db ->
            val now=System.currentTimeMillis()
            fun offer(key:String,seller:String,price:Int) = db.writableDatabase.execSQL(
                "INSERT INTO jiji_listings(listing_key,title,price_ugx,category,source,scraped_at,first_seen,last_seen,seller_name) VALUES(?,?,?,?,?,?,?,?,?)",
                arrayOf<Any>(key,"Laser Printer 123",price,"Printers","JIJI",now,now,now,seller))
            offer("a","Seller one",100000);offer("b","Seller one",100000);offer("c","Seller one",100000)
            val m=MarketAnalyzer(c,db)
            assertEquals("UNKNOWN",m.compareOurProduct("Laser Printer 123",105000).position)
            offer("d","Seller two",110000);offer("e","Seller three",10000000)
            val position=m.compareOurProduct("Laser Printer 123",105000)
            assertEquals("AT_MARKET",position.position)
            assertEquals(110000,position.marketMedianUgx)
            assertEquals(3,position.independentSellers)
            assertEquals(3,position.evidence.size)
        }
    }
    @Test fun conditionAndServiceBillingUnitsMustMatch() {
        assertFalse(MarketEvidence.comparable("Office printer used","Office printer refurbished"))
        assertFalse(MarketEvidence.comparable("Design hosting per month","Design hosting per year"))
        assertTrue(MarketEvidence.comparable("Laser Printer 123","Laser Printer 123"))
    }
    @Test fun emptyResearchRemainsVisibleWithoutPretendingItCollectedOffers() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_market.db")
        MarketDatabase(c).use { db ->
            db.researchStarted("one","JIJI","Exact product",100)
            assertEquals("RUNNING",db.researchHistory(200).single()["status"])
            db.researchFinished("one",0,"search_results_unverified",300)
            assertEquals("NO_EVIDENCE",db.researchHistory(400).single()["status"])
            assertEquals(0,db.researchHistory(400).single()["offers"])
            db.researchStarted("two","JUMIA","Featured",500)
            assertEquals("INTERRUPTED",db.researchHistory(2_000_000).first()["status"])
        }
    }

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
