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
            .filter { it.primaryListingId in ownedOfferingIds }
            .flatMap { reservationEnds(it, deviceId, account, now) }.maxOrNull()
}
