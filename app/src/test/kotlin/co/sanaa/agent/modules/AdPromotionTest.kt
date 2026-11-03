package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.AdStudioSettings
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class AdPromotionTest {
    private val now=Instant.parse("2026-11-03T10:00:00Z").toEpochMilli()
    private fun terms()=AdPromotion("17",17900,13500,"2026-11-03","2026-11-05")
    private fun item()=SokoListing("17","Chicken legs","Fresh chicken legs.",13500,"Food",1,0,8,
        "https://soko24.co/chicken.jpg",JSONObject().put("shop_scope","7:8").put("slug","chicken").put("unit","kg"))
    private fun options()=AdStudioPolicy.defaults("groups").put("promotions",JSONObject().put("17",terms().toJson()))
    private fun ad(opts:JSONObject=options())=AdStudioPolicy.apply(AmaraAdSpec.from(item(),"+256700000000","Sample shop"),item(),"groups","7:8",1,opts,"square-calm",now)
    @Test fun exactSavingsNeverOverstatesPercentageAndDatesIncludeTheWholeLastKampalaDay() {
        val t=terms();assertEquals(4400L,t.savings);assertEquals(24,t.percent)
        assertTrue(t.active(Instant.parse("2026-11-02T21:00:00Z").toEpochMilli()))
        assertFalse(t.active(Instant.parse("2026-11-02T20:59:59Z").toEpochMilli()))
        assertTrue(t.active(Instant.parse("2026-11-05T20:59:59Z").toEpochMilli()))
        assertFalse(t.active(Instant.parse("2026-11-05T21:00:00Z").toEpochMilli()))
        assertEquals("3 Nov 2026 – 5 Nov 2026",t.dates())
        assertEquals(t,AdPromotion.fromJson(t.toJson()))
    }
    @Test fun onlyAnExactCurrentCatalogueOfferCanBecomeADiscountCreative() {
        assertEquals(terms(),ad().promotion)
        assertThrows(IllegalStateException::class.java) {AdPromotion.configured(options(),item().copy(priceUgx=14000),now)}
        assertNull(AdPromotion.configured(options(),item().copy(id="18"),now))
        assertNull(AdPromotion.configured(options(),item(),Instant.parse("2026-11-06T00:00:00Z").toEpochMilli()))
        assertNull(AdPromotion.configured(options(),item(),Instant.parse("2026-11-01T00:00:00Z").toEpochMilli()))
        assertThrows(IllegalArgumentException::class.java) {AdPromotion("17",100,100,"2026-11-03","2026-11-05")}
        assertThrows(IllegalArgumentException::class.java) {AdPromotion("17",200,100,"2026-11-06","2026-11-05")}
        assertThrows(Exception::class.java) {AdPromotion("17",200,100,"2026-02-30","2026-11-05")}
        assertThrows(IllegalArgumentException::class.java) {AdPromotion.fromJson(terms().toJson().put("offerPrice",13500.5))}
    }
    @Test fun discountCaptionAndSavedArtworkBindOneProductAndRespectHiddenPrices() {
        val saved=AmaraAdSpec.fromJson(ad().toJson());val caption=AdStudioPolicy.caption(saved,item(),"groups")
        assertTrue(caption.contains("Was UGX 17,900"));assertTrue(caption.contains("Save UGX 4,400 (24% off)"))
        assertTrue(caption.contains("3 Nov 2026 – 5 Nov 2026"));assertTrue(caption.contains("8 available"))
        assertFalse(saved.studio!!.has("promotions"))
        val hidden=ad(options().put("showPrice",false));val text=AdStudioPolicy.caption(hidden,item(),"groups")
        for(value in listOf("17,900","13,500","4,400","24%"))assertFalse(text.contains(value))
        assertEquals("",hidden.price);assertTrue(text.contains("3 Nov 2026"))
        assertNull(AdStudioSettings.promotionCatalogueReason(saved.toJson(),item()))
        assertNotNull(AdStudioSettings.promotionCatalogueReason(saved.toJson(),item().copy(stock=0)))
        assertNotNull(AdStudioSettings.promotionCatalogueReason(saved.toJson(),item().copy(stock=9)))
        assertNotNull(AdStudioSettings.promotionCatalogueReason(saved.toJson(),item().copy(priceUgx=15000)))
    }
    @Test fun statusCanUseAPhotoWithoutLeavingAVideoMotionBrief() {
        val item=item();val base=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(item),item,AmaraCreativeDirector.Channel.STATUS,0)
        val result=AdStudioPolicy.apply(base,item,"status","7:8",2,AdStudioPolicy.defaults("status").put("mediaFormat","photo"),"editorial",now)
        assertEquals("photo",result.format);assertNull(result.motion)
        assertEquals("photo",AmaraAdSpec.fromJson(result.toJson()).format)
        assertThrows(IllegalArgumentException::class.java) {AdStudioPolicy.validate("tiktok",AdStudioPolicy.defaults("tiktok").put("mediaFormat","photo"))}
    }
    @Test fun terminalDeliveryCanBeHiddenAndHiddenPricesAlsoHideDeliveryCharges() {
        val base=AmaraAdSpec.from(item(),"+256700000000","Sample shop").copy(deliveryAreas="Within 3 km of our pickup point",deliveryTerms="UGX 4,000; confirmed at checkout.")
        val visible=AdStudioPolicy.apply(base,item(),"groups","7:8",1,options(),"square-calm",now)
        assertTrue(AdStudioPolicy.caption(visible,item(),"groups").contains("Delivery areas: Within 3 km"))
        assertTrue(AdStudioPolicy.caption(visible,item(),"groups").contains("UGX 4,000"))
        val hidden=AdStudioPolicy.apply(base,item(),"groups","7:8",1,options().put("showPrice",false),"square-calm",now)
        assertFalse(AdStudioPolicy.caption(hidden,item(),"groups").contains("4,000"))
        val noDelivery=AdStudioPolicy.apply(base,item(),"groups","7:8",1,options().put("showDelivery",false),"square-calm",now)
        assertEquals("",noDelivery.deliveryAreas);assertFalse(AdStudioPolicy.caption(noDelivery,item(),"groups").contains("Delivery"))
        assertThrows(IllegalArgumentException::class.java) {AdStudioPolicy.validate("groups",options().put("deliveryAreas","Made up area"))}
    }
}
