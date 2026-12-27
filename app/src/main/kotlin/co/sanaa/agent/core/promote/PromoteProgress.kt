package co.sanaa.agent.core.promote

/** Read-only accounting shared by the phone and its scoped outcome events. */
class PromoteProgress private constructor(val outcomes: List<SlotOutcome?>) {
    val planned = outcomes.size
    val verified = outcomes.count { it == SlotOutcome.VERIFIED }
    val uncertain = outcomes.count { it == SlotOutcome.UNCERTAIN }
    val failed = outcomes.count { it == SlotOutcome.FAILED }
    val held = outcomes.count { it == SlotOutcome.HELD }
    val missed = outcomes.count { it == SlotOutcome.MISSED }
    val pending = outcomes.count { it == null || it == SlotOutcome.CLAIMED || it == SlotOutcome.QUEUED }

    companion object {
        fun from(campaign: PromoteCampaign, receipts: List<PromoteSlotReceipt>, now: Long = System.currentTimeMillis()): PromoteProgress {
            val count = campaign.targetAdCount.coerceIn(0, PromoteCampaign.MAX_ADS)
            val stored = receipts.associateBy { it.index }
            val interval = if (count > 0) campaign.durationMillis / count else 0L
            val window = (interval / 2).coerceAtMost(30 * 60_000L)
            val accountsForMisses = campaign.status in setOf(PromoteStatus.ACTIVE, PromoteStatus.PAUSED, PromoteStatus.COMPLETED)
            val stopped = campaign.status == PromoteStatus.CANCELLED
            return PromoteProgress(List(count) { index ->
                val recorded = stored[index]?.outcome
                when {
                    (stopped || campaign.status == PromoteStatus.COMPLETED) &&
                        (recorded == SlotOutcome.CLAIMED || recorded == SlotOutcome.QUEUED) -> SlotOutcome.UNCERTAIN
                    recorded != null -> recorded
                    stopped -> SlotOutcome.HELD
                    accountsForMisses && interval > 0 && now >= campaign.startsAtMillis + index * interval + window -> SlotOutcome.MISSED
                    else -> null
                }
            })
        }
    }
}
