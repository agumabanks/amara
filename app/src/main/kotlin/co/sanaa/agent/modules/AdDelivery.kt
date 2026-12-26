package co.sanaa.agent.modules

import org.json.JSONObject

/** Public delivery coverage from the authenticated, shop-bound Terminal commerce projection. */
data class AdDelivery(val areas:String,val terms:String,val fingerprint:String) {
    companion object {
        fun fromProfile(profile:JSONObject,scope:String):AdDelivery? {
            if(profile.optString("shop_scope")!=scope)return null
            val delivery=profile.optJSONObject("delivery") ?: return null
            val shop=profile.optJSONObject("shop") ?: return null
            val lat=delivery.optDouble("origin_lat",shop.optDouble("delivery_pickup_latitude"))
            val lng=delivery.optDouble("origin_lng",shop.optDouble("delivery_pickup_longitude"))
            // Reuse the same enabled/verification/radius/rate checks as customer quotations.
            if(!WhatsAppCommerce.quote(profile,lat to lng).optBoolean("eligible"))return null
            val radius=minOf(delivery.optDouble("radius_km",profile.optDouble("radius_max_km",5.0)),profile.optDouble("radius_max_km",5.0))
            if(!radius.isFinite() || radius<=0)return null
            val distance=java.math.BigDecimal.valueOf(radius).stripTrailingZeros().toPlainString()
            val areas="Within $distance km of our pickup point"
            val mode=delivery.optString("pricing_mode")
            val terms=if(mode=="flat") {
                val fee=WhatsAppCommerce.quote(profile,lat to lng).getLong("fee_ugx")
                "${AdPromotion.money(fee)}; final total confirmed at checkout."
            } else "Fee depends on your address; send a location pin for a quote."
            val values=JSONObject().also {row -> listOf("enabled","origin_lat","origin_lng","radius_km","pricing_mode","base_fee","per_km_fee","min_fee","max_fee").forEach {row.put(it,delivery.opt(it) ?: JSONObject.NULL)}}
            val basis=JSONObject().put("scope",scope).put("delivery",values)
                .put("enabled",profile.optInt("seller_delivery_enabled"))
                .put("radius_max",profile.optDouble("radius_max_km",5.0))
                .put("verified",shop.optInt("verification_status"))
                .put("pickup_lat",lat).put("pickup_lng",lng)
            return AdDelivery(areas,terms,co.sanaa.agent.core.ContentHashing.hash(basis.toString()))
        }
    }
}
