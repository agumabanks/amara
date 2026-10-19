package co.sanaa.agent.core.work.sources

import co.sanaa.agent.core.work.*
import org.json.JSONObject

/** Durable daily group work also catches up after a missed morning wake. */
data class GroupDestination(val id: String, val name: String)

/** A saved schedule cannot move to a different group when labels are renamed or reused. */
object GroupDestinationBinding {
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
) : WorkSource {
    override val domain = Domain.WHATSAPP
    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        if (!enabled() || !snapshot.canSendExternal || snapshot.quietHours) return emptyList()
        val now = System.currentTimeMillis()
        return groups().filter { it.id.isNotBlank() && it.name.isNotBlank() }.distinctBy { it.id }.mapNotNull { group ->
            val paused = isPaused?.invoke(group) ?: false
            val due = (if (paused) recoveryDue?.invoke(group) else null)
                ?: nextDue?.invoke(group)
                ?: (now / (intervalFor(group).coerceIn(60, 10080) * 60_000L))
            if (due > now) return@mapNotNull null
            WorkItem(
                dedupeKey = "${if (paused) "wa-group-recovery" else "wa-group-period"}:$due:${co.sanaa.agent.core.ContentHashing.hash(group.id + ":" + group.name)}",
                domain = domain, kind = WorkKind.WA_BROADCAST,
                payload = JSONObject().put("group_id", group.id).put("group_target", group.name)
                    .put("recovery_check", paused).put("read_only", paused),
                baseValueKes = if (paused) 120.0 else 240.0,
                urgencyHalfLifeHours = 8.0, estimatedScreenSeconds = if (paused) 30 else 60,
                requires = if (paused) setOf(Capability.SCREEN, Capability.NETWORK)
                    else setOf(Capability.SCREEN, Capability.NETWORK, Capability.CONSENT_TIER_2),
                riskTier = if (paused) RiskTier.LOW else RiskTier.MEDIUM,
            )
        }
    }
}
