package co.sanaa.agent.core.work.sources

import co.sanaa.agent.core.work.*
import org.json.JSONObject

/** Durable daily group work also catches up after a missed morning wake. */
data class GroupDestination(val id: String, val name: String)

/** A saved schedule cannot move to a different group when labels are renamed or reused. */
object GroupDestinationBinding {
    fun currentPeriod(key: String, id: String, target: String, due: Long): Boolean =
        key == "wa-group-period:$due:" + co.sanaa.agent.core.ContentHashing.hash("$id:$target")

    fun matches(savedId: String, savedName: String, current: List<GroupDestination>): Boolean =
        savedId.isNotBlank() && savedName.isNotBlank() &&
            current.filter { it.name == savedName }.singleOrNull()?.id == savedId
}

/**
 * WG-04: Coalesced group work source.
 * Separates promotion attempts from read-only recovery checks.
 * A stable due time coalesces repeated proposals; only the executor may clear a hold.
 */
class WhatsAppGroupSource(
    private val enabled: () -> Boolean,
    private val groups: () -> List<GroupDestination>,
    private val dayKey: () -> String = { java.time.LocalDate.now().toString() },
    private val intervalFor: (GroupDestination) -> Int = { 1440 },
    private val nextDue: ((GroupDestination) -> Long)? = null,
    private val recoveryDue: ((GroupDestination) -> Long)? = null,
    private val isPaused: ((GroupDestination) -> Boolean)? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val settledSchedule: (String, GroupDestination) -> Boolean = { _, _ -> false },
    private val scheduleReviewAt: (GroupDestination) -> Long = { 0L },
    private val lastAccountReview: () -> Long = { 0L },
    private val alwaysOn: () -> Boolean = { false },
) : WorkSource {
    override val domain = Domain.WHATSAPP
    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        if (!enabled() || !snapshot.networkAvailable || snapshot.ownerActive || (snapshot.quietHours && !alwaysOn())) return emptyList()
        val now = clock()
        return groups().filter { it.id.isNotBlank() && it.name.isNotBlank() &&
            !co.sanaa.agent.actions.WhatsAppReservedGroupTarget.matches(it.name) }.distinctBy { it.id }.mapNotNull { group ->
            val paused = isPaused?.invoke(group) ?: false
            val due = (if (paused) recoveryDue?.invoke(group) else null)
                ?: nextDue?.invoke(group)
                ?: (now / (intervalFor(group).coerceIn(10, 10080) * 60_000L))
            if (due > now) return@mapNotNull null
            val identityHash=co.sanaa.agent.core.ContentHashing.hash(group.id + ":" + group.name)
            val originalKey="wa-group-period:$due:$identityHash"
            val scheduleReview=!paused && settledSchedule(originalKey,group)
            val reviewAt=if(scheduleReview) scheduleReviewAt(group) else 0L
            if(scheduleReview && reviewAt>now) return@mapNotNull null
            val readOnly=paused || scheduleReview
            // The old inspection stays held. A fresh, read-only inspection after
            // account review must not collide with its key. Send keys never change.
            val reviewSuffix = if (readOnly) lastAccountReview().takeIf { it > 0L }
                ?.let { ":reviewed:$it" }.orEmpty() else ""
            WorkItem(
                dedupeKey = if(scheduleReview) "wa-group-schedule-review:$due:$reviewAt:$identityHash$reviewSuffix"
                    else "${if (paused) "wa-group-recovery" else "wa-group-period"}:$due:$identityHash$reviewSuffix",
                domain = domain, kind = WorkKind.WA_BROADCAST,
                payload = JSONObject().put("group_id", group.id).put("group_target", group.name)
                    .put("recovery_check", readOnly).put("read_only", readOnly)
                    .put("owner_always_on", alwaysOn())
                    .put("schedule_reassessment",scheduleReview)
                    .also { if(scheduleReview) it.put("schedule_original_key",originalKey).put("schedule_original_due",due) },
                baseValueKes = if (readOnly) 120.0 else 240.0,
                urgencyHalfLifeHours = 8.0, estimatedScreenSeconds = if (readOnly) 30 else 60,
                requires = if (readOnly) setOf(Capability.SCREEN, Capability.NETWORK)
                    else setOf(Capability.SCREEN, Capability.NETWORK, Capability.CONSENT_TIER_2),
                riskTier = if (readOnly) RiskTier.LOW else RiskTier.MEDIUM,
            )
        }
    }
}
