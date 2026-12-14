package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import java.net.URI

/** One catalogue row supplies all public content. Never reuse a free-standing caption. */
data class TikTokProductContent(val imageUrl: String, val shoppingUrl: String, val caption: String, val fingerprint: String, val ad: AmaraAdSpec) {
    /** Keep the original catalogue binding when studio artwork and copy are applied. */
    fun withStudio(studioAd: AmaraAdSpec, studioCaption: String): TikTokProductContent =
        if (studioAd.studio == null) this else copy(ad = studioAd, caption = studioCaption,
            fingerprint = co.sanaa.agent.core.ContentHashing.hash(fingerprint + studioAd.toJson().toString() + studioCaption))

    /** Recompute the feed's binding before reusing its saved creative for a Story. */
    fun matchingBound(payload: org.json.JSONObject): TikTokProductContent? {
        val saved = payload.optJSONObject("ad")
        val candidate = if (saved?.optJSONObject("studio") != null) {
            val caption = payload.optString("caption")
            if (caption.isBlank()) return null
            withStudio(AmaraAdSpec.fromJson(saved), caption)
        } else this
        return candidate.takeIf { it.fingerprint == payload.optString("product_fingerprint") }
    }

    companion object {
        // Product artwork can display the full title instead of the short headline
        // used to compute the catalogue fingerprint before Studio styling.
        internal fun sourceHeadline(payload: org.json.JSONObject): String? =
            payload.optString("catalogue_headline").takeIf(String::isNotBlank)
                ?: payload.optJSONObject("ad")?.optString("headline")?.takeIf(String::isNotBlank)

        fun hashtags(ad: AmaraAdSpec,address:String):List<String> {
            fun tag(value:String)=value.split(Regex("[^\\p{L}\\p{N}]+"))
                .filter { it.isNotBlank() }.joinToString("") { it.replaceFirstChar(Char::titlecase) }.take(40)
            return (listOf("#soko24")+listOf(ad.headline,ad.brand).map(::tag).filter { it.isNotBlank() }.map { "#$it" }+
                ShopLocationHashtags.fromAddress(address).take(2)).distinctBy { it.lowercase() }.take(5)
        }
        private data class EligibleContent(val title: String, val media: String, val slug: String)
        /** Catalogue eligibility must not generate copy or hash every candidate's description. */
        fun isEligible(listing: SokoListing): Boolean = eligibleContent(listing) != null

        /** Unknown stock is normal for services. Never offer an explicitly exhausted item. */
        fun isPromotable(listing: SokoListing): Boolean =
            (listing.stock == null || listing.stock > 0) && isEligible(listing)

        /** Explain catalogue exclusions without logging seller/customer text or image URLs. */
        fun eligibilitySummary(listings: List<SokoListing>): org.json.JSONObject {
            val rows=listings.distinctBy { it.id }
            return org.json.JSONObject().also { result ->
                for(type in listOf("PRODUCT","SERVICE")) {
                    val group=rows.filter { (if(it.raw.optString("offering_type")=="SERVICE") "SERVICE" else "PRODUCT")==type }
                    result.put(type.lowercase(),org.json.JSONObject()
                        .put("total",group.size)
                        .put("out_of_stock",group.count { it.stock==0 })
                        .put("missing_image",group.count { it.stock!=0 && it.imageUrl.isNullOrBlank() })
                        .put("eligible",group.count { it.stock!=0 && isEligible(it) })
                        .put("invalid_media_or_route",group.count { it.stock!=0 && !it.imageUrl.isNullOrBlank() && !isEligible(it) }))
                }
            }
        }

        fun shoppingUrl(listing: SokoListing): String? {
            val content = eligibleContent(listing) ?: return null
            val route = if (listing.raw.optString("offering_type") == "SERVICE") "service" else "product"
            return "https://soko24.co/$route/${content.slug}"
        }

        private fun eligibleContent(listing: SokoListing): EligibleContent? {
            val title = listing.title.replace(Regex("\\s+"), " ").trim()
            val media = listing.imageUrl?.trim()?.takeIf { url ->
                runCatching { URI(url).let { it.scheme in setOf("https", "http") && !it.host.isNullOrBlank() && it.userInfo == null } }.getOrDefault(false)
            } ?: return null
            // Soko's web route is /product/{slug}; IDs and generic shop URLs are not substitutes.
            val slug = listing.raw.optString("slug").trim()
            if (listing.id.isBlank() || title.isBlank() || title.length > 300 ||
                slug.isBlank() || slug == "null" || !slug.matches(Regex("[A-Za-z0-9_-]+"))) return null
            return EligibleContent(title, media, slug)
        }

        fun from(listing: SokoListing, publicWhatsApp: String = "", businessName: String = "Sanaa Media", headline: String? = null, creativeVariant: Int? = null,
            motionVersion: String = AmaraMotionPlan.CONVERSION_VERSION): TikTokProductContent? {
            val (title, media) = eligibleContent(listing) ?: return null
            val isService = listing.raw.optString("offering_type") == "SERVICE"
            val shopping = shoppingUrl(listing) ?: return null
            // Factual copy avoids a generated description inventing a different product or offer.
            val basic = AmaraAdSpec.from(listing, publicWhatsApp, businessName, headline,
                historicalReplay=motionVersion!=AmaraMotionPlan.CONVERSION_VERSION)
            val ad = if (creativeVariant == null) basic else AmaraCreativeDirector.forChannel(basic, listing, AmaraCreativeDirector.Channel.TIKTOK, creativeVariant, motionVersion)
            val freshMotion = ad.motion?.takeIf { it.version != AmaraMotionPlan.LEGACY_VERSION }
            val angle = if (freshMotion != null) AudienceAdCopy.Angle(freshMotion.hook, freshMotion.question)
                else if (creativeVariant != null && ad.stampWording.isNotBlank())
                AudienceAdCopy.Angle("Marking paperwork as ${ad.stampWording}?", "Would you like us to confirm availability?")
                else AudienceAdCopy.angle(listing, listing.id.hashCode())
            val caption = buildString {
                if(motionVersion==AmaraMotionPlan.CONVERSION_VERSION) {
                    append(angle.opening)
                    append("\n\n$title — ${ad.price}")
                } else {
                    append(title)
                    append(" — ${ad.price}\n\n${angle.opening}")
                }
                (if (freshMotion == null) AudienceAdCopy.fact(listing) else
                    freshMotion.detail.takeIf { freshMotion.detailSource == "description" }.orEmpty())
                    .takeIf { it.isNotBlank() }?.let { append("\n$it") }
                append("\n\n${angle.question}")
                ad.whatsapp?.let { append("\nWhatsApp: $it") }
                append("\n${if (isService) "Book" else "Product details"}: $shopping\n\n")
                append(hashtags(ad,listing.raw.optString("shop_address")).joinToString(" "))
            }
            val fingerprint = co.sanaa.agent.actions.BoundTikTokMedia.sha256(
                listOf(listing.id, title, listing.description, media, shopping, caption, ad.toJson().toString()).joinToString("\u0000").toByteArray())
            return TikTokProductContent(media, shopping, caption, fingerprint, ad)
        }
    }
}
