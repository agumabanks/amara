package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing

/** Group ads are brief invitations; detailed explanations belong in a requested reply. */
data class GroupPromotionContent(val caption: String, val imageUrl: String) {
    companion object {
        fun from(listing: SokoListing, detailed: Boolean = false, variant: Int = 0): GroupPromotionContent? {
            return compose(listing, detailed, AudienceAdCopy.Angle(
                AttentionAdCopy.hook(listing, variant), AttentionAdCopy.question(listing)))
        }

        /** Each return to the same destination advances the conversation, even in a mixed schedule. */
        internal fun forBoost(listing: SokoListing, visit: Int): GroupPromotionContent? {
            if (BuyerStory.isShoeAccessory(listing.title) && listing.raw.optString("offering_type") != "SERVICE") {
                return compose(listing, false, AudienceAdCopy.Angle("What do your shoes need?",
                    "Send the item name and tell us what you’d like to check."))
            }
            val pitch = PromotePitch.from(listing) ?: return from(listing, variant = visit)
            return compose(listing, false, pitch.angle(visit), pitch.story)
        }

        private fun compose(listing: SokoListing, detailed: Boolean, angle: AudienceAdCopy.Angle,
            story: BuyerStory? = null): GroupPromotionContent? {
            val shoppingUrl = TikTokProductContent.shoppingUrl(listing) ?: return null
            // One concrete fact, never a pasted catalogue paragraph. Longer copy is opt-in.
            val limit = if (detailed) 240 else 65
            val sentence = when {
                story == BuyerStory.RECEIPTS -> "Confirm the page count before ordering."
                story == BuyerStory.PHONE -> "Catalogue image. Ask for photos of the actual unit."
                detailed -> AudienceAdCopy.catalogueBody(listing.description)
                else -> OfferingEvidence.fact(listing, limit)
            }
            // No clipped catalogue pitch in a brief group caption. Only a complete
            // short source sentence, otherwise the verified title/price and link.
            val fact = if (sentence.length <= limit) sentence else sentence.take(limit - 1).substringBeforeLast(' ').trimEnd('.', ',', ';') + "…"
            val caption = buildString {
                appendLine(angle.opening)
                appendLine()
                appendLine("${story?.displayTitle(listing.title) ?: listing.title.take(80)} — ${AmaraAdSpec.price(listing)}")
                if (fact.isNotBlank()) appendLine(fact)
                appendLine()
                appendLine(angle.question)
                append(shoppingUrl)
            }
            return GroupPromotionContent(caption, listing.imageUrl!!.trim())
        }
    }
}
