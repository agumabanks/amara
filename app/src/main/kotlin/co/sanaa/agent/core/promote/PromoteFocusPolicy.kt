package co.sanaa.agent.core.promote

/** New routine ads yield when they could consume a boost slot's account interval.
 * Existing transactions retain their original verification and recovery paths.
 */
object PromoteFocusPolicy {
    // Matches the existing bounded TikTok post execution budget, not a new allowance.
    private const val ROUTINE_POST_BUDGET = 8 * 60_000L

    private fun reservationEnds(campaign: PromoteCampaign, deviceId: String, account: String, now: Long): List<Long> {
        if (campaign.status != PromoteStatus.ACTIVE || campaign.validationError() != null || now >= campaign.endsAtMillis)
            return emptyList()
        val lateWindow = (campaign.durationMillis / campaign.targetAdCount / 2).coerceAtMost(30 * 60_000L)
        return PromoteSchedule.slots(campaign).filter { slot ->
            slot.target.destination == PromoteDestination.TIKTOK && slot.target.deviceId == deviceId &&
                slot.target.targetId.equals(account, true) &&
                now >= slot.scheduledAtMillis - slot.target.minIntervalMillis - ROUTINE_POST_BUDGET &&
                now < slot.scheduledAtMillis + lateWindow
        }.map { it.scheduledAtMillis + lateWindow }
    }

    /** A routine ad that is deliberately deferred must not starve community reading.
     * Real due publications remain covered by the queue and their original transactions. */
    fun communityPostImminent(fixedImminent: Boolean, campaigns: List<PromoteCampaign>, deviceId: String,
        account: String, shopScope: String, now: Long, claimed: (String) -> Set<Int> = { emptySet() }): Boolean {
        if(shopScope.isBlank()) return fixedImminent
        val owned=campaigns.filter { it.shopScope==shopScope && reservationEnds(it,deviceId,account,now).isNotEmpty() }
        if(owned.isEmpty()) return fixedImminent
        return owned.any { campaign ->
            val taken=claimed(campaign.id)
            val late=(campaign.durationMillis/campaign.targetAdCount/2).coerceAtMost(30*60_000L)
            PromoteSchedule.slots(campaign).any { slot -> slot.index !in taken &&
                slot.target.destination==PromoteDestination.TIKTOK && slot.target.deviceId==deviceId && slot.target.targetId.equals(account,true) &&
                slot.scheduledAtMillis<=now+ROUTINE_POST_BUDGET && now<slot.scheduledAtMillis+late }
        }
    }

    fun groupPostingResumesAt(campaigns: List<PromoteCampaign>, deviceId: String, groupId: String,
        shopScope: String, ownedOfferingIds: Set<String>, now: Long, hasExistingTransaction: Boolean = false): Long? {
        if(hasExistingTransaction || shopScope.isBlank() || deviceId.isBlank() || groupId.isBlank()) return null
        return campaigns.filter { it.status==PromoteStatus.ACTIVE && it.shopScope==shopScope &&
            (it.uploadedOffer != null || it.primaryListingId in ownedOfferingIds) && it.validationError()==null && now<it.endsAtMillis }.flatMap { campaign ->
            val late=(campaign.durationMillis/campaign.targetAdCount/2).coerceAtMost(30*60_000L)
            PromoteSchedule.slots(campaign).filter { slot -> slot.target.destination==PromoteDestination.WHATSAPP_GROUPS &&
                slot.target.deviceId==deviceId && slot.target.targetId==groupId &&
                now>=slot.scheduledAtMillis-slot.target.minIntervalMillis-240_000L && now<slot.scheduledAtMillis+late
            }.map { it.scheduledAtMillis+late }
        }.maxOrNull()
    }

    fun pinsTikTokProfile(campaigns: List<PromoteCampaign>, deviceId: String,
        account: String, shopScope: String, now: Long): Boolean =
        deviceId.isNotBlank() && account.isNotBlank() && shopScope.isNotBlank() && campaigns.any { campaign ->
            campaign.status == PromoteStatus.ACTIVE && campaign.shopScope == shopScope &&
                now < campaign.endsAtMillis && campaign.validationError() == null &&
                campaign.targets.any { it.destination == PromoteDestination.TIKTOK && it.deviceId == deviceId &&
                    it.targetId.equals(account, ignoreCase = true) }
        }

    fun candidates(campaigns: List<PromoteCampaign>, deviceId: String, account: String,
        now: Long, hasExistingTransaction: Boolean = false): List<PromoteCampaign> {
        if (hasExistingTransaction || deviceId.isBlank() || account.isBlank()) return emptyList()
        return campaigns.filter { reservationEnds(it, deviceId, account, now).isNotEmpty() }
    }

    /** ownedOfferingIds must come from the freshly verified current-shop catalogue. */
    fun regularPostingResumesAt(campaigns: List<PromoteCampaign>, deviceId: String,
        account: String, ownedOfferingIds: Set<String>, now: Long,
        hasExistingTransaction: Boolean = false): Long? =
        candidates(campaigns, deviceId, account, now, hasExistingTransaction)
            .filter { it.uploadedOffer != null || it.primaryListingId in ownedOfferingIds }
            .flatMap { reservationEnds(it, deviceId, account, now) }.maxOrNull()
}
