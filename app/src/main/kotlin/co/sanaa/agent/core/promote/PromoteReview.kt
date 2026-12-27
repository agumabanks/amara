package co.sanaa.agent.core.promote

import co.sanaa.agent.actions.BoundTikTokMedia
import org.json.JSONArray

/** Local comparison of the ordered plan shown to the owner. Never authorizes a send. */
internal class PromoteReview private constructor(val rows: List<Map<String, Any>>, val key: String) {
    fun requireCurrent(reviewedKey: String?) {
        check(reviewedKey == key) { "Boost plan changed. Review the destinations again." }
    }

    companion object {
        fun from(campaign: PromoteCampaign, label: (PromoteTarget) -> String): PromoteReview {
            val slots = PromoteSchedule.assignments(campaign)
            val targets = slots.groupingBy { it.target }.eachCount()
            val supports = slots.mapNotNull { it.supportingListingId }.groupingBy { it }.eachCount()
            val identity = JSONArray().put(campaign.shopScope).put(campaign.id).put(campaign.status.name)
                .put(campaign.primaryListingId).put(campaign.targetAdCount).put(campaign.durationMillis)
            val rows = buildList {
                for (target in campaign.targets) {
                    val name = label(target)
                    val count = targets[target] ?: 0
                    identity.put(JSONArray().put(target.destination.name).put(target.targetId).put(target.deviceId)
                        .put(target.minIntervalMillis).put(name).put(count))
                    add(mapOf("label" to name, "count" to count))
                }
                for (id in campaign.supportingListingIds) {
                    val count = supports[id] ?: 0
                    identity.put(JSONArray().put(id).put(count))
                    add(mapOf("supportId" to id, "count" to count))
                }
            }
            return PromoteReview(rows, BoundTikTokMedia.sha256(identity.toString().toByteArray()))
        }
    }
}
