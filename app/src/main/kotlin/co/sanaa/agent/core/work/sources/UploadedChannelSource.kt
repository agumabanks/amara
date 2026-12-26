package co.sanaa.agent.core.work.sources

import co.sanaa.agent.core.promote.*
import co.sanaa.agent.core.work.*
import org.json.JSONObject

/** Propose exact uploaded-campaign slots on the respective existing channel queue. */
class UploadedChannelSource(
    override val domain: Domain,
    private val destination: PromoteDestination,
    private val kind: WorkKind,
    private val store: PromoteCampaignStore,
    private val scope: () -> String?,
    private val device: () -> String,
    private val enabled: () -> Boolean = { true },
) : WorkSource {
    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        if (!enabled() || !snapshot.canSendExternal || snapshot.ownerActive || snapshot.quietHours || !snapshot.networkAvailable) return emptyList()
        val shop = scope() ?: return emptyList()
        val now = System.currentTimeMillis()
        val local = device()
        for (campaign in store.campaigns()) {
            if (campaign.status != PromoteStatus.ACTIVE || campaign.shopScope != shop || campaign.uploadedOffer == null) continue
            val slot = PromoteSchedule.dueSlots(campaign,now,store.claimedIndexes(campaign.id)) {
                it.target.destination == destination && it.target.deviceId == local
            }.firstOrNull() ?: continue
            val payload = JSONObject().put("promote_campaign_id",campaign.id).put("promote_slot_index",slot.index)
                .put("shop_scope",shop)
            when (destination) {
                PromoteDestination.INSTAGRAM -> payload.put("instagram_account",slot.target.targetId)
                PromoteDestination.YOUTUBE -> payload.put("youtube_channel",slot.target.targetId)
                PromoteDestination.WHATSAPP_STATUS -> payload.put("status_media",true)
                else -> error("Unsupported upload queue")
            }
            return listOf(WorkItem(PromoteSchedule.workKey(slot),domain,kind,payload,300.0,
                deadline=slot.scheduledAtMillis+(campaign.durationMillis/campaign.targetAdCount/2).coerceAtMost(1_800_000L),
                urgencyHalfLifeHours=1.0, estimatedScreenSeconds=180,
                requires=setOf(Capability.SCREEN,Capability.NETWORK,Capability.CONSENT_TIER_2),riskTier=RiskTier.MEDIUM))
        }
        return emptyList()
    }
}
