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
    private val shopScope: () -> String = { "" },
    private val now: () -> Long = System::currentTimeMillis,
) : WorkSource {
    override val domain = Domain.WHATSAPP

    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        if (!enabled() || !snapshot.canSendExternal || snapshot.quietHours) return emptyList()
        val currentTime = now()
        val active = store.activeFor(PromoteDestination.WHATSAPP_GROUPS, currentTime)
        if (active.isEmpty()) return emptyList()
        val localDevice = deviceId().takeIf(String::isNotBlank) ?: return emptyList()
        val localShop = shopScope()
        val groupById = groups().filter { it.id.isNotBlank() && it.name.isNotBlank() }.associateBy { it.id }
        return active.asSequence()
            .filter { it.shopScope.isBlank() || (localShop.isNotBlank() && it.shopScope == localShop) }
            .flatMap { campaign ->
                PromoteSchedule.dueSlots(campaign, currentTime, store.claimedIndexes(campaign.id)) { slot ->
                    slot.target.destination == PromoteDestination.WHATSAPP_GROUPS && slot.target.deviceId == localDevice &&
                        groupById[slot.target.targetId]?.let(eligibleGroup) == true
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
                            deadline = slot.scheduledAtMillis + (campaign.durationMillis / campaign.targetAdCount / 2).coerceAtMost(30 * 60_000L),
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

/** Releases one due Promote TikTok slot through the normal verified TikTok publisher. */
class PromoteTikTokCampaignSource(
    private val store: PromoteCampaignStore,
    private val deviceId: () -> String,
    private val account: () -> co.sanaa.agent.core.work.PostingAccount?,
    private val postingReady: (String) -> Boolean = { true },
    private val enabled: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) : WorkSource {
    override val domain = Domain.TIKTOK

    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        if (!enabled() || !snapshot.canSendExternal || snapshot.ownerActive || snapshot.quietHours) return emptyList()
        val currentTime = now()
        val active = store.activeFor(PromoteDestination.TIKTOK, currentTime)
        if (active.isEmpty()) return emptyList()
        val localDevice = deviceId().takeIf(String::isNotBlank) ?: return emptyList()
        val posting = account() ?: return emptyList()
        return active.asSequence()
            .filter { it.shopScope.isBlank() || it.shopScope==posting.shop }
            .flatMap { campaign ->
                PromoteSchedule.dueSlots(campaign, currentTime, store.claimedIndexes(campaign.id)) { slot ->
                    slot.target.destination == PromoteDestination.TIKTOK && slot.target.deviceId == localDevice &&
                        slot.target.targetId.equals(posting.handle, true) && postingReady(posting.handle)
                }.asSequence().map { slot ->
                    WorkItem(
                        dedupeKey = PromoteSchedule.workKey(slot),
                        domain = Domain.TIKTOK,
                        kind = WorkKind.TIKTOK_POST_PUBLISH,
                        payload = JSONObject()
                            .put("promote_campaign_id", campaign.id)
                            .put("promote_slot_index", slot.index)
                            .put("promote_primary_listing_id", slot.primaryListingId)
                            .put("promote_creative_variant", slot.creativeVariant)
                            .put("listing_id", slot.primaryListingId)
                            .put("posting_platform", "tiktok")
                            .put("posting_account", posting.handle)
                            .put("posting_shop", posting.shop)
                            .put("shop_scope", posting.shop)
                            .put("owner_always_on", true),
                        baseValueKes = 300.0,
                        deadline = slot.scheduledAtMillis + (campaign.durationMillis / campaign.targetAdCount / 2).coerceAtMost(30 * 60_000L),
                        urgencyHalfLifeHours = 1.0,
                        estimatedScreenSeconds = 180,
                        requires = if (campaign.uploadedOffer == null) setOf(Capability.SCREEN, Capability.NETWORK, Capability.GROQ, Capability.CONSENT_TIER_2)
                                else setOf(Capability.SCREEN, Capability.NETWORK, Capability.CONSENT_TIER_2),
                        riskTier = RiskTier.MEDIUM,
                        createdAt = currentTime,
                    )
                }
            }.take(1).toList()
    }
}
