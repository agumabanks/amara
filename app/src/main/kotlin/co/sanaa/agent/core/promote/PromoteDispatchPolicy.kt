package co.sanaa.agent.core.promote

/** Recheck the owner's current campaign immediately before the final external trigger. */
object PromoteDispatchPolicy {
    fun allows(campaign: PromoteCampaign?, workKey: String): Boolean =
        campaign?.status==PromoteStatus.ACTIVE && (campaign.uploadedOffer == null || System.currentTimeMillis() in campaign.startsAtMillis until campaign.endsAtMillis) && campaign.validationError()==null &&
            PromoteSchedule.slots(campaign).any { PromoteSchedule.workKey(it)==workKey }
}
