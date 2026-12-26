package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing

/** Group ads are brief invitations; detailed explanations belong in a requested reply. */
data class GroupPromotionContent(val caption: String, val imageUrl: String) {
    companion object {
        fun from(listing: SokoListing, detailed: Boolean = false, variant: Int = 0): GroupPromotionContent? {
            val shoppingUrl = TikTokProductContent.shoppingUrl(listing) ?: return null
            val plain = AudienceAdCopy.catalogueBody(listing.description)
            // One concrete fact, never a pasted catalogue paragraph. Longer copy is opt-in.
            val limit = if (detailed) 240 else 65
            val sentence = if (detailed) plain else OfferingEvidence.fact(listing, limit)
            // No clipped catalogue pitch in a brief group caption. Only a complete
            // short source sentence, otherwise the verified title/price and link.
            val fact = if (sentence.length <= limit) sentence else sentence.take(limit - 1).substringBeforeLast(' ').trimEnd('.', ',', ';') + "…"
            val caption = buildString {
                appendLine(AttentionAdCopy.hook(listing,variant))
                appendLine()
                appendLine("${listing.title.take(80)} — ${AmaraAdSpec.price(listing)}")
                if (fact.isNotBlank()) appendLine(fact)
                appendLine()
                appendLine(AttentionAdCopy.question(listing))
                append(shoppingUrl)
            }
            return GroupPromotionContent(caption, listing.imageUrl!!.trim())
        }
    }
}
