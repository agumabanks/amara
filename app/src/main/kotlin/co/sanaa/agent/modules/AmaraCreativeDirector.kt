package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject

/** Durable creative brief. The visual renderer cannot invent product facts. */
data class AmaraMotionPlan(val direction: String, val hook: String, val detail: String,
    val question: String, val detailSource: String, val version: String = CONVERSION_VERSION,
    val design: String = "orbit", val placement: String = "tiktok", val selectionReason: String = "") {
    fun toJson() = JSONObject().put("version", version).put("direction", direction)
        .put("hook", hook).put("detail", detail).put("question", question).put("detail_source", detailSource).also {
            if(version in CAMPAIGN_VERSIONS) it.put("design",design).put("placement",placement).put("selection_reason",selectionReason)
        }
    companion object {
        const val CONVERSION_VERSION = "amara-motion-v12"
        const val REFERENCE_VERSION = "amara-motion-v11"
        const val SEPTEMBER_CONVERSION_VERSION = "amara-motion-v10"
        const val PREVIOUS_CONVERSION_VERSION = "amara-motion-v9"
        const val VERSION = "amara-motion-v8"
        const val OFFERING_VERSION = "amara-motion-v7"
        const val CAMPAIGN_VERSION = "amara-motion-v6"
        val CAMPAIGN_VERSIONS = setOf(CONVERSION_VERSION, REFERENCE_VERSION, SEPTEMBER_CONVERSION_VERSION, PREVIOUS_CONVERSION_VERSION, VERSION, OFFERING_VERSION, CAMPAIGN_VERSION)
        const val BRANDED_VERSION = "amara-motion-v5"
        const val POLISHED_VERSION = "amara-motion-v4"
        const val EDITORIAL_VERSION = "amara-motion-v3"
        const val PREVIOUS_VERSION = "amara-motion-v2"
        const val LEGACY_VERSION = "amara-motion-v1"
        val DIRECTIONS = setOf("kinetic", "photo-reveal", "editorial-cuts", "detail-focus")
        fun fromJson(json: JSONObject): AmaraMotionPlan {
            require(json.getString("version") in setOf(CONVERSION_VERSION, REFERENCE_VERSION, SEPTEMBER_CONVERSION_VERSION, PREVIOUS_CONVERSION_VERSION, VERSION, OFFERING_VERSION, CAMPAIGN_VERSION, BRANDED_VERSION, POLISHED_VERSION, EDITORIAL_VERSION, PREVIOUS_VERSION, LEGACY_VERSION)) { "Unsupported motion brief" }
            fun text(key: String, limit: Int): String = json.getString(key).also {
                require(it.isNotBlank() && it.length <= limit && it.none(Char::isISOControl)) { "Invalid motion $key" }
            }
            return AmaraMotionPlan(text("direction", 30).also { require(it in DIRECTIONS) },
                text("hook", 80), text("detail", 90), text("question", 90),
                text("detail_source", 20).also { require(it in setOf("description", "price")) }, json.getString("version"),
                if(json.getString("version") in CAMPAIGN_VERSIONS) text("design",30).also{require(it in AmaraDesignSelection.DESIGNS ||
                    json.getString("version")==CONVERSION_VERSION && it in setOf("liquid-glass","depth-3d","kinetic-focus"))} else "orbit",
                if(json.getString("version") in CAMPAIGN_VERSIONS) text("placement",30).also{require(it in AmaraDesignSelection.PLACEMENTS)} else "tiktok",
                if(json.getString("version") in CAMPAIGN_VERSIONS) json.optString("selection_reason").also{require(it.length<=160 && it.none(Char::isISOControl))} else "")
        }
    }
}

/** One reading task per beat: situation, offering, evidence, then a useful next step.
 * Campaign identity varies the treatment without changing price, scope or contact. */
