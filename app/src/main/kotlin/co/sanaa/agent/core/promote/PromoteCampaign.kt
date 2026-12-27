package co.sanaa.agent.core.promote

/**
 * A scheduled promotion of one catalogue listing. The primary listing remains the
 * hero of every creative. Supporting listings can be included occasionally, but
 * never replace the campaign's primary item.
 *
 * This is the campaign contract shared by the owner UI, creative builder and
 * channel work sources. Dispatchers must still apply each channel's own consent,
 * cadence and delivery verification rules before publishing a slot.
 */
data class PromoteCampaign(
    val id: String,
    val name: String,
    val primaryListingId: String,
    val supportingListingIds: List<String> = emptyList(),
    val startsAtMillis: Long,
    val durationMillis: Long,
    val targetAdCount: Int,
    /** Each target is an exact approved audience/channel bound to its sending device. */
    val targets: List<PromoteTarget>,
    val discount: PromoteDiscount? = null,
    val widgets: List<PromoteWidget> = emptyList(),
    val status: PromoteStatus = PromoteStatus.DRAFT,
    val createdAtMillis: Long = System.currentTimeMillis(),
    /** New boosts are explicitly bound to their creating shop. Legacy history stays unchanged. */
    val shopScope: String = "",
    val startOnActivation: Boolean = false,
    val primaryTitle: String = "",
    val primaryImageUrl: String = "",
    val uploadedOffer: UploadedOffer? = null,
) {
    val endsAtMillis: Long get() = startsAtMillis + durationMillis

    /** Validate fields needed for a durable draft; does not assert it can run now. */
    /** Drafts retain the owner's requested settings even when current limits make
     * the schedule impossible to activate. Activation re-runs [validationError]. */
    fun draftValidationError(): String? = when {
        id.isBlank() || id.length > 100 -> "Campaign needs a valid ID."
        name.isBlank() || name.length > 100 -> "Campaign name must be 1–100 characters."
        uploadedOffer != null && (!uploadedOffer.valid() || primaryListingId.isNotEmpty() || supportingListingIds.isNotEmpty()) -> "Invalid uploaded offer."
        uploadedOffer == null && primaryListingId.isBlank() -> "Choose a primary product or service from the catalogue."
        supportingListingIds.any(String::isBlank) -> "Supporting listings must have valid catalogue IDs."
        primaryListingId in supportingListingIds -> "The primary listing cannot also be a supporting listing."
        supportingListingIds.distinct().size != supportingListingIds.size -> "Choose each supporting listing only once."
        startsAtMillis <= 0L -> "Choose a valid campaign start time."
        durationMillis !in MIN_DURATION_MILLIS..MAX_DURATION_MILLIS -> "Campaign duration must be between 1 hour and 30 days."
        startsAtMillis > Long.MAX_VALUE - durationMillis -> "Campaign end time is outside the supported range."
        targetAdCount !in 1..MAX_ADS -> "Choose between 1 and $MAX_ADS ads."
        targets.any { it.validationError() != null } -> targets.first { it.validationError() != null }.validationError()
        targets.distinct().size != targets.size -> "Choose each posting destination only once."
        discount?.validationError() != null -> discount.validationError()
        widgets.size > MAX_WIDGETS -> "A campaign can include at most $MAX_WIDGETS ad widgets."
        widgets.any { it.validationError() != null } -> widgets.first { it.validationError() != null }.validationError()
        else -> null
    }

    /** Full posting feasibility check. Duration is capped at 30 days so an old
     * campaign cannot remain silently active indefinitely. */
    fun validationError(): String? {
        draftValidationError()?.let { return it }
        if (targets.isEmpty()) return "Choose at least one approved posting destination before activation."
        return if ((0 until targetAdCount).groupBy { it % targets.size }.any { (targetIndex, slotIndexes) ->
            val required = targets[targetIndex].minIntervalMillis
            slotIndexes.zipWithNext().any { (first, second) -> durationMillis / targetAdCount * (second - first) < required }
        }) "The requested ad count is too frequent for at least one destination. Extend the campaign, lower the count, or add more ready destinations."
        else null
    }

    companion object {
        const val MAX_ADS = 100
        const val MAX_WIDGETS = 12
        const val MIN_DURATION_MILLIS = 60 * 60 * 1000L
        const val MAX_DURATION_MILLIS = 30 * 24 * 60 * 60 * 1000L
    }
}

