package co.sanaa.agent.core.work.sources

import co.sanaa.agent.core.work.Capability
import co.sanaa.agent.core.work.Domain
import co.sanaa.agent.core.work.RiskTier
import co.sanaa.agent.core.work.WorkItem
import co.sanaa.agent.core.work.WorkKind
import co.sanaa.agent.core.work.WorkSource
import co.sanaa.agent.core.work.WorldSnapshot
import org.json.JSONObject

/** One durable media-Status opportunity per interval; never proposes through an uncertain send. */
class WhatsAppStatusSource(
    private val enabled: () -> Boolean,
    private val intervalMinutes: () -> Int,
    private val latestAttemptAt: () -> Long,
    private val hasUnresolvedEffect: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
    private val hasPending: () -> Boolean = { false },
) : WorkSource {
    override val domain = Domain.WHATSAPP

    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        if (!enabled() || !snapshot.canSendExternal || snapshot.quietHours || hasUnresolvedEffect() || hasPending()) return emptyList()
        val interval = intervalMinutes().coerceIn(10, 10080).toLong() * 60_000L
        val at = now()
        if (at < latestAttemptAt() + interval) return emptyList()
        return listOf(WorkItem(
            dedupeKey = "wa-media-status:${at / interval}",
            domain = domain,
            kind = WorkKind.WA_BROADCAST,
            payload = JSONObject().put("status_media", true),
            baseValueKes = 180.0,
            urgencyHalfLifeHours = 8.0,
            estimatedScreenSeconds = 75,
            requires = setOf(Capability.SCREEN, Capability.NETWORK, Capability.CONSENT_TIER_2),
            riskTier = RiskTier.MEDIUM,
        ))
    }
}
