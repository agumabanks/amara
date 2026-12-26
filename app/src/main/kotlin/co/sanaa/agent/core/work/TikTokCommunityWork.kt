package co.sanaa.agent.core.work

import org.json.JSONObject

/** Small durable checkpoints tied to the actual verified publication, bounded by the next cadence. */
object TikTokCommunityWork {
    const val MAX_STEPS = 12
    fun from(postKey: String, step: Int = 0, startedAt: Long = System.currentTimeMillis(), context: JSONObject? = null): WorkItem? {
        if (postKey.isBlank() || step !in 0 until MAX_STEPS) return null
        return WorkItem(
            dedupeKey = "tiktok-community:$postKey:$step", domain = Domain.TIKTOK,
            kind = WorkKind.TIKTOK_COMMENT_REPLY,
            payload = JSONObject().put("community_post", postKey).put("community_step", step).put("community_started", startedAt)
                .put("community_context", context?.let { JSONObject(it.toString()) })
                .put("community_not_before", System.currentTimeMillis() + if(step==0) 0L else 60_000L),
            baseValueKes = 240.0, deadline = startedAt + 25 * 60_000L,
            urgencyHalfLifeHours = 0.25, estimatedScreenSeconds = 90,
            requires = setOf(Capability.SCREEN, Capability.NETWORK, Capability.CONSENT_TIER_2),
            riskTier = RiskTier.MEDIUM,
        )
    }
    fun stalled(outcome:String)=outcome in setOf("DISCOVERY_STALLED","MODEL_DEFERRED","BUDGET_DEFERRED")
    fun exhausted(item:WorkItem,outcome:String)=stalled(outcome) && item.payload.optInt("community_failures")>=3
    fun next(item: WorkItem, outcome:String=""): WorkItem? = if(exhausted(item,outcome)) null else from(item.payload.optString("community_post"),
        item.payload.optInt("community_step") + 1, item.payload.optLong("community_started"),
        item.payload.optJSONObject("community_context"))?.let { next ->
            when {
                stalled(outcome) -> next.copy(payload=JSONObject(next.payload.toString())
                    .put("community_failures",item.payload.optInt("community_failures")+1)
                    .put("community_not_before",System.currentTimeMillis()+3*60_000L))
                outcome=="YIELDED_TO_PRIORITY_WORK" -> next.copy(payload=JSONObject(next.payload.toString())
                    .put("community_failures",item.payload.optInt("community_failures")))
                else -> next
            }
        }
    fun canContinue(outcome: String, blocker: String, modelFailure:String=""): Boolean = blocker.isBlank() &&
        !(outcome=="MODEL_DEFERRED" && modelFailure in setOf("KEY_NOT_CONFIGURED","PERMANENT_CLIENT","POLICY_REJECTED")) &&
        outcome in setOf(
        "VERIFIED", "NO_RELEVANT_POST", "YIELDED_TO_PRIORITY_WORK", "MODEL_DEFERRED", "BUDGET_DEFERRED", "DISCOVERY_STALLED")
}
