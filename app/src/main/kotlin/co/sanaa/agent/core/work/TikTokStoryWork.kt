package co.sanaa.agent.core.work

import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.EXTERNAL_TRIGGER_NEVER_DISPATCHED
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import org.json.JSONObject

/** One Story opportunity per published ad; never regenerate or republish its feed post. */
object TikTokStoryWork {
    internal fun reservedDispatches(receipts: List<SideEffectTransaction>, dayStart: Long): Int =
        receipts.count { receipt ->
            receipt.capability == CapabilityIds.POST_TIKTOK_STORY && receipt.createdAt >= dayStart &&
                (receipt.state.noAutoRetry || receipt.state == SideEffectState.CLAIMED ||
                    (receipt.state == SideEffectState.FAILED && receipt.evidence != EXTERNAL_TRIGGER_NEVER_DISPATCHED))
        }

    fun from(postKey: String, payload: JSONObject): WorkItem? {
        if (payload.optString("caption").isBlank() || payload.optString("listing_id").isBlank()) return null
        val storyPayload=JSONObject(payload.toString()).put("source_post_key",postKey)
        payload.optJSONObject("ad")?.let { raw ->
            val source=co.sanaa.agent.modules.AmaraAdSpec.fromJson(raw)
            if(source.motion?.version in co.sanaa.agent.modules.AmaraMotionPlan.CAMPAIGN_VERSIONS) {
                storyPayload.put("story_ad",co.sanaa.agent.modules.AmaraDesignSelection.forStory(source,
                    payload.optInt("creative_variant",postKey.hashCode())).toJson())
            }
        }
        return WorkItem(
            dedupeKey = "tiktok-story:$postKey", domain = Domain.TIKTOK, kind = WorkKind.TIKTOK_STORY_PUBLISH,
            payload = storyPayload,
            baseValueKes = 245.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 90,
            deadline = System.currentTimeMillis() + 2 * 3_600_000L,
            requires = setOf(Capability.SCREEN, Capability.NETWORK, Capability.CONSENT_TIER_2),
            riskTier = RiskTier.MEDIUM,
        )
    }
}
