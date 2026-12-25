package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONArray
import org.json.JSONObject

/** Owner choices for NEW creatives. Publication payloads retain their original brief. */
object AdStudioPolicy {
    internal const val PHOTO_STAGE = "photo_stage_v1"
    internal const val PORTRAIT_ART = "portrait_art_v3"
    internal const val PORTRAIT_ART_REVISION = "portrait_art_revision"
    val channels=linkedMapOf("groups" to "WhatsApp groups","status" to "WhatsApp Status","tiktok" to "TikTok","youtube" to "YouTube Shorts")
    val portraitTemplates=listOf("editorial","showcase","poster","gallery","typography")
    fun templates(channel:String)=AdTemplateRegistry.ids(channel)
    val optionalFields=listOf("showPrice","showPhone","showLink","showDescription","showHook","showLocation","showAvailability","showDelivery")
    fun defaults(channel:String)=JSONObject().put("enabled",true).put("templates",JSONArray(if(channel=="groups")SquareAdRotation.DESIGNS else portraitTemplates))
        .put("theme","automatic").put("mediaFormat","automatic").put("promotions",JSONObject())
        .also { row -> optionalFields.forEach { row.put(it,true) } }
    fun validate(channel:String,input:JSONObject):JSONObject {
        require(channel in channels) {"Unknown ad channel"}
        require(input.keys().asSequence().all {it in optionalFields+listOf("enabled","templates","theme","mediaFormat","promotions")}) {"Unknown ad option"}
        val result=defaults(channel)
        (optionalFields+"enabled").forEach {key ->
            if(input.has(key)) {require(input.get(key) is Boolean) {"Invalid $key"};result.put(key,input.getBoolean(key))}
        }
        if(input.has("templates")) {
            val a=input.getJSONArray("templates");require(a.length()<=templates(channel).size)
            val selected=(0 until a.length()).map {a.getString(it)}
            require(selected.distinct().size==selected.size && selected.all {it in templates(channel)}) {"Unknown or duplicate template"}
            result.put("templates",JSONArray(selected))
        }
        require(!result.getBoolean("enabled") || result.getJSONArray("templates").length()>0) {"Enable at least one template or pause this channel"}
        val theme=input.optString("theme","automatic");require(theme in setOf("automatic","light","dark"));result.put("theme",theme)
        val format=input.optString("mediaFormat","automatic")
        require(format=="automatic" || channel=="status" && format in setOf("photo","video")) {"Choose a supported media format"}
        result.put("mediaFormat",format)
        val promotions=if(input.has("promotions"))input.getJSONObject("promotions") else JSONObject()
        require(promotions.length()<=128) {"Keep at most 128 promotion products per channel"}
        val checked=JSONObject()
        promotions.keys().forEach {id ->
            val terms=AdPromotion.fromJson(promotions.getJSONObject(id));require(terms.listingId==id) {"Promotion product does not match"}
            checked.put(id,terms.toJson())
        }
        result.put("promotions",checked)
        require(result.getBoolean("showPhone") || result.getBoolean("showLink")) {"Keep a phone or shopping link so customers can respond"}
        return result
    }
    fun visible(ad:AmaraAdSpec,key:String)=ad.studio?.optBoolean(key,true) ?: true
    internal fun finishArtwork(ad: AmaraAdSpec, channel: String): AmaraAdSpec {
        if (channel !in setOf("status", "tiktok", "youtube")) return ad
        val artwork = productLed(ad)
        val frame = artwork.aspect == "portrait" &&
            artwork.template in portraitTemplates + listOf("offer-ribbon", "offer-spotlight")
        if (!frame) return artwork
        val metadata = artwork.studio?.let { JSONObject(it.toString()) } ?: JSONObject()
        if (artwork.template in AdTemplateRegistry.heroPortraits) {
            metadata.put(PORTRAIT_ART_REVISION, AdTemplateRegistry.HERO_PORTRAIT_REVISION)
        }
        return artwork.copy(studio = metadata.put(PHOTO_STAGE, artwork.offeringType != "SERVICE" && artwork.motion?.direction != "kinetic")
            .put(PORTRAIT_ART, true))
    }

    internal fun productLed(ad: AmaraAdSpec): AmaraAdSpec {
        val attention = ad.attentionHook.takeUnless(AttentionAdCopy::isGenericHook).orEmpty()
        val motion = ad.motion?.let {
            if (AttentionAdCopy.isGenericHook(it.hook)) it.copy(hook = ad.headline) else it
        }
        return ad.copy(attentionHook = attention, motion = motion)
    }

