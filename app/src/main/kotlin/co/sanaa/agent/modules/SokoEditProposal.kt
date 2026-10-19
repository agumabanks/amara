package co.sanaa.agent.modules

import co.sanaa.agent.actions.SokoFieldBinding
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.ApprovalRequest
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.growth.GrowthStore
import org.json.JSONObject

/** Research becomes ONE supported shop-bound field approval, never an unexecutable multi-field write. */
object SokoEditProposal {
    data class Fields(val before: String, val after: String)
    fun prepare(listing: SokoListing, field: String, newValue: String): Fields? {
        val scope=listing.raw.optString("shop_scope")
        if (!scope.matches(Regex("[1-9][0-9]*:[1-9][0-9]*")) || GrowthStore.typeOf(listing)!="PRODUCT") return null
        val canonical=SokoFieldBinding.canonical(field) ?: return null
        val original=when(canonical) {
            "Product Name" -> listing.title
            "Product Description" -> listing.description
            else -> return null // Research never invents an approved stock/price adjustment.
        }
        if(newValue.isBlank() || newValue.length>4000 || original==newValue) return null
        return Fields(JSONObject().put(canonical,original).put("shop_scope",scope).put("listing_id",listing.id).toString(),
            JSONObject().put(canonical,newValue).put("shop_scope",scope).toString())
    }

    fun executionBlocker(approval: ApprovalRequest): String? {
        if(approval.capability!=CapabilityIds.APPLY_SOKO_EDIT)
            return "This is a review-only draft, not an executable Terminal edit. Nothing was approved or saved; request a fresh exact supported field proposal."
        val after=runCatching { JSONObject(approval.afterJson) }.getOrNull()
            ?: return "The proposed fields are unreadable. Nothing was approved or saved."
        val keys=after.keys().asSequence().filter { it!="shop_scope" }.toList()
        if(keys.size!=1 || SokoFieldBinding.canonical(keys.single())==null || after.opt(keys.single()) !is String ||
            after.optString("shop_scope").isBlank())
            return "Approve one exact shop-bound field at a time. Nothing was approved or saved."
        return null
    }
}
