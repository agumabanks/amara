package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import org.json.JSONObject

/** Local outage fallback may not assume that every shop sells printing or design. */
object TikTokCommunityContext {
    /** Standalone discovery can use current shop facts before a first publication. */
    fun catalogue(shop: String, handle: String, offerings: List<JSONObject>, step: Int): JSONObject? {
        if (shop.isBlank() || !handle.matches(Regex("@[A-Za-z0-9._]{2,40}"))) return null
        val eligible = offerings.filter {
            it.optString("shop_scope") == shop && it.optString("listing_id").isNotBlank() &&
                it.optString("offering_title").isNotBlank() && it.optString("offering_summary").isNotBlank()
        }
        if (eligible.isEmpty()) return null
        val offering = eligible[Math.floorMod(step, eligible.size)]
        return JSONObject(offering.toString()).put("posting_account", handle)
            .put("caption", offering.getString("offering_summary")).put("context_source", "verified_catalogue")
    }

    /** A retained export can recover context only for this account's verified publication. */
    fun publication(
        receipt: SideEffectTransaction,
        shop: String,
        handle: String,
        payloads: Sequence<JSONObject?>,
    ): JSONObject? {
        if (shop.isBlank() || handle.isBlank() ||
            receipt.capability != CapabilityIds.POST_TIKTOK ||
            receipt.state != SideEffectState.VERIFIED || !receipt.target.equals(handle, true)) return null
        return payloads.filterNotNull().firstOrNull { CommunityTopics.scopeMatches(it, shop, handle) }
    }

    /** Research and replies use today's exact offering while retaining the publication identity. */
    fun currentOffering(
        context: JSONObject,
        shop: String,
        handle: String,
        offerings: List<SokoListing>,
    ): JSONObject? {
        if (shop.isBlank() || handle.isBlank() || !CommunityTopics.scopeMatches(context, shop, handle)) return null
        val offering = offerings.singleOrNull {
            it.id == context.optString("listing_id") && it.raw.optString("shop_scope") == shop
        } ?: return null
        if (offering.title.isBlank()) return null
        return JSONObject(context.toString())
            .put("offering_title", offering.title).put("offering_summary", offering.summary())
    }

    fun groundedFallback(evidence: String, offerings: List<String>): Boolean {
        if (evidence.isBlank()) return false
        val phrase=Regex("(?i)(?<![\\p{L}\\p{N}])" + Regex.escape(evidence.trim()) + "(?![\\p{L}\\p{N}])")
        return offerings.any { phrase.containsMatchIn(it) }
    }
}
