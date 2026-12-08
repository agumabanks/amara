package co.sanaa.agent.core.promote

import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import org.json.JSONObject

/** Legacy history may be reported only with its original slot's scoped work and receipt. */
object PromoteScopeProof {
    fun belongsTo(campaign: PromoteCampaign, scope: String, hasReceipt: (PromoteSlot) -> Boolean): Boolean {
        if (scope.isBlank()) return false
        if (campaign.shopScope.isNotBlank()) return campaign.shopScope == scope
        return campaign.validationError() == null && PromoteSchedule.slots(campaign).any(hasReceipt)
    }

    fun matches(campaign: PromoteCampaign, slot: PromoteSlot, scope: String,
        effect: SideEffectTransaction?, payload: JSONObject?): Boolean {
        if(scope.isBlank() || effect==null || payload==null || effect.state!=SideEffectState.VERIFIED ||
            effect.idempotencyKey!=PromoteSchedule.workKey(slot) || slot.campaignId!=campaign.id ||
            payload.optString("shop_scope")!=scope || payload.optString("listing_id")!=campaign.primaryListingId ||
            payload.optString("promote_campaign_id")!=campaign.id) return false
        return when(slot.target.destination) {
            PromoteDestination.TIKTOK -> effect.capability==CapabilityIds.POST_TIKTOK &&
                effect.target.equals(slot.target.targetId,true) && payload.optString("posting_account").equals(slot.target.targetId,true)
            PromoteDestination.WHATSAPP_GROUPS -> effect.capability==CapabilityIds.BROADCAST_GROUP_WHATSAPP &&
                payload.optString("group_id")==slot.target.targetId && effect.target==payload.optString("group_target")
            else -> false
        }
    }
}
