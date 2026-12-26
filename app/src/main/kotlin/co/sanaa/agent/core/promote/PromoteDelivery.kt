package co.sanaa.agent.core.promote

import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.work.WorkItem
import co.sanaa.agent.core.work.WorkKind
import co.sanaa.agent.core.work.WorkResult
import co.sanaa.agent.core.work.WorkStatus

/** Match both the persisted work key and the queued destination before touching a slot. */
object PromoteDelivery {
    fun slot(campaign: PromoteCampaign, item: WorkItem): PromoteSlot? {
        val payload = item.payload
        if (item.kind != WorkKind.WA_BROADCAST || campaign.id != payload.optString("promote_campaign_id")) return null
        return PromoteSchedule.slots(campaign).getOrNull(payload.optInt("promote_slot_index", -1))?.takeIf {
            it.target.destination == PromoteDestination.WHATSAPP_GROUPS &&
                it.target.targetId == payload.optString("group_id") &&
                it.primaryListingId == payload.optString("promote_primary_listing_id") &&
                it.supportingListingId.orEmpty() == payload.optString("promote_supporting_listing_id") &&
                PromoteSchedule.workKey(it) == item.dedupeKey
        }
    }

    /** Derive totals and the owner's per-group view from the same slot outcomes.
     * Do not pass runtime error details, media keys or device IDs to the UI. */
    fun progress(campaign: PromoteCampaign, receipts: List<PromoteSlotReceipt>, now: Long): Map<String, Any> {
        val byIndex = receipts.associateBy { it.index }
        val slots = PromoteSchedule.slots(campaign)
        val outcomes = slots.map { slot ->
            when (val outcome = byIndex[slot.index]?.outcome) {
                // A worker can disappear after claiming an ad. Surface the missing
                // receipt when its posting window closes, even for long campaigns.
                SlotOutcome.CLAIMED, SlotOutcome.QUEUED ->
                    if (campaign.status == PromoteStatus.CANCELLED || PromoteSchedule.deadline(campaign, slot) <= now)
                        "UNCERTAIN" else "PENDING"
                null -> when {
                    campaign.status == PromoteStatus.DRAFT -> "PENDING"
                    campaign.status == PromoteStatus.CANCELLED -> "CANCELLED"
                    PromoteSchedule.deadline(campaign, slot) <= now -> "MISSED"
                    else -> "PENDING"
                }
                else -> outcome.name
            }
        }
        val counts = outcomes.groupingBy { it }.eachCount()
        val result = mutableMapOf<String, Any>()
        for (key in listOf("VERIFIED", "UNCERTAIN", "FAILED", "HELD", "MISSED", "PENDING")) {
            result[key.lowercase()] = counts[key] ?: 0
        }
        if (campaign.status != PromoteStatus.DRAFT) {
            result["deliveries"] = slots.map { slot ->
                mapOf("index" to slot.index, "targetId" to slot.target.targetId,
                    "scheduledAtMillis" to slot.scheduledAtMillis, "outcome" to outcomes[slot.index])
            }
        }
        return result
    }

    /** Called only once the queue has decided against retrying, including timeouts. */
    fun settle(store: PromoteCampaignStore, result: WorkResult, dispatch: SideEffectState?) {
        val item = result.item
        val campaign = store.campaign(item.payload.optString("promote_campaign_id")) ?: return
        val slot = slot(campaign, item) ?: return
        val outcome = when {
            dispatch == SideEffectState.VERIFIED -> SlotOutcome.VERIFIED
            dispatch?.noAutoRetry == true || result.status == WorkStatus.DONE -> SlotOutcome.UNCERTAIN
            result.status == WorkStatus.SKIPPED -> SlotOutcome.HELD
            else -> SlotOutcome.FAILED
        }
        // Preparation can fail before the executor reaches its pre-send claim.
        if (slot.index !in store.claimedIndexes(campaign.id) && !store.claim(slot)) return
        val detail = if (outcome == SlotOutcome.VERIFIED) "Delivery verified"
            else result.failure?.summary ?: result.outcomeFacts.firstOrNull().orEmpty()
        store.recordOutcome(campaign.id, slot.index, outcome, detail.take(500))
    }
}
