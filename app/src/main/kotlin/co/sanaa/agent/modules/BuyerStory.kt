package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONObject

/** The revision travels with the saved artwork. Never infer a new edit from an old payload. */
internal enum class BuyerStory(val beats: List<String>, val prompt: String) {
    FOOTWEAR(listOf("Do we have your size?", "Which colour do you want?", "Which size should we check?"),
        "Send the shoe name + your size"),
    RECEIPTS(listOf("Last receipt in the book?", "What name goes on your receipts?", "How many books do you need?"),
        "Send quantity + deadline"),
    PHONE(listOf("Buying used? Check the battery.", "Ask how much storage it has.", "Ask for photos of this unit."),
        "Ask for battery health + storage");

    // Keep the five automatic Studio choices distinct, without changing their rotation.
    fun opening(template: String): String = when (template) {
        "poster", "square-split" -> when (this) {
            FOOTWEAR -> "What size do you wear?"
            RECEIPTS -> "Need more receipt books?"
            PHONE -> "What’s the battery health?"
        }
        "gallery", "square-framed" -> when (this) {
            FOOTWEAR -> "Would you wear this pair?"
            RECEIPTS -> "Which receipt size do you use?"
            PHONE -> "Seen the actual phone yet?"
        }
        "typography", "square-studio" -> when (this) {
            FOOTWEAR -> "Is this pair in your size?"
            RECEIPTS -> "When do you need the next batch?"
            PHONE -> "Buying used? Check the unit."
        }
        "editorial", "square-editorial" -> when (this) {
            FOOTWEAR -> "Which outfit would you pair it with?"
            RECEIPTS -> "Running low on receipt books?"
            PHONE -> "How much storage do you need?"
        }
        else -> beats.first()
    }

    fun displayTitle(title: String): String {
        // The pack count may disagree with the description. Keep the product and size,
        // never guess which number was intended. The full title stays on the listing.
        val name = if (this == RECEIPTS) title.replace(pack, "") else title
        return name.replace(Regex("\\s+"), " ").trim()
    }

    fun responsePrompt(title: String): String = when {
        this == FOOTWEAR && Regex("(?i)\\bartemis\\b").containsMatchIn(title) -> "Send “ARTEMIS” + your size"
        this == RECEIPTS && Regex("(?i)\\ba5\\b").containsMatchIn(title) -> "Send “A5” + quantity + deadline"
        this == PHONE && Regex("(?i)\\biphone 12 pro max\\b").containsMatchIn(title) -> "Send “12 MAX” for unit details"
        else -> prompt
    }

    companion object {
        const val KEY = "buyer_story_v1"
        const val SECONDS = 9
        private val pack = Regex("""(?i)\s*\(\s*\d+\s+pages?(?:\s+\d+\s+(?:top|bottom))*\s*\)\s*$""")
        private val shoes = Regex("""(?i)\b(shoes?|sneakers?|trainers?|boots?|sandals?|brogues?|loafers?|moccasins?|slippers?|heels?|footwear)\b""")
        private val receipts = Regex("""(?i)\breceipt books?\b""")
        private val phones = Regex("""(?i)\b(iphone\s*\d+|samsung galaxy|smartphone|google pixel|galaxy [asz]\d+)\b""")
        private val used = Regex("""(?i)\b(used|pre[- ]owned|second[- ]hand|refurbished)\b""")
        private val accessories = Regex("""(?i)\b(laces?|shoelaces?|insoles?|socks?|racks?|organisers?|organizers?|cleaners?|polish|bags?|trees?|covers?|protectors?|cases?|chargers?|charging|screens?|batter(y|ies)|cables?|adapters?|straps?|holders?|pouches?|replacement|repair|stand|watch|buds|tablet|tab|pens?|wallpaper|compatible|accessories|accessory|boxes?|templates?|download|digital|software|printers?)\b""")

        fun isShoeAccessory(title: String) = shoes.containsMatchIn(title) && accessories.containsMatchIn(title)

        fun identify(title: String, service: Boolean): BuyerStory? = when {
            accessories.containsMatchIn(title) -> null
            receipts.containsMatchIn(title) -> RECEIPTS
            service -> null
            shoes.containsMatchIn(title) -> FOOTWEAR
            phones.containsMatchIn(title) && used.containsMatchIn(title) -> PHONE
            else -> null
        }

        fun bound(ad: AmaraAdSpec): BuyerStory? = ad.studio?.takeIf { it.has(KEY) }
            ?.let { valueOf(it.getString(KEY)) }

        fun bind(ad: AmaraAdSpec, listing: SokoListing, channel: String, scope: String): AmaraAdSpec {
            if (ad.template !in AdStudioPolicy.portraitTemplates && ad.template !in SquareAdRotation.DESIGNS ||
                ad.promotion != null || ad.studio?.has(SeasonalDeal.KEY) == true ||
                ad.studio?.has(KEY) == true || !AdStudioPolicy.visible(ad, "showHook") ||
                ad.stampWording.isNotBlank() || ad.gallery.isEmpty() || ad.gallery.first() != listing.imageUrl?.trim() ||
                ad.format == "video" && ad.motion?.version != AmaraMotionPlan.CONVERSION_VERSION ||
                CatalogueVisualReview.conflict(listing.title, ad.gallery)) return ad
            val title = listing.title.replace(Regex("\\s+"), " ").trim()
            if (title != ad.catalogueTitle) return ad
            val kind = identify(title, ad.offeringType == "SERVICE" || ad.motion?.direction == "kinetic") ?: return ad
            val metadata = ad.studio?.let { JSONObject(it.toString()) }
                ?: JSONObject().put("channel", channel).put("scope", scope).put("revision", 0)
            metadata.put(KEY, kind.name).put("product_listing_id", listing.id)
            val opening = kind.opening(ad.template)
            // Use one catalogue cover. An unreviewed alternate can be another model.
            val photos = if (kind == FOOTWEAR) SanaaPhotoEvidence.shoeAngles(ad) else ad.gallery.take(1)
            return ad.copy(studio = metadata, attentionHook = opening, gallery = photos,
                motion = ad.motion?.copy(hook = opening, question = kind.responsePrompt(title)))
        }
    }
}
