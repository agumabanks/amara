package co.sanaa.agent.core.work.sources

import co.sanaa.agent.core.promote.PromoteCampaignStore
import co.sanaa.agent.core.promote.PromoteDestination
import co.sanaa.agent.core.promote.PromoteSchedule
import co.sanaa.agent.core.work.*
import org.json.JSONObject

/** Releases one due, approved Promote slot into the normal WhatsApp work queue. */
class PromoteCampaignSource(
    private val store: PromoteCampaignStore,
    private val deviceId: () -> String,
    private val enabled: () -> Boolean,
    private val groups: () -> List<GroupDestination>,
    private val eligibleGroup: (GroupDestination) -> Boolean = { true },
    private val now: () -> Long = System::currentTimeMillis,
    private val alreadyQueued: (String) -> Boolean = { false },
) : WorkSource {
    override val domain = Domain.WHATSAPP

    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        val currentTime = now()
        store.settleExpired(currentTime)
        if (!enabled() || !snapshot.canSendExternal || snapshot.quietHours) return emptyList()
        val localDevice = deviceId().takeIf(String::isNotBlank) ?: return emptyList()
        val groupById = groups().filter { it.id.isNotBlank() && it.name.isNotBlank() }.associateBy { it.id }
        return store.campaigns().asSequence()
            .filter { it.status == co.sanaa.agent.core.promote.PromoteStatus.ACTIVE }
            .flatMap { campaign ->
                PromoteSchedule.dueSlots(campaign, currentTime, store.claimedIndexes(campaign.id)) { slot ->
                    slot.target.destination == PromoteDestination.WHATSAPP_GROUPS && slot.target.deviceId == localDevice &&
                        groupById[slot.target.targetId]?.let(eligibleGroup) == true &&
                        !alreadyQueued(PromoteSchedule.workKey(slot))
                }.asSequence()
                    .mapNotNull { slot ->
                        val group = groupById[slot.target.targetId] ?: return@mapNotNull null
                        WorkItem(
                            dedupeKey = PromoteSchedule.workKey(slot),
                            domain = Domain.WHATSAPP,
                            kind = WorkKind.WA_BROADCAST,
                            payload = JSONObject()
                                .put("group_id", group.id)
                                .put("group_target", group.name)
                                .put("promote_campaign_id", campaign.id)
                                .put("promote_slot_index", slot.index)
                                .put("promote_primary_listing_id", slot.primaryListingId)
                                .put("promote_supporting_listing_id", slot.supportingListingId ?: "")
                                .put("promote_creative_variant", slot.creativeVariant),
                            baseValueKes = 300.0,
                            deadline = PromoteSchedule.deadline(campaign, slot),
                            urgencyHalfLifeHours = 1.0,
                            estimatedScreenSeconds = 100,
                            requires = setOf(Capability.SCREEN, Capability.NETWORK, Capability.CONSENT_TIER_2),
                            riskTier = RiskTier.MEDIUM,
                            createdAt = currentTime,
                        )
                    }
            }.take(1).toList()
    }
}
