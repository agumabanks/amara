package co.sanaa.agent.modules

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AdDeliveryTest {
    private fun profile()=JSONObject().put("shop_scope","7:8").put("seller_delivery_enabled",1).put("radius_max_km",3)
        .put("shop",JSONObject().put("verification_status",1))
        .put("delivery",JSONObject().put("enabled",1).put("origin_lat",.3).put("origin_lng",32.5)
            .put("radius_km",5).put("pricing_mode","flat").put("base_fee",4000).put("min_fee",1000).put("max_fee",8000))
    @Test fun adsUseTerminalCoverageAndChargesWithoutInventingNeighbourhoodsOrFreeDelivery() {
        val delivery=AdDelivery.fromProfile(profile(),"7:8")!!
        assertEquals("Within 3 km of our pickup point",delivery.areas)
        assertTrue(delivery.terms.contains("UGX 4,000"));assertTrue(delivery.terms.contains("checkout"))
        assertFalse(delivery.areas.contains("Kampala"));assertFalse(delivery.terms.contains("free",true))
        val p=profile();p.getJSONObject("delivery").put("pricing_mode","base_per_km").put("per_km_fee",500)
        val variable=AdDelivery.fromProfile(p,"7:8")!!
        assertTrue(variable.terms.contains("location pin"));assertFalse(variable.terms.contains("4,000"))
        assertNotEquals(delivery.fingerprint,variable.fingerprint)
    }
    @Test fun otherShopDisabledUnverifiedInvalidOriginAndMissingRatesNeverBecomeDeliveryPromises() {
        assertNull(AdDelivery.fromProfile(profile(),"7:9"))
        val disabled=profile();disabled.getJSONObject("delivery").put("enabled",0);assertNull(AdDelivery.fromProfile(disabled,"7:8"))
        val unverified=profile();unverified.getJSONObject("shop").put("verification_status",0);assertNull(AdDelivery.fromProfile(unverified,"7:8"))
        val invalid=profile();invalid.getJSONObject("delivery").put("origin_lat",120);assertNull(AdDelivery.fromProfile(invalid,"7:8"))
        assertNull(AdDelivery.fromProfile(JSONObject().put("shop_scope","7:8"),"7:8"))
    }
}
