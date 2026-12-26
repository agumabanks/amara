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
    val revision: Int = 0,
    val shopScope: String = "",
    val previewHeadline: String = "",
) {
    val endsAtMillis: Long get() = startsAtMillis + durationMillis

    /** Review time does not consume slots. A pause keeps the original schedule. */
    fun forActivation(now: Long): PromoteCampaign = copy(
        status = PromoteStatus.ACTIVE,
        startsAtMillis = if (status == PromoteStatus.DRAFT) maxOf(now, startsAtMillis) else startsAtMillis,
    )

    /**
     * Validate at creation and again before activation. Duration is limited to 30
     * days so an old campaign cannot remain silently active indefinitely.
     */
    fun validationError(): String? = when {
        id.isBlank() || id.length > 100 -> "Campaign needs a valid ID."
        name.isBlank() || name.length > 100 -> "Campaign name must be 1–100 characters."
        primaryListingId.isBlank() -> "Choose a primary product or service from the catalogue."
        supportingListingIds.any(String::isBlank) -> "Supporting listings must have valid catalogue IDs."
        primaryListingId in supportingListingIds -> "The primary listing cannot also be a supporting listing."
        supportingListingIds.distinct().size != supportingListingIds.size -> "Choose each supporting listing only once."
        startsAtMillis <= 0L -> "Choose a valid campaign start time."
        durationMillis !in MIN_DURATION_MILLIS..MAX_DURATION_MILLIS -> "Campaign duration must be between 1 hour and 30 days."
        startsAtMillis > Long.MAX_VALUE - durationMillis -> "Campaign end time is outside the supported range."
        targetAdCount !in 1..MAX_ADS -> "Choose between 1 and $MAX_ADS ads."
        targets.isEmpty() -> "Choose at least one approved posting destination."
        targets.any { it.validationError() != null } -> targets.first { it.validationError() != null }.validationError()
        targets.distinctBy { Triple(it.destination, it.targetId, it.deviceId) }.size != targets.size -> "Choose each posting destination only once."
        (0 until targetAdCount).groupBy { it % targets.size }.any { (targetIndex, slotIndexes) ->
            val required = targets[targetIndex].minIntervalMillis
            slotIndexes.zipWithNext().any { (first, second) -> durationMillis / targetAdCount * (second - first) < required }
        } -> "The requested ad count is too frequent for at least one destination. Extend the campaign or lower the count."
        discount?.validationError() != null -> discount.validationError()
        widgets.size > MAX_WIDGETS -> "A campaign can include at most $MAX_WIDGETS ad widgets."
        widgets.any { it.validationError() != null } -> widgets.first { it.validationError() != null }.validationError()
        else -> null
    }

    // Older saved schedules may have unused selections. Keep them readable.
    fun selectionError(): String? = when {
        targets.size > targetAdCount -> "Schedule at least one ad per selected group."
        supportingListingIds.size > targetAdCount / 4 -> "Every fourth ad can feature one supporting listing."
        else -> null
    }

    companion object {
        const val MAX_ADS = 100
        const val MAX_WIDGETS = 12
        const val MIN_DURATION_MILLIS = 60 * 60 * 1000L
        const val MAX_DURATION_MILLIS = 30 * 24 * 60 * 60 * 1000L
    }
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
        startsAtMillis != null && startsAtMillis <= 0L -> "Discount start time is invalid."
        endsAtMillis != null && endsAtMillis <= 0L -> "Discount end time is invalid."
        startsAtMillis != null && endsAtMillis != null && endsAtMillis <= startsAtMillis -> "Discount must end after it starts."
        else -> null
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
        val interval = campaign.durationMillis / campaign.targetAdCount
        val targets = campaign.targets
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

    fun deadline(campaign: PromoteCampaign, slot: PromoteSlot): Long =
        slot.scheduledAtMillis + (campaign.durationMillis / campaign.targetAdCount / 2).coerceAtMost(30 * 60_000L)

    fun isOpen(campaign: PromoteCampaign, slot: PromoteSlot, nowMillis: Long): Boolean =
        campaign.status == PromoteStatus.ACTIVE && nowMillis >= slot.scheduledAtMillis &&
            nowMillis < deadline(campaign, slot) && nowMillis < campaign.endsAtMillis

    fun dueSlots(
        campaign: PromoteCampaign,
        nowMillis: Long,
        alreadyClaimedIndexes: Set<Int> = emptySet(),
        eligible: (PromoteSlot) -> Boolean = { true },
    ): List<PromoteSlot> {
        if (campaign.status != PromoteStatus.ACTIVE || nowMillis < campaign.startsAtMillis || nowMillis >= campaign.endsAtMillis) return emptyList()
        val all = slots(campaign)
        val next = all.firstOrNull { slot ->
            isOpen(campaign, slot, nowMillis) && slot.index !in alreadyClaimedIndexes && eligible(slot)
        } ?: return emptyList()
        // At most one slot is released on a work-loop pass. Missed slots cannot
        // accumulate into a burst when a device reconnects after being offline.
        return listOf(next)
    }
}