data class UploadedOffer(val id: String, val originalDigest: String, val portraitDigest: String,
    val mime: String, val caption: String, val studioRevision: Long, val shortDigest: String = "", val statusDigest:String=originalDigest) {
    fun valid() = id.matches(Regex("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) &&
        (shortDigest.isEmpty() || shortDigest.matches(Regex("[a-f0-9]{64}"))) &&
        listOf(originalDigest,portraitDigest,statusDigest).all { it.matches(Regex("[a-f0-9]{64}")) } &&
        mime in setOf("image/jpeg","image/png","image/webp","video/mp4") && caption.isNotBlank() && studioRevision >= 0
}

enum class PromoteDestination { WHATSAPP_GROUPS, WHATSAPP_STATUS, TIKTOK, YOUTUBE, INSTAGRAM }
enum class PromoteStatus { DRAFT, ACTIVE, PAUSED, COMPLETED, CANCELLED }

data class PromoteTarget(
    val destination: PromoteDestination,
    /** Stable saved group/account identifier, never a display name alone. */
    val targetId: String,
    val deviceId: String,
    /** Copied from the destination's saved cadence when the campaign is created. */
    val minIntervalMillis: Long = 60 * 60 * 1000L,
) {
    fun validationError(): String? = when {
        targetId.isBlank() || targetId.length > 240 -> "A destination needs a stable saved target ID."
        deviceId.isBlank() || deviceId.length > 160 -> "A destination needs a stable sending device ID."
        minIntervalMillis !in 60 * 1000L..PromoteCampaign.MAX_DURATION_MILLIS -> "Destination posting interval is outside the supported range."
        else -> null
    }
}

data class PromoteDiscount(
    val label: String,
    val amount: String,
    val startsAtMillis: Long? = null,
    val endsAtMillis: Long? = null,
) {
    fun validationError(): String? = when {
        label.isBlank() || label.length > 80 -> "Discount label must be 1–80 characters."
        amount.isBlank() || amount.length > 40 -> "Add a discount amount or offer."
        invalidPercentage(amount) -> "Discount percentage must be between 0% and 100%."
        startsAtMillis != null && startsAtMillis <= 0L -> "Discount start time is invalid."
        endsAtMillis != null && endsAtMillis <= 0L -> "Discount end time is invalid."
        startsAtMillis != null && endsAtMillis != null && endsAtMillis <= startsAtMillis -> "Discount must end after it starts."
        else -> null
    }

    companion object {
        private val percentage = Regex("(?<![\\d.])([0-9]{1,3}(?:\\.[0-9]+)?)\\s*%")

        /** Reject an impossible percentage before it can enter preview or dispatch copy. */
        private fun invalidPercentage(value: String): Boolean =
            percentage.findAll(value).any { it.groupValues[1].toDoubleOrNull()?.let { amount -> amount !in 0.0..100.0 } == true }
    }
}

/** A bounded, typed widget rather than arbitrary injected ad markup. */
data class PromoteWidget(val type: Type, val value: String) {
    enum class Type { PRICE, DISCOUNT, CALL_TO_ACTION, WHATSAPP, LOCATION, FEATURE }

    fun validationError(): String? = when {
        value.isBlank() -> "${type.name.lowercase().replace('_', ' ')} widget needs a value."
        value.length > 240 -> "Widget text must be 240 characters or fewer."
        else -> null
    }
}

data class PromoteSlot(
    val campaignId: String,
    val index: Int,
    val scheduledAtMillis: Long,
    val primaryListingId: String,
    val supportingListingId: String?,
    val target: PromoteTarget,
    /** Stable seed for deterministic template and copy variation on retries. */
    val creativeVariant: Int,
)

object PromoteSchedule {
    /**
     * Divide the selected window into equal slots. The first slot starts at the
     * campaign start and the final slot remains strictly before its end. A slot's
     * key is stable across device restarts, so a retry cannot become a new ad.
     */
    fun slots(campaign: PromoteCampaign): List<PromoteSlot> {
        require(campaign.validationError() == null) { campaign.validationError().orEmpty() }
        return assignments(campaign)
    }

    /** Preview even cadence-blocked drafts without granting them dispatchable slots. */
    internal fun assignments(campaign: PromoteCampaign): List<PromoteSlot> {
        val targets = campaign.targets
        if (targets.isEmpty() || campaign.targetAdCount !in 1..PromoteCampaign.MAX_ADS) return emptyList()
        val interval = campaign.durationMillis / campaign.targetAdCount
        return (0 until campaign.targetAdCount).map { index ->
            // Mix supporting items on at most one in four creatives, keeping the
            // primary listing in every slot as the campaign's featured item.
            val support = campaign.supportingListingIds.takeIf { it.isNotEmpty() }
                ?.takeIf { (index + 1) % 4 == 0 }
                ?.let { it[((index + 1) / 4 - 1) % it.size] }
            PromoteSlot(
                campaignId = campaign.id,
                index = index,
                scheduledAtMillis = campaign.startsAtMillis + index * interval,
                primaryListingId = campaign.primaryListingId,
                supportingListingId = support,
                target = targets[index % targets.size],
                creativeVariant = index,
            )
        }
    }

    /** Stable queue identity used by channel adapters for duplicate prevention. */
    fun workKey(slot: PromoteSlot): String {
        return "promote:${slot.campaignId}:${slot.index}:${slot.target.destination.name.lowercase()}:${slot.target.targetId}"
    }

    fun claimWindowMillis(campaign: PromoteCampaign): Long =
        (campaign.durationMillis / campaign.targetAdCount / 2).coerceAtMost(30 * 60_000L)

    fun nextOpenOrUpcoming(campaign: PromoteCampaign, now: Long, claimed: Set<Int>): PromoteSlot? {
        if (campaign.status != PromoteStatus.ACTIVE || campaign.endsAtMillis <= now || campaign.validationError() != null) return null
        val window = claimWindowMillis(campaign)
        return slots(campaign).firstOrNull { it.index !in claimed && now - it.scheduledAtMillis < window }
    }

    fun dueSlots(
        campaign: PromoteCampaign,
        nowMillis: Long,
        alreadyClaimedIndexes: Set<Int> = emptySet(),
        eligible: (PromoteSlot) -> Boolean = { true },
    ): List<PromoteSlot> {
        if (campaign.status != PromoteStatus.ACTIVE || nowMillis < campaign.startsAtMillis || nowMillis >= campaign.endsAtMillis) return emptyList()
        val all = slots(campaign)
        val next = all.firstOrNull { slot ->
            val lateWindow = claimWindowMillis(campaign)
            slot.scheduledAtMillis <= nowMillis && nowMillis - slot.scheduledAtMillis < lateWindow &&
                slot.index !in alreadyClaimedIndexes && eligible(slot)
        } ?: return emptyList()
        // At most one slot is released on a work-loop pass. Missed slots cannot
        // accumulate into a burst when a device reconnects after being offline.
        return listOf(next)
    }
}
