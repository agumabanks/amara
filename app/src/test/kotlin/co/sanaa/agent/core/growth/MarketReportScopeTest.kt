package co.sanaa.agent.core.growth

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MarketReportScopeTest {
    private fun item(scope:String)=SokoListing("7","Office chair","Blue fabric",120000,"Furniture",1,0,2,
        "https://soko24.co/chair.jpg",JSONObject().put("slug","chair").put("shop_scope",scope))
    @Test fun reportBindsToTheCatalogueShop() {
        assertEquals("708:128",MarketGrowthReview.catalogueScope(listOf(item("708:128"),item("708:128").copy(id="8"))))
    }
    @Test fun missingOrMixedShopCannotProduceReportOrDrafts() {
        for(rows in listOf(emptyList(),listOf(item("")),listOf(item("708:128"),item("319:37")),listOf(item("708:128"),item("")))) {
            assertTrue(runCatching { MarketGrowthReview.catalogueScope(rows) }.isFailure)
        }
    }
    @Test fun legacyDifferentShopExpiredAndFutureReportsAreHeld() {
        val now=1_000_000_000L
        val report=JSONObject().put("shop_scope","708:128").put("generatedAt",now)
        assertTrue(MarketGrowthReview.reportMatchesScope(report,"708:128",now))
        assertFalse(MarketGrowthReview.reportMatchesScope(report,"319:37",now))
        assertFalse(MarketGrowthReview.reportMatchesScope(report,null,now))
        assertFalse(MarketGrowthReview.reportMatchesScope(JSONObject().put("generatedAt",now),"708:128",now))
        assertFalse(MarketGrowthReview.reportMatchesScope(report,"708:128",now-1))
        assertFalse(MarketGrowthReview.reportMatchesScope(report,"708:128",now+8*86_400_000L))
    }
    @Test fun managerContextRequiresTheShorterFreshnessWindow() {
        val now=1_000_000_000L
        val report=JSONObject().put("shop_scope","708:128").put("generatedAt",now-2*86_400_000L)
        assertTrue(MarketGrowthReview.reportMatchesScope(report,"708:128",now))
        assertFalse(MarketGrowthReview.reportMatchesScope(report,"708:128",now,maxAgeMillis=86_400_000L))
    }

}
