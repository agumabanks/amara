package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Owner-confirmed terms for one offering. Current catalogue price must match the offer. */
data class AdPromotion(val listingId:String,val originalPrice:Long,val offerPrice:Long,
    val startsOn:String,val endsOn:String) {
    init {
        require(listingId.isNotBlank() && listingId.length<=100)
        require(originalPrice in 2..1_000_000_000_000L && offerPrice in 1 until originalPrice) {"Original price must be higher than the current offer price"}
        val start=LocalDate.parse(startsOn);val end=LocalDate.parse(endsOn)
        require(start.toString()==startsOn && end.toString()==endsOn && !end.isBefore(start)) {"Choose a valid promotion start and end date"}
        require(java.time.temporal.ChronoUnit.DAYS.between(start,end)<=366) {"Promotion dates must be within one year"}
    }
    val savings get()=originalPrice-offerPrice
    // Round down: never advertise a greater percentage than the actual saving.
    val percent get()=BigDecimal(savings).multiply(BigDecimal(100)).divide(BigDecimal(originalPrice),0,RoundingMode.DOWN).toInt()
    fun active(now:Long=System.currentTimeMillis()):Boolean {
        val day=java.time.Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate()
        return !day.isBefore(LocalDate.parse(startsOn)) && !day.isAfter(LocalDate.parse(endsOn))
    }
    fun state(now:Long=System.currentTimeMillis()):String = when {
        active(now) -> "active"
        java.time.Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate().isBefore(LocalDate.parse(startsOn)) -> "scheduled"
        else -> "ended"
    }
    fun dates():String {
        val f=DateTimeFormatter.ofPattern("d MMM yyyy",Locale.ENGLISH)
        return "${LocalDate.parse(startsOn).format(f)} – ${LocalDate.parse(endsOn).format(f)}"
    }
    fun toJson()=JSONObject().put("listingId",listingId).put("originalPrice",originalPrice)
        .put("offerPrice",offerPrice).put("startsOn",startsOn).put("endsOn",endsOn)
    companion object {
        val ZONE:ZoneId=ZoneId.of("Africa/Kampala")
        fun money(amount:Long)="UGX "+String.format(Locale.US,"%,d",amount)
        fun fromJson(row:JSONObject):AdPromotion {
            require(row.keys().asSequence().toSet()==setOf("listingId","originalPrice","offerPrice","startsOn","endsOn")) {"Unknown promotion detail"}
            fun amount(key:String):Long {
                val value=row.get(key)
                require(value is Number && value.toString().matches(Regex("[1-9][0-9]{0,12}"))) {"Use a whole UGX amount"}
                return value.toString().toLong()
            }
            return AdPromotion(row.getString("listingId"),amount("originalPrice"),amount("offerPrice"),row.getString("startsOn"),row.getString("endsOn"))
        }
        fun configured(options:JSONObject,listing:SokoListing,now:Long=System.currentTimeMillis()):AdPromotion? {
            val row=options.optJSONObject("promotions")?.optJSONObject(listing.id) ?: return null
            val terms=fromJson(row)
            require(terms.listingId==listing.id) {"Promotion belongs to a different offering"}
            if(!terms.active(now))return null
            check(listing.priceUgx==terms.offerPrice) {"Promotion price changed in the catalogue; review its discount terms"}
            require(listing.raw.optString("offering_type")!="SERVICE" || listing.raw.optString("pricing_type")=="fixed") {"Discounts need a fixed catalogue price"}
            return terms
        }
    }
}
