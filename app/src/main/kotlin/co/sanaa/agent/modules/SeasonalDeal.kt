package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Bound only to new Studio artwork. Campaign time is Unix seconds, end exclusive. */
internal data class SeasonalDeal(
    val id:String, val title:String, val start:Long, val end:Long,
    val original:Long, val offer:Long, val from:Boolean, val design:String
) {
    val price get()=(if(from)"From " else "")+AdPromotion.money(offer)
    val previous get()=(if(from)"From " else "")+AdPromotion.money(original)
    val christmas get()=design in setOf("holly","ribbon")
    val label get()=if(christmas)"Christmas deal" else "Seasonal deal"
    val expiry get()=Instant.ofEpochSecond(end).atZone(zone).format(
        java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm",Locale.ENGLISH))+" EAT"
    fun json()=JSONObject().put("listing_id",id).put("campaign_title",title).put("active",true)
        .put("starts_at",start).put("ends_at",end).put("original_ugx",original)
        .put("price_ugx",offer).put("from",from).put("design",design)

    companion object {
        const val KEY="seasonal_v1"
        private val zone=ZoneId.of("Africa/Kampala")
        private val festive=Regex("(?i)\\b(christmas|xmas|x-mas|festive)\\b")
        private fun parse(row:JSONObject,template:String,now:Long):SeasonalDeal {
            fun number(k:String):Long {
                val n=row.get(k)
                require(n is Long || n is Int)
                return n.toString().toLong()
            }
            val id=row.getString("listing_id")
            val title=row.getString("campaign_title").trim()
            val start=number("starts_at")
            val end=number("ends_at")
            val original=number("original_ugx")
            val price=number("price_ugx")
            require(row.get("active")==true && title.length in 1..160 && title.none(Char::isISOControl))
            require(id.matches(Regex("(service:)?[1-9][0-9]*")) && start>0 && end<=253402300799L &&
                now/1000 in start until end && original in 2..1_000_000_000_000L && price in 1 until original)
            val december=Instant.ofEpochMilli(now).atZone(zone).monthValue==12
            val design=if(!december || !festive.containsMatchIn(title)) "seasonal"
                else if((id+template).hashCode() and 1 == 0)"holly" else "ribbon"
            return SeasonalDeal(id,title,start,end,original,price,row.get("from") as Boolean,design)
        }
        fun current(listing:SokoListing,template:String,now:Long):SeasonalDeal? {
            val row=listing.raw.optJSONObject("seasonal_deal") ?: return null
            return runCatching {parse(row,template,now)}.getOrNull()?.takeIf {
                it.id==listing.id && (if(listing.raw.optString("offering_type")=="SERVICE")
                    it.id.startsWith("service:") && it.from else !it.id.startsWith("service:") && (listing.stock ?: 0)>0)
            }
        }
        fun bound(studio:JSONObject?,template:String,now:Long=System.currentTimeMillis()):SeasonalDeal? {
            if(studio==null || !studio.has(KEY))return null
            val row=studio.getJSONObject(KEY)
            val deal=parse(row,template,now)
            require(row.getString("design")==deal.design && studio.getBoolean("showPrice"))
            return deal
        }
        fun matches(ad:JSONObject,listing:SokoListing,now:Long=System.currentTimeMillis()):Boolean = runCatching {
            val template=ad.getString("template")
            val deal=requireNotNull(bound(ad.optJSONObject("studio"),template,now))
            deal==current(listing,template,now) && ad.getString("price")==deal.price && ad.isNull("promotion")
        }.getOrDefault(false)
    }
}