    internal fun removeGenericOpening(caption: String): String {
        val opening = caption.substringBefore('\n')
        return if (AttentionAdCopy.isGenericHook(opening)) caption.removePrefix(opening).trimStart() else caption
    }

    private val money=Regex("(?i)(?:from\\s+)?(?:(?:UGX|USH|UShs?|USD|KES|TZS|EUR|GBP|[$€£])\\s*[0-9][0-9, .]*(?:/\\s*(?:[A-Za-z]+|=))?|[0-9][0-9, .]*\\s*/=(?:\\s+per\\s+[A-Za-z]+)?)")
    fun withoutPrices(text:String)=text.replace(money,"").replace(Regex("[ \\t]{2,}")," ").trim().trim('—','-',' ')
    // A changed identity, photograph, unit or description requires a new creative.
    // Persist only the digest. A hidden description has no bearing on the edit.
    internal fun productSnapshot(listing: SokoListing, options: JSONObject): String {
        val fields = JSONArray().put(listing.id).put(listing.title).put(listing.imageUrl.orEmpty())
            .put(listing.raw.optString("offering_type")).put(listing.raw.optString("shop_name"))
            .put(listing.raw.optJSONArray("gallery_urls") ?: JSONArray())
        if (options.optString(ProductAdTemplate.ART_KEY)==ProductAdTemplate.REVISION) {
            fields.put(JSONArray(StudioCatalogue.gallery(listing))).put(JSONArray(StudioCatalogue.details(listing,options)))
        }
        // The caption can include a precise quantity. A change from eight to one
        // must invalidate that claim even though the item is still in stock.
        if (options.optBoolean("showAvailability", true)) fields.put(listing.stock ?: JSONObject.NULL)
        if (options.optBoolean("showPrice", true)) fields.put(AmaraAdSpec.price(listing))
        if (options.optBoolean("showPhone", true)) fields.put(listing.raw.optString("whatsapp_number"))
        if (options.optBoolean("showDescription", true)) fields.put(OfferingEvidence.fact(listing,90))
        return java.security.MessageDigest.getInstance("SHA-256").digest(fields.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
    /** Bind the visible fields too. A listing digest alone cannot detect an
     * accidentally swapped gallery, caption or contact in the queued artwork. */
    private fun artworkDigest(ad:AmaraAdSpec):String {
        val options=requireNotNull(ad.studio)
        val fields=JSONArray().put(ad.template).put(ad.headline).put(ad.catalogueTitle)
            .put(ad.offeringType).put(ad.brand).put(ad.price).put(ad.whatsapp.orEmpty())
            .put(JSONArray(ad.gallery)).put(ad.aspect).put(ad.format).put(ad.youtubeLinkFree)
            .put(options.optString("channel")).put(options.optString("product_fact"))
        if (ProductAdTemplate.fullGallery(ad)) fields.put(options.optJSONArray(StudioCatalogue.DETAILS) ?: JSONArray())
        if (ProductAdTemplate.focus(ad)) fields.put(ProductAdTemplate.FOCUS_REVISION)
        options.optJSONObject(SeasonalDeal.KEY)?.let { fields.put(it) }
        optionalFields.forEach { fields.put(options.optBoolean(it,true)) }
        return java.security.MessageDigest.getInstance("SHA-256").digest(fields.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    internal fun artworkMatches(ad:JSONObject, imageUrl:String):Boolean = runCatching {
        val spec=AmaraAdSpec.fromJson(ad)
        val options=requireNotNull(spec.studio)
        (imageUrl.isBlank() || imageUrl==spec.gallery.firstOrNull()) &&
            options.getString("product_artwork")==artworkDigest(spec)
    }.getOrDefault(false)

    fun apply(ad:AmaraAdSpec,listing:SokoListing,channel:String,scope:String,revision:Long,options:JSONObject,template:String,now:Long=System.currentTimeMillis()):AmaraAdSpec {
        require(scope.matches(Regex("[1-9][0-9]*:[1-9][0-9]*")) && revision>=0)
        val row=validate(channel,options)
        check(row.getBoolean("enabled")) {"Ad Studio has paused ${channels[channel]}"}
        require(template in (0 until row.getJSONArray("templates").length()).map {row.getJSONArray("templates").getString(it)})
        val phone=ad.whatsapp.takeIf {row.getBoolean("showPhone")}
        require(row.getBoolean("showLink") || phone!=null) {"This offering has no public phone; keep its shopping link enabled"}
        fun clean(value:String)=if(row.getBoolean("showPrice"))value else withoutPrices(value)
        val brief=ad.motion?.let {m -> m.copy(direction=if(template=="typography" && ad.offeringType=="SERVICE")"kinetic" else m.direction,
            hook=clean(m.hook).ifBlank {ad.headline},
            detail=if(!row.getBoolean("showDescription") || !row.getBoolean("showPrice") && m.detailSource=="price")
                "Ask us about this offering." else clean(m.detail).ifBlank {"Ask us about this offering."},
            question=clean(m.question).ifBlank {"How may we help?"},
            detailSource=if(!row.getBoolean("showPrice") && m.detailSource=="price")"description" else m.detailSource,
            design=when(template){"showcase"->"spotlight";"poster"->"split";"gallery"->"gallery";"typography"->"typography";else->"orbit"}) }
        val metadata=JSONObject(row.toString()).put("scope",scope).put("channel",channel).put("revision",revision)
        if (ProductAdTemplate.fromId(template) != null) {
            metadata.put(ProductAdTemplate.ART_KEY, ProductAdTemplate.REVISION).put("product_listing_id", listing.id)
            if (template == ProductAdTemplate.KINETIC.id)
                metadata.put(ProductAdTemplate.FOCUS_KEY, ProductAdTemplate.FOCUS_REVISION)
            metadata.put("product_snapshot", productSnapshot(listing, metadata))
            metadata.put(StudioCatalogue.DETAILS,JSONArray(StudioCatalogue.details(listing,row)))
            if (row.getBoolean("showDescription")) metadata.put("product_fact", clean(OfferingEvidence.fact(listing,90)))
            require(listing.title.trim().length <= 240) { "Shorten this catalogue name before preparing the artwork." }
            require(ad.price == AmaraAdSpec.price(listing)) { "Catalogue price changed. Refresh this creative." }
        }
        if (AdTemplateRegistry.isSanaa(template)) {
            metadata.put("sanaa_art_revision", AdTemplateRegistry.SANAA_REVISION)
            metadata.put("sanaa_fact", if (row.getBoolean("showDescription")) clean(OfferingEvidence.fact(listing, 90)) else "")
            val body=AudienceAdCopy.catalogueBody(listing.description)
            val name=when {
                Regex("(?i)\\bgoggles\\b").containsMatchIn(listing.title) && !listing.title.contains("swim",true) &&
                    body.contains("swim",true) -> listing.title.replace(Regex("(?i)\\bgoggles\\b"),"Swimming Goggles")
                listing.title.contains("pugs",true) && Regex("(?i)pugs\\s*\\+\\s*hugs").containsMatchIn(body) -> "Pugs + Hugs."
                else -> listing.title
            }
            metadata.put("sanaa_catalogue_headline",clean(name))
        }
        // A bound creative carries only this product's terms, never the whole campaign.
        metadata.remove("promotions")
        val promotion=AdPromotion.configured(row,listing,now)
        val seasonal=if(promotion==null && row.getBoolean("showPrice"))
            SeasonalDeal.current(listing,template,now) else null
        seasonal?.let { metadata.put(SeasonalDeal.KEY,it.json()) }
        val format=if(channel=="status" && row.getString("mediaFormat")!="automatic")row.getString("mediaFormat") else ad.format
        val headline = if (ProductAdTemplate.fromId(template) != null)
            listing.title.replace(Regex("\\s+"), " ").trim().take(240) else ad.headline
        val full=ProductAdTemplate.fromId(template)?.let { promotion==null || it.originalRelease } == true
        if(full) {
            val source=AmaraAdSpec.from(listing,artworkTemplate=template)
            require(ad.gallery==source.gallery && ad.offeringType==source.offeringType &&
                ad.catalogueTitle==source.catalogueTitle) { "Catalogue identity changed. Refresh this creative." }
        }
        return ad.copy(gallery=if(full) StudioCatalogue.gallery(listing) else ad.gallery,
            headline=clean(headline).ifBlank {clean(listing.title).take(80)},
            price=seasonal?.price ?: (if(row.getBoolean("showPrice"))ad.price else ""),whatsapp=phone,
            attentionHook=if(row.getBoolean("showHook")) {
                if(AdTemplateRegistry.isSanaa(template)) SanaaPhotoEvidence.campaignHeadline(ad.copy(template=template,studio=metadata))
                    .replace(Regex("\\s+")," ").let(::clean).takeIf {it.length<=60 && !it.equals(listing.title,true)}.orEmpty()
                else clean(ad.attentionHook)
            } else "",
            template=template,background=when(row.getString("theme")){"dark"->1;"light"->0;else->ad.background},
            motion=if(format=="photo")null else brief,format=format,studio=metadata,
            promotion=promotion,
            availability=if(row.getBoolean("showAvailability")) when {
                listing.stock!=null && listing.stock>0 -> "${listing.stock} available"
                else -> "Ask about availability"
            } else "",
            deliveryAreas=if(row.getBoolean("showDelivery"))ad.deliveryAreas else "",
            deliveryTerms=if(row.getBoolean("showDelivery")) {
                if(row.getBoolean("showPrice"))ad.deliveryTerms else ad.deliveryTerms.takeIf(String::isNotBlank)?.let {"Fee confirmed at checkout."}.orEmpty()
            } else "")
            .also { artwork ->
                require(artwork.headline.isNotBlank() && artwork.brand.isNotBlank()) {"Business and offering names are required"}
                if (ProductAdTemplate.studio(artwork)) {
                    val final=if(channel=="youtube") co.sanaa.agent.core.shorts.YouTubeLinkPolicy.artwork(artwork) else artwork
                    metadata.put("product_artwork",artworkDigest(final))
                }
            }
    }
    fun caption(ad:AmaraAdSpec,listing:SokoListing,channel:String):String = buildString {
        val deal=SeasonalDeal.bound(ad.studio,ad.template)
        if(deal!=null) appendLine(deal.label)
        else if(visible(ad,"showHook"))ad.attentionHook.takeIf(String::isNotBlank)?.let {appendLine(it);appendLine()}
        val story = BuyerStory.bound(ad)
        appendLine((story?.displayTitle(listing.title) ?: listing.title).let {if(visible(ad,"showPrice"))it else withoutPrices(it)}.take(100))
        if(visible(ad,"showPrice")) {
            if(deal!=null) {
                appendLine("Was ${deal.previous} · Now ${deal.price}")
                appendLine("Ends ${deal.expiry}")
            } else if(ad.promotion!=null) {
                appendLine("Was ${AdPromotion.money(ad.promotion.originalPrice)} · Now ${ad.price}")
                appendLine("Save ${AdPromotion.money(ad.promotion.savings)}"+if(ad.promotion.percent>0)" (${ad.promotion.percent}% off)" else "")
            } else appendLine(ad.price)
        }
        ad.promotion?.let {appendLine("Promotion: ${it.dates()} (Kampala time)")}
        ad.availability.takeIf(String::isNotBlank)?.let {appendLine(it)}
        if(story != BuyerStory.RECEIPTS && visible(ad,"showDescription"))OfferingEvidence.fact(listing,90).let {
            if(visible(ad,"showPrice"))it else withoutPrices(it)
        }.takeIf(String::isNotBlank)?.let {appendLine(it)}
        appendLine();appendLine(ad.brand)
        if(visible(ad,"showDelivery")) {
            ad.deliveryAreas.takeIf(String::isNotBlank)?.let {appendLine("Delivery areas: $it")}
            ad.deliveryTerms.takeIf(String::isNotBlank)?.let {appendLine("Delivery: $it")}
        }
        if (story == BuyerStory.RECEIPTS) appendLine("Confirm the page count before ordering.")
        if (story == BuyerStory.PHONE) appendLine("Catalogue image. Ask for photos of the actual unit.")
        appendLine((story?.responsePrompt(listing.title) ?: AttentionAdCopy.question(listing)).let {if(visible(ad,"showPrice"))it else withoutPrices(it)})
        ad.whatsapp?.let {appendLine("WhatsApp: $it")}
        if(visible(ad,"showLink"))TikTokProductContent.shoppingUrl(listing)?.let {appendLine(it)}
        // Do not reintroduce disputed pack sizes or hidden prices through a title hashtag.
        val tags = if (story == null) ad else {
            val name = story.displayTitle(listing.title)
            ad.copy(headline = if (visible(ad, "showPrice")) name else withoutPrices(name))
        }
        if(channel !in setOf("groups","status"))append(TikTokProductContent.hashtags(tags,
            if(visible(ad,"showLocation"))listing.raw.optString("shop_address") else "").joinToString(" "))
    }.trim()
}
