package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SeasonalDealTest {
    private val now=1798043580000L
    private fun offer()=JSONObject().put("active",true).put("campaign_title","Festive deals")
        .put("starts_at",now/1000).put("ends_at",now/1000+3600).put("from",false)
        .put("listing_id","42").put("original_ugx",190000).put("price_ugx",133000)
    private fun listing(row:JSONObject=offer())=SokoListing("42","Premium Leather Sneakers","",190000L,"Footwear",
        1,0,2,"https://example.org/item.jpg",JSONObject().put("seasonal_deal",row))
    private fun ad(l:SokoListing,channel:String="tiktok",hide:Boolean=false)=AdStudioPolicy.apply(
        AmaraAdSpec.from(l,artworkTemplate="editorial"),l,channel,"1:2",1,
        AdStudioPolicy.defaults(channel).put("showPrice",!hide),
        AdStudioPolicy.defaults(channel).getJSONArray("templates").getString(0),now)

    @Test fun exactIntervalAndQuoteAreRequired() {
        for(time in listOf(now-1,now+3600000)) assertNull(SeasonalDeal.current(listing(),"x",time))
        for(row in listOf(offer().put("active",false),offer().put("price_ugx",0),offer().put("price_ugx",190000),
            offer().put("listing_id","service:42"),offer().put("price_ugx","10"),offer().put("ends_at",now)))
            assertNull(SeasonalDeal.current(listing(row),"x",now))
        assertNull(SeasonalDeal.current(listing().copy(stock=0),"x",now))
        assertNull(SeasonalDeal.current(listing().copy(raw=JSONObject()),"x",now))
    }
    @Test fun bothDesignsAreRepeatableAndDecemberOnly() {
        val designs=listOf("a","b").map {SeasonalDeal.current(listing(),it,now)!!.design}
        assertEquals(setOf("ribbon","holly"),designs.toSet())
        assertFalse(SeasonalDeal.current(listing(offer().put("campaign_title","Back to school")),"a",now)!!.christmas)
        val jan=java.time.Instant.parse("2027-01-02T00:00:00Z").toEpochMilli()
        assertFalse(SeasonalDeal.current(listing(offer().put("ends_at",jan/1000+1)),"a",jan)!!.christmas)
    }
    @Test fun allChannelsPreservePriceVisibilityAndRecheckBoundFacts() {
        for(channel in AdStudioPolicy.channels.keys) {
            val l=listing()
            val spec=ad(l,channel)
            val payload=JSONObject(spec.toJson().toString())
            assertEquals("133,000/=",spec.price)
            assertTrue(SeasonalDeal.matches(payload,l,now))
            assertFalse(SeasonalDeal.matches(payload,l,now+3600000))
            assertFalse(SeasonalDeal.matches(payload,listing(offer().put("price_ugx",120000)),now))
            assertFalse(SeasonalDeal.matches(payload,listing(offer().put("campaign_title","Other")),now))
            assertFalse(SeasonalDeal.matches(payload.put("price","1/="),l,now))
            val hidden=ad(l,channel,true)
            assertEquals("",hidden.price)
            assertFalse(hidden.studio!!.has(SeasonalDeal.KEY))
            assertEquals("Premium Leather Sneakers",l.title)
        }
    }
    @Test fun variantPricesAndServicesKeepTheirQualifier() {
        assertEquals("From 133,000/=",ad(listing(offer().put("from",true))).price)
        val s=listing().copy(id="service:42",stock=null,raw=JSONObject().put("offering_type","SERVICE")
            .put("seasonal_deal",offer().put("listing_id","service:42").put("from",true)))
        assertTrue(SeasonalDeal.current(s,"a",now)!!.from)
    }
}