object AmaraCreativeDirector {
    enum class Channel { WHATSAPP_GROUP, X_POST, TIKTOK, STATUS, REEL, TIKTOK_STORY }
    fun forChannel(ad: AmaraAdSpec, listing: SokoListing, channel: Channel, variant: Int,
        motionVersion: String = AmaraMotionPlan.CONVERSION_VERSION): AmaraAdSpec {
        if (channel == Channel.WHATSAPP_GROUP) {
            val current = motionVersion == AmaraMotionPlan.CONVERSION_VERSION
            val index = if (current) Math.floorDiv(variant, 2) else variant
            val design = if (current && variant.mod(2) == 1) ProductAdTemplate.pick(listing, "groups", index)
                else SquareAdRotation.DESIGNS[Math.floorMod(index, SquareAdRotation.DESIGNS.size)]
            return ad.copy(format="photo",aspect="square",motion=null,
                template=design,
                background=Math.floorMod(Math.floorDiv(index,SquareAdRotation.DESIGNS.size),2))
        }
        if (channel == Channel.X_POST)
            return ad.copy(format = "photo", aspect = "square", motion = null)
        require(motionVersion in setOf(AmaraMotionPlan.CONVERSION_VERSION, AmaraMotionPlan.REFERENCE_VERSION, AmaraMotionPlan.SEPTEMBER_CONVERSION_VERSION, AmaraMotionPlan.PREVIOUS_CONVERSION_VERSION, AmaraMotionPlan.VERSION, AmaraMotionPlan.OFFERING_VERSION, AmaraMotionPlan.CAMPAIGN_VERSION, AmaraMotionPlan.BRANDED_VERSION, AmaraMotionPlan.POLISHED_VERSION, AmaraMotionPlan.EDITORIAL_VERSION, AmaraMotionPlan.PREVIOUS_VERSION, AmaraMotionPlan.LEGACY_VERSION))
        val legacy = motionVersion == AmaraMotionPlan.LEGACY_VERSION
        val editorial = motionVersion in setOf(AmaraMotionPlan.CONVERSION_VERSION, AmaraMotionPlan.REFERENCE_VERSION, AmaraMotionPlan.SEPTEMBER_CONVERSION_VERSION, AmaraMotionPlan.PREVIOUS_CONVERSION_VERSION, AmaraMotionPlan.VERSION, AmaraMotionPlan.OFFERING_VERSION, AmaraMotionPlan.CAMPAIGN_VERSION, AmaraMotionPlan.BRANDED_VERSION, AmaraMotionPlan.POLISHED_VERSION, AmaraMotionPlan.EDITORIAL_VERSION)
        val service = ad.offeringType == "SERVICE"
        val directions = listOf("kinetic", "photo-reveal", "editorial-cuts", "detail-focus")
        val offeringAware=motionVersion in setOf(AmaraMotionPlan.CONVERSION_VERSION, AmaraMotionPlan.REFERENCE_VERSION, AmaraMotionPlan.SEPTEMBER_CONVERSION_VERSION, AmaraMotionPlan.PREVIOUS_CONVERSION_VERSION, AmaraMotionPlan.VERSION,AmaraMotionPlan.OFFERING_VERSION)
        val direction = if(motionVersion in setOf(AmaraMotionPlan.CONVERSION_VERSION, AmaraMotionPlan.REFERENCE_VERSION, AmaraMotionPlan.SEPTEMBER_CONVERSION_VERSION,AmaraMotionPlan.PREVIOUS_CONVERSION_VERSION)) {
            if(CatalogueVisualReview.conflict(listing.title,ad.gallery)) "kinetic"
            else if(!service) OfferingVisualEvidence.choose(ad,listing).direction
            else if(ad.gallery.size>1) "editorial-cuts" else "photo-reveal"
        } else if(offeringAware) OfferingVisualEvidence.choose(ad,listing,motionVersion).direction
            else if(motionVersion in setOf(AmaraMotionPlan.CAMPAIGN_VERSION,AmaraMotionPlan.BRANDED_VERSION)) AmaraVisualTreatment.choose(ad,listing).direction
            else if (service) "kinetic" else directions[Math.floorMod(variant, directions.size)]
        val fixedStamp = ad.stampWording.takeIf { it.isNotBlank() }
        val choices = if (fixedStamp == null) (if(offeringAware && OfferingVisualEvidence.isGarment(listing.title,motionVersion)) listOf("Make your team recognisable.", "Your team. Your identity.") else if (legacy) hooks(listing.title) else if(editorial) editorialHooks(listing.title) else relevantHooks(listing.title))
            else if(editorial) listOf("Mark it $fixedStamp.", "$fixedStamp. On the record.")
            else listOf("Mark it $fixedStamp.", "When the paperwork says $fixedStamp.")
        val hook = choices[Math.floorMod(variant, choices.size)]
        val fact = (if (legacy) AudienceAdCopy.fact(listing, 90) else OfferingEvidence.fact(listing, 90))
            .takeIf { it.isNotBlank() && it.split(Regex("\\s+")).size <= 13 }
        val question = if (fixedStamp != null) "Confirm ink and availability." else
            if(offeringAware && OfferingVisualEvidence.isGarment(listing.title,motionVersion)) (if(Regex("(?i)branded|embroider|\\blogo\\b|print").containsMatchIn(listing.title)) "Share sizes, quantity and your logo." else "Share sizes and quantity.") else if (!legacy && Regex("(?i)backdrop|exhibition|booth").containsMatchIn(listing.title))
                "Share the booth size, venue and date." else questions(listing.title, service)
        // Interleave both rotations without skipping every other original design.
        val current = motionVersion == AmaraMotionPlan.CONVERSION_VERSION
        val index = if (current) Math.floorDiv(variant, 2) else variant
        val choice = AmaraDesignSelection.choose(ad,direction,channel,index)
        val artwork = if (current && variant.mod(2)==1)
            ProductAdTemplate.pick(listing,choice.placement,index) else ad.template
        return ad.copy(format = "video", aspect = "portrait", template = artwork, motion = AmaraMotionPlan(direction, hook,
            fact ?: ad.price, question, if (fact == null) "price" else "description", motionVersion,
            if(motionVersion in AmaraMotionPlan.CAMPAIGN_VERSIONS)choice.design else "orbit",
            if(motionVersion in AmaraMotionPlan.CAMPAIGN_VERSIONS)choice.placement else "tiktok",
            if(offeringAware && CatalogueVisualReview.conflict(listing.title,ad.gallery)) "Words only: the reviewed catalogue photo shows black, while this offer specifies white."
            else if(motionVersion in setOf(AmaraMotionPlan.CONVERSION_VERSION, AmaraMotionPlan.REFERENCE_VERSION, AmaraMotionPlan.SEPTEMBER_CONVERSION_VERSION,AmaraMotionPlan.PREVIOUS_CONVERSION_VERSION) && service && direction!="kinetic") "Labelled service catalogue image; no claim of completed client work."
            else if(offeringAware && service && direction!="kinetic") "Catalogue examples identify these custom goods; no claim of completed client work."
            else if(motionVersion in AmaraMotionPlan.CAMPAIGN_VERSIONS)choice.reason else ""))
    }
    private fun editorialHooks(title: String): List<String> = when {
        Regex("(?i)backdrop|exhibition|booth").containsMatchIn(title) ->
            listOf("Give your booth a focal point.", "What will visitors notice at your booth?")
        Regex("(?i)brand style|brand identity|identity development").containsMatchIn(title) ->
            listOf("Does your brand look consistent?", "One business. A consistent identity.")
        Regex("(?i)\\blogo\\b").containsMatchIn(title) ->
            listOf("A name. A mark. Your business.", "What should people remember?")
        else -> relevantHooks(title)
    }
    private fun relevantHooks(title: String): List<String> = when {
        Regex("(?i)backdrop|exhibition|booth").containsMatchIn(title) ->
            listOf("What should visitors see at your booth?", "Before the conversation, they see your booth.")
        Regex("(?i)brand style|brand identity|identity development").containsMatchIn(title) ->
            listOf("Does your brand look consistent?", "One business. A consistent identity.")
        else -> hooks(title)
    }
    private fun hooks(title: String): List<String> {
        val t = title.lowercase(java.util.Locale.ROOT)
        fun has(pattern: String) = Regex(pattern).containsMatchIn(t)
        return when {
            has("\\b(stamp(ing)? ink|ink pad|ink refill|refill ink)\\b") -> listOf("Faint stamp impressions?", "Check the ink before replacing the stamp.")
            has("\\bstamp\\b") -> listOf("What should your stamp say?", "Paperwork needs a clear sign-off.")
            has("\\breceipt") -> listOf("Every sale has details.", "What goes on your receipt?")
            has("business cards?") -> listOf("What happens after the introduction?", "Make the next introduction count.")
            has("\\bcalendar") -> listOf("What belongs on your desk?", "Give the year a place on your desk.")
            has("\\blogo\\b") -> listOf("What should your business look like?", "Start with a mark people can recognise.")
            has("annual report|report design") -> listOf("Your year has a story.", "Give the numbers a clear story.")
            has("website|web design") -> listOf("Where can customers find your offer?", "Give your business a place online.")
            has("\\bsms\\b") -> listOf("An update worth opening.", "What do your customers need to know?")
            has("banner|poster") -> listOf("Can they read it as they pass?", "What should catch their eye first?")
            has("badge|id card") -> listOf("Who needs to be recognised?", "Make introductions easier to follow.")
            has("gift set") -> listOf("What would you put in their hands?", "A gift starts with who it is for.")
            has("\\bchair\\b") -> listOf("Will it fit your desk?", "Start with the chair's fit.")
            else -> listOf("Take a closer look.", "Which detail matters to you?")
        }
    }
    private fun questions(title: String, service: Boolean): String {
        val t = title.lowercase(java.util.Locale.ROOT)
        return when {
            Regex("\\bstamp\\b").containsMatchIn(t) && !Regex("\\bink\\b").containsMatchIn(t) -> "Which wording do you need?"
            "business card" in t -> "Which name and contacts should appear?"
            "calendar" in t -> "What should your calendar include?"
            "logo" in t -> "Tell us about your business."
            "website" in t || "web design" in t -> "What should visitors be able to do?"
            "sms" in t -> "What update do you want to send?"
            "banner" in t || "poster" in t -> "Where will it be displayed?"
            service -> "Share your brief and deadline."
            else -> "Ask about the details that matter to you."
        }
    }
}
