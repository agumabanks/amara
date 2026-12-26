package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject
import java.util.Locale

/** Public catalogue facts only. Never infer a seller contact from the device owner's number. */
data class AmaraAdSpec(val headline: String, val price: String, val whatsapp: String?, val brand: String, val gallery: List<String> = emptyList(), val template: String = "editorial", val background: Int = 0, val format: String = "video", val aspect: String = "portrait", val stampWording: String = "", val offeringType: String = "PRODUCT", val motion: AmaraMotionPlan? = null, val catalogueTitle:String="", val youtubeLinkFree:Boolean=false, val attentionHook:String="", val studio:JSONObject?=null, val promotion:AdPromotion?=null, val availability:String="", val deliveryAreas:String="", val deliveryTerms:String="") {
    init { require(!youtubeLinkFree || aspect=="portrait" && motion?.version==AmaraMotionPlan.CONVERSION_VERSION) { "Unsupported link-free YouTube artwork" } }
    fun toJson(): JSONObject = JSONObject().put("version", VERSION).put("offering_type", offeringType).put("headline", headline)
        .put("aspect", aspect).put("background", background).put("format", format).put("gallery", org.json.JSONArray(gallery)).put("template", template).put("price", price).put("whatsapp", whatsapp ?: "").put("brand", brand).also { if(stampWording.isNotBlank()) it.put("stamp_wording", stampWording); motion?.let { plan -> it.put("motion", plan.toJson()) }; if(catalogueTitle.isNotBlank()) it.put("catalogue_title",catalogueTitle); if(youtubeLinkFree) it.put("youtube_link_free",true); if(attentionHook.isNotBlank()) it.put("attention_hook",attentionHook); studio?.let {brief -> it.put("studio",JSONObject(brief.toString()))}; promotion?.let {terms -> it.put("promotion",terms.toJson())}; if(availability.isNotBlank()) it.put("availability",availability); if(deliveryAreas.isNotBlank()) it.put("delivery_areas",deliveryAreas); if(deliveryTerms.isNotBlank()) it.put("delivery_terms",deliveryTerms) }

    companion object {
        const val VERSION = "amara-creative-v19"
        fun phone(raw: String): String? {
            if (!raw.trim().matches(Regex("\\+?[0-9 ()-]+"))) return null
            val digits = raw.filter(Char::isDigit)
            val international = when {
                digits.startsWith("00") -> digits.drop(2)
                digits.length == 10 && digits.startsWith("0") -> "256" + digits.drop(1)
                else -> digits
            }
            return international.takeIf { it.matches(Regex("[1-9][0-9]{7,14}")) }?.let { "+$it" }
        }
        fun price(listing: SokoListing, historicalReplay:Boolean=false): String {
            if (listing.priceUgx <= 0) return "Ask for a quote"
            val amount = String.format(Locale.US, "%,d", listing.priceUgx)
            val service = listing.raw.optString("offering_type") == "SERVICE"
            val prefix = if (service && listing.raw.optString("pricing_type") != "fixed") "From " else ""
            val unit = listing.raw.optString("unit").trim().takeIf { it != "null" && it.length in 1..20 }
            if (historicalReplay) return "${prefix}UGX $amount" + if (!service && unit != null) " / $unit" else ""
            return "${prefix}$amount/=" + if (!service && unit != null) " per $unit" else ""
        }
        fun fromJson(json: JSONObject) = AmaraAdSpec(json.getString("headline"),json.getString("price"),
            phone(json.optString("whatsapp")),json.getString("brand"),
            json.optJSONArray("gallery")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
            json.optString("template","editorial"),json.optInt("background",0),json.optString("format","video"),json.optString("aspect","portrait").also { require(it in setOf("portrait","square")) { "Unsupported creative aspect" } },json.optString("stamp_wording", "").also { require(it.isBlank() || StampPhotoWording.known(it)) { "Unsupported stamp wording" } }, json.optString("offering_type","PRODUCT").also {
                require(it in setOf("PRODUCT","SERVICE")) { "Unsupported offering type" }
            }, json.optJSONObject("motion")?.let(AmaraMotionPlan::fromJson),json.optString("catalogue_title"),json.optBoolean("youtube_link_free",false),json.optString("attention_hook").also { require(it.length<=60 && it.none(Char::isISOControl)) { "Invalid attention hook" } },json.optJSONObject("studio"),json.optJSONObject("promotion")?.let(AdPromotion::fromJson),json.optString("availability"),json.optString("delivery_areas"),json.optString("delivery_terms")).also {
                require(it.availability.length<=80 && it.deliveryAreas.length<=240 && it.deliveryTerms.length<=180 && listOf(it.availability,it.deliveryAreas,it.deliveryTerms).none {text -> text.any(Char::isISOControl)}) {"Invalid public delivery or stock text"}
                require(it.motion == null || it.format == "video" && it.aspect == "portrait") { "Motion needs a portrait video" }
            }
        fun from(listing: SokoListing, publicWhatsApp: String = "", businessName: String = "Sanaa Media", headline: String? = null, historicalReplay:Boolean=false, artworkTemplate:String?=null): AmaraAdSpec {
            val title = listing.title.replace(Regex("\\s+"), " ").trim()
            // Explicit native artwork measures the catalogue identity. Keep the
            // strict short-headline planner for ordinary planning and historical replay.
            val nativeArtwork = artworkTemplate != null && (artworkTemplate in AdTemplateRegistry.ids("groups") ||
                artworkTemplate in AdTemplateRegistry.ids("tiktok"))
            val short = if(artworkTemplate?.let(AdTemplateRegistry::isSanaa)==true || nativeArtwork && !historicalReplay) {
                require(!historicalReplay && title.length in 3..240 && title.none(Char::isISOControl)) {
                    "Add a clear catalogue name before previewing this design"
                }
                title
            } else headline?.let { AdHeadline.validated(title, it) } ?: if(historicalReplay) AdHeadline.historicalFallback(title) else AdHeadline.fallback(title)
            val contact = phone(publicWhatsApp) ?: phone(listing.raw.optString("whatsapp_number"))
            val images = buildList {
                listing.imageUrl?.let(::add)
                listing.raw.optJSONArray("gallery_urls")?.let { rows ->
                    for (i in 0 until rows.length()) add(rows.optString(i))
                }
            }.map(String::trim).filter { url -> runCatching { java.net.URI(url).let {
                it.scheme in setOf("http", "https") && !it.host.isNullOrBlank() && it.userInfo == null
            } }.getOrDefault(false) }.distinct().take(12)
            val styles = listOf("editorial", "showcase", "poster")
            val template = styles[Math.floorMod(listing.id.hashCode(), styles.size)]
            val shop = listing.raw.optString("shop_name").trim().takeIf { it.isNotBlank() && it != "null" } ?: businessName
            val format = if(images.size > 1 || listing.raw.optString("offering_type")=="SERVICE") "video" else "photo"
            return AmaraAdSpec(short, price(listing,historicalReplay), contact, shop.replace(Regex("\\s+"), " ").trim().take(60), images, template, Math.floorMod((listing.id+title).hashCode(),3), format, stampWording=StampPhotoWording.expected(title).orEmpty(), offeringType=if(listing.raw.optString("offering_type")=="SERVICE") "SERVICE" else "PRODUCT",catalogueTitle=if(historicalReplay) "" else title, attentionHook=if(historicalReplay) "" else AttentionAdCopy.hook(listing,listing.id.hashCode()))
        }
    }
}
