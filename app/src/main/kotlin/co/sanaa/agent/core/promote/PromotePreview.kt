package co.sanaa.agent.core.promote

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.AmaraAdSpec

/** Render a single draft slot without claiming it or preparing a publication. */
object PromotePreview {
    suspend fun render(
        store: PromoteCampaignStore,
        draft: PromoteCampaign,
        index: Int,
        offerings: List<SokoListing>,
        businessName: String,
        publicWhatsApp: String,
        headline: suspend (SokoListing) -> String,
        photo: (String, AmaraAdSpec) -> ByteArray,
        now: Long = System.currentTimeMillis(),
    ): Map<String, Any> {
        check(draft.status == PromoteStatus.DRAFT) { "Only saved drafts can be previewed." }
        val slot = PromoteSchedule.slots(draft).getOrNull(index) ?: error("Ad is outside the schedule.")
        check(slot.target.destination == PromoteDestination.WHATSAPP_GROUPS)
        fun listing(id: String) = offerings.singleOrNull { it.id == id && PromoteCreativeBuilder.eligible(it) }
            ?: error("A selected listing is unavailable. Edit this draft to choose another.")
        val primary = listing(slot.primaryListingId)
        val support = slot.supportingListingId?.let(::listing)
        val planned = PromoteCreativeBuilder.reviewedHeadline(draft, primary) ?: headline(primary)
        val offset = slot.scheduledAtMillis - draft.startsAtMillis
        val creative = PromoteCreativeBuilder.build(draft, slot, primary, support, businessName, publicWhatsApp,
            nowMillis = draft.forActivation(now).startsAtMillis + offset, headline = planned)
            ?: error("Could not prepare this ad. Check the listing, shop and caption length.")
        val bytes = photo(creative.imageUrl, creative.ad)
        check(bytes.isNotEmpty()) { "Could not render the ad photo." }
        check(store.rememberPreview(draft, creative.ad.headline)) { "Draft changed. Refresh and preview it again." }
        return mapOf("image" to bytes, "caption" to creative.caption, "targetId" to slot.target.targetId,
            "offsetMillis" to offset, "index" to index)
    }
}
