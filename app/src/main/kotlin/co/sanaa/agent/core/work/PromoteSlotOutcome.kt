package co.sanaa.agent.core.work

import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import co.sanaa.agent.core.promote.PromoteDestination
import co.sanaa.agent.core.promote.PromoteSchedule
import co.sanaa.agent.core.promote.PromoteSlot
import co.sanaa.agent.core.promote.SlotOutcome

/** Apply the real retry budget before recording a slot outcome or requeuing its work. */
internal fun finishExpiredPromoteRetry(result: WorkResult, now: Long, recovery: () -> RecoveryDecision): WorkResult {
    val failure = result.failure ?: return result
    val deadline = result.item.deadline ?: return result
    if (result.status != WorkStatus.FAILED || !failure.recoverable || result.yieldedBeforeDispatch ||
        result.item.payload.optString("promote_campaign_id").isBlank()) return result
    val retry = recovery()
    if (retry is RecoveryDecision.Requeue && now < deadline && retry.delayMs < deadline - now) return result
    return result.copy(failure = failure.copy(recoverable = false, retryAfterMs = null))
}

/** Only the slot's own publication transaction can establish its delivery. */
internal fun promoteSlotOutcome(slot: PromoteSlot, result: WorkResult, effect: SideEffectTransaction?): SlotOutcome? {
    val item = result.item
    if (result.yieldedBeforeDispatch || item.dedupeKey != PromoteSchedule.workKey(slot)) return null
    val capability = when (slot.target.destination) {
        PromoteDestination.TIKTOK -> {
            if (item.kind != WorkKind.TIKTOK_POST_PUBLISH) return null
            CapabilityIds.POST_TIKTOK
        }
        PromoteDestination.WHATSAPP_GROUPS -> {
            if (item.kind != WorkKind.WA_BROADCAST) return null
            CapabilityIds.BROADCAST_GROUP_WHATSAPP
        }
        PromoteDestination.YOUTUBE -> if (item.kind == WorkKind.YOUTUBE_SHORT_PUBLISH) CapabilityIds.POST_YOUTUBE_SHORT else return null
        PromoteDestination.INSTAGRAM -> if (item.kind == WorkKind.INSTAGRAM_PUBLISH) CapabilityIds.POST_INSTAGRAM else return null
        PromoteDestination.WHATSAPP_STATUS -> if (item.kind == WorkKind.WA_BROADCAST && item.payload.optBoolean("status_media")) CapabilityIds.POST_WHATSAPP_MEDIA_STATUS else return null
    }
    if (effect != null) {
        val targetMatches = when (slot.target.destination) {
            PromoteDestination.TIKTOK -> slot.target.targetId.equals(effect.target, ignoreCase = true)
            PromoteDestination.WHATSAPP_GROUPS -> item.payload.optString("group_id") == slot.target.targetId &&
                effect.target.isNotBlank() && effect.target == item.payload.optString("group_target")
            PromoteDestination.YOUTUBE -> item.payload.optString("youtube_channel") == slot.target.targetId && effect.target == slot.target.targetId
            PromoteDestination.INSTAGRAM -> item.payload.optString("instagram_account") == slot.target.targetId && effect.target == slot.target.targetId
            PromoteDestination.WHATSAPP_STATUS -> slot.target.targetId == "status" && effect.target == "status"
        }
        if (effect.idempotencyKey != item.dedupeKey || effect.capability != capability || !targetMatches) {
            return SlotOutcome.UNCERTAIN
        }
        when (effect.state) {
            SideEffectState.VERIFIED -> return SlotOutcome.VERIFIED
            SideEffectState.ACTING, SideEffectState.VERIFICATION_PENDING, SideEffectState.UNCERTAIN -> return SlotOutcome.UNCERTAIN
            SideEffectState.FAILED -> if (result.status != WorkStatus.FAILED || result.failure?.recoverable == false) return SlotOutcome.FAILED
            SideEffectState.CANCELLED, SideEffectState.EXPIRED -> return SlotOutcome.HELD
            else -> Unit
        }
    }
    return when (result.status) {
        WorkStatus.DONE -> if (result.noExternalAction) SlotOutcome.HELD else SlotOutcome.UNCERTAIN
        WorkStatus.ESCALATED, WorkStatus.SKIPPED -> SlotOutcome.HELD
        WorkStatus.PARTIAL -> SlotOutcome.FAILED
        WorkStatus.FAILED -> if (result.failure?.recoverable == false) SlotOutcome.FAILED else null
    }
}
