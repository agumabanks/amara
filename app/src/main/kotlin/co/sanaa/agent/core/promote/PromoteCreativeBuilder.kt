package co.sanaa.agent.core.promote

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.AmaraCreativeDirector
import co.sanaa.agent.modules.GroupPromotionContent
import co.sanaa.agent.modules.TikTokProductContent

data class PromoteCreative(
    val caption: String,
    val imageUrl: String,
    val ad: AmaraAdSpec,
    val primaryListingId: String,
    val supportingListingId: String?,
    val creativeVariant: Int,
)

/** Builds a deterministic, catalogue-bound creative for a campaign slot. */
object PromoteCreativeBuilder {
    fun build(
        campaign: PromoteCampaign,
        slot: PromoteSlot,
        primary: SokoListing,
        supporting: SokoListing? = null,
        businessName: String = "Sanaa Media",
        publicWhatsApp: String = "",
        nowMillis: Long = System.currentTimeMillis(),
        headline: String? = null,
    ): PromoteCreative? {
        if (campaign.targets.isEmpty() || slot.index !in 0 until campaign.targetAdCount ||
            campaign.targets[slot.index % campaign.targets.size] != slot.target) return null
        if (slot.campaignId != campaign.id || slot.primaryListingId != campaign.primaryListingId ||
            primary.id != campaign.primaryListingId || slot.supportingListingId != supporting?.id) return null

        fun available(item: SokoListing) = TikTokProductContent.isPromotable(item) &&
            (campaign.shopScope.isBlank() || item.raw.optString("shop_scope") == campaign.shopScope)
        if (!available(primary) || supporting != null && !available(supporting)) return null

        val destination = slot.target.destination
        val channel = when (destination) {
            PromoteDestination.WHATSAPP_GROUPS -> AmaraCreativeDirector.Channel.WHATSAPP_GROUP
            PromoteDestination.WHATSAPP_STATUS -> AmaraCreativeDirector.Channel.STATUS
            PromoteDestination.TIKTOK -> AmaraCreativeDirector.Channel.TIKTOK
            PromoteDestination.YOUTUBE -> AmaraCreativeDirector.Channel.TIKTOK
            PromoteDestination.INSTAGRAM -> AmaraCreativeDirector.Channel.REEL
        }
        val base = AmaraAdSpec.from(primary, publicWhatsApp, businessName, headline = headline)
        val ad = AmaraCreativeDirector.forChannel(base, primary, channel, slot.creativeVariant)
        val baseCaption = when (destination) {
            PromoteDestination.WHATSAPP_GROUPS, PromoteDestination.WHATSAPP_STATUS ->
                GroupPromotionContent.forBoost(primary, visit = slot.index / campaign.targets.size)?.caption ?: return null
            PromoteDestination.TIKTOK, PromoteDestination.YOUTUBE, PromoteDestination.INSTAGRAM ->
                TikTokProductContent.from(primary, publicWhatsApp, businessName, headline = headline, creativeVariant = slot.creativeVariant)?.caption ?: return null
        }
        val caption = buildString {
            append(baseCaption.trim())
            campaign.discount?.takeIf { offerActive(it, nowMillis) }?.let {
                append("\n\n${clean(it.label)}: ${clean(it.amount)}")
            }
            supporting?.let { item ->
                val link = TikTokProductContent.shoppingUrl(item) ?: return null
                append("\n\nAlso available: ${clean(item.title.take(100))} — ${AmaraAdSpec.price(item)}\n$link")
            }
            campaign.widgets.forEach { widget -> append("\n${clean(widget.value)}") }
        }.trim()
        val max = when (destination) {
            PromoteDestination.WHATSAPP_GROUPS -> 2000
            PromoteDestination.WHATSAPP_STATUS -> 700
            PromoteDestination.TIKTOK -> 2200
            PromoteDestination.YOUTUBE -> 5000
            PromoteDestination.INSTAGRAM -> 2200
        }
        if (caption.isBlank() || caption.length > max || caption.any { it.isISOControl() && it != '\n' }) return null
        return PromoteCreative(caption, primary.imageUrl?.trim().orEmpty(), ad, primary.id, supporting?.id, slot.creativeVariant)
    }

    private fun offerActive(discount: PromoteDiscount, now: Long): Boolean =
        (discount.startsAtMillis == null || now >= discount.startsAtMillis) &&
            (discount.endsAtMillis == null || now < discount.endsAtMillis)

    private fun clean(value: String): String = value.replace(Regex("[\\p{Cc}&&[^\\n]]"), " ")
        .replace(Regex("\\s+"), " ").trim()
}
