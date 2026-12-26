package co.sanaa.agent.core.work.sources

import co.sanaa.agent.core.ChatStore
import co.sanaa.agent.core.work.*

/**
 * WhatsAppFollowUpSource — proposes follow-up work for dormant conversations.
 * Reads from ChatStore to find chats that need re-engagement.
 */
class WhatsAppFollowUpSource(
    private val chatStore: ChatStore,
    private val enabled: () -> Boolean = { true },
    private val dormantDays: () -> Int = { 7 },
    private val coverage: co.sanaa.agent.core.ClientInquiryCoverage? = null,
    private val shopScope: () -> String = { "" },
    private val coverageEnabled: () -> Boolean = enabled,
    private val unfinished: (String, Long) -> UnfinishedWhatsAppRecovery.Candidate? = { _, _ -> null },
) : WorkSource {

    override val domain: Domain = Domain.WHATSAPP

    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        val followUps=enabled()
        val scans=coverageEnabled()
        if ((!followUps && !scans) || !snapshot.networkAvailable || !snapshot.canSendExternal) return emptyList()
        if (snapshot.ownerActive) return emptyList()

        val items = mutableListOf<WorkItem>()
        val scope=runCatching(shopScope).getOrDefault("")
        // No retroactive enrollment from old summaries or another shop.
        val now=System.currentTimeMillis()
        val cutoff = coverage?.sessionCutoff() ?: 0L
        if (cutoff == Long.MAX_VALUE) return emptyList()
        if(followUps)coverage?.expire(scope,now)
        // Decisions and timers live in SQLite. Read the screen only for due recovery
        // or a bounded missed-notification check, never every source proposal.
        val active=(if(scans)coverage?.active(scope,now,cutoff).orEmpty() else emptyList()).filter {
            val interval=if(it.optString("state")=="NEEDS_REPLY") 60_000L else 15*60_000L
            now>=it.optLong("due_at") && now-it.optLong("last_checked")>=interval &&
                (!followUps || coverage?.followUpEligible(it,now)!=true)
        }
        val old=if(scans && (active.isEmpty() || now/60_000L%2L==0L)) unfinished(scope,now) else null
        if(old!=null) items.add(WorkItem(
            dedupeKey="wa-unfinished-scan:"+co.sanaa.agent.core.ContentHashing.hash(old.key)+":"+now/(15*60_000L),
            domain=Domain.WHATSAPP,kind=WorkKind.INTERNAL_HEALTH_CHECK,
            payload=org.json.JSONObject().put("unfinished_whatsapp_source",old.key).put("shop_scope",scope),
            baseValueKes=250.0,urgencyHalfLifeHours=0.25,estimatedScreenSeconds=20,
            requires=setOf(Capability.SCREEN,Capability.NETWORK),deadline=now+120_000L))
        if(active.isNotEmpty() && old==null) {
            val minute=System.currentTimeMillis()/60_000L
            val lead=active.first()
            items.add(WorkItem(dedupeKey="wa-coverage-scan:$scope:$minute",domain=Domain.WHATSAPP,
                kind=WorkKind.INTERNAL_HEALTH_CHECK,payload=org.json.JSONObject().put("client_coverage_scan",true)
                    .put("chat_key",lead.getString("chat_key")).put("shop_scope",scope),
                baseValueKes=250.0,urgencyHalfLifeHours=0.25,estimatedScreenSeconds=20,
                requires=setOf(Capability.SCREEN,Capability.NETWORK),deadline=System.currentTimeMillis()+120_000L))
        }
        val due=(if(followUps)coverage?.due(scope,now,cutoff).orEmpty() else emptyList()).filter { coverage?.followUpEligible(it,now)==true }
        for (lead in due.take(3)) {
            val chatKey=lead.getString("chat_key")
            val stage = chatStore.getStage(chatKey)
            if (stage == "CONFIRMED" || stage == "DORMANT") continue

            val summary = chatStore.getSummary(chatKey) ?: continue

            items.add(WorkItem(
                dedupeKey = "wa-lead:${co.sanaa.agent.core.ContentHashing.hash(chatKey)}:${lead.getString("source_key")}:${lead.optInt("followups")}",
                domain = Domain.WHATSAPP,
                kind = WorkKind.WA_FOLLOWUP,
                payload = org.json.JSONObject()
                    .put("target", chatKey)
                    .put("shop_scope",scope).put("coverage_source",lead.getString("source_key"))
                    .put("expected_last_reply",lead.getString("last_reply"))
                    .put("expected_followups",lead.optInt("followups"))
                    .put("summary", summary)
                    .put("stage", stage),
                baseValueKes = WorkScorer.defaultBaseValue(WorkKind.WA_FOLLOWUP),
                urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.WA_FOLLOWUP),
                estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.WA_FOLLOWUP),
                requires = setOf(Capability.SCREEN, Capability.NETWORK, Capability.GROQ, Capability.CONSENT_TIER_2),
                riskTier = WorkScorer.defaultRiskTier(WorkKind.WA_FOLLOWUP),
            ))
        }

        return items
    }
}

/**
 * SokoWorkSource — proposes Soko Terminal audits and discovered work.
 * Proposes cheap audit items that, when executed, emit more specific work.
 */
class SokoWorkSource(
    private val enabled: () -> Boolean = { true },
    private val managerAvailable: () -> Boolean = { true },
) : WorkSource {

    override val domain: Domain = Domain.SOKO

    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        if (!enabled() || !snapshot.networkAvailable) return emptyList()

        val items = mutableListOf<WorkItem>()
        if(managerAvailable()) items.add(WorkItem(dedupeKey="manager-orders-${System.currentTimeMillis()/(15*60_000L)}",
            domain=Domain.INTERNAL,kind=WorkKind.MARKET_ANALYSIS,payload=org.json.JSONObject().put("manager_orders",true),
            baseValueKes=220.0,urgencyHalfLifeHours=0.5,estimatedScreenSeconds=30,requires=setOf(Capability.SCREEN,Capability.NETWORK)))


        // Propose an audit every 4 hours
        val lastAuditKey = "soko-audit-${System.currentTimeMillis() / (4 * 3600000)}"
        items.add(WorkItem(
            dedupeKey = lastAuditKey,
            domain = Domain.SOKO,
            kind = WorkKind.SOKO_AUDIT,
            payload = org.json.JSONObject(),
            baseValueKes = WorkScorer.defaultBaseValue(WorkKind.SOKO_AUDIT),
            urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.SOKO_AUDIT),
            estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.SOKO_AUDIT),
            requires = setOf(Capability.SCREEN, Capability.NETWORK),
            riskTier = WorkScorer.defaultRiskTier(WorkKind.SOKO_AUDIT),
        ))

        // Propose inventory check every 8 hours
        val inventoryCheckKey = "soko-inventory-${System.currentTimeMillis() / (8 * 3600000)}"
        items.add(WorkItem(
            dedupeKey = inventoryCheckKey,
            domain = Domain.SOKO,
            kind = WorkKind.SOKO_INVENTORY_CHECK,
            payload = org.json.JSONObject(),
            baseValueKes = WorkScorer.defaultBaseValue(WorkKind.SOKO_INVENTORY_CHECK),
            urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.SOKO_INVENTORY_CHECK),
            estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.SOKO_INVENTORY_CHECK),
            requires = setOf(Capability.SCREEN, Capability.NETWORK),
            riskTier = WorkScorer.defaultRiskTier(WorkKind.SOKO_INVENTORY_CHECK),
        ))

        return items
    }
}

/**
 * TikTokWorkSource — proposes TikTok comment replies and post publishing.
 */
class TikTokWorkSource(
    private val enabled: () -> Boolean = { false },
    private val intervalMinutes: () -> Long = { 240 },
    private val alwaysOn: () -> Boolean = { false },
    private val commentsEnabled: () -> Boolean = { true },
    private val nextPostAt: (() -> Long)? = null,
    private val ownerClosed: (String) -> Boolean = { false },
    private val skipOwnerClosedOpportunity: (String, Long) -> Unit = { _, _ -> },
    private val dailyMode: () -> Boolean = { false },
    private val dailyPost: suspend () -> WorkItem? = { null },
    private val fixedPayload: () -> org.json.JSONObject = { org.json.JSONObject() },
    private val communityIntervalMinutes: () -> Long = { 30L },
) : WorkSource {

    override val domain: Domain = Domain.TIKTOK
    override suspend fun proposeDeadlineWork(snapshot: WorldSnapshot): List<WorkItem> =
        if (enabled() && snapshot.networkAvailable && !snapshot.ownerActive && !snapshot.quietHours)
            if (dailyMode()) listOfNotNull(dailyPost()) else propose(snapshot).filter { it.kind == WorkKind.TIKTOK_POST_PUBLISH }
        else emptyList()

    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        if (!enabled() || !snapshot.networkAvailable || snapshot.ownerActive) return emptyList()

        val items = mutableListOf<WorkItem>()
        val hour = snapshot.currentHour

        // Bounded interaction/research pulse every 30 minutes during owner-enabled hours
        if (commentsEnabled() && (alwaysOn() || !snapshot.quietHours)) {
            val commentCheckKey = "tiktok-comments-${System.currentTimeMillis() / (communityIntervalMinutes().coerceIn(10,480) * 60000)}"
            items.add(WorkItem(
                dedupeKey = commentCheckKey,
                domain = Domain.TIKTOK,
                kind = WorkKind.TIKTOK_COMMENT_REPLY,
                payload = org.json.JSONObject().put("owner_always_on", alwaysOn()),
                baseValueKes = WorkScorer.defaultBaseValue(WorkKind.TIKTOK_COMMENT_REPLY),
                urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.TIKTOK_COMMENT_REPLY),
                estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.TIKTOK_COMMENT_REPLY),
                requires = setOf(Capability.SCREEN, Capability.NETWORK),
                riskTier = WorkScorer.defaultRiskTier(WorkKind.TIKTOK_COMMENT_REPLY),
            ))
        }

        if (!snapshot.shopPlanningAvailable) return items
        // The owner's selected cadence is honored all day only under the explicit
        // always-on switch; otherwise it is restricted to the peak window.
        if (dailyMode()) {
            if (!snapshot.quietHours) dailyPost()?.let(items::add)
        } else if (alwaysOn() || !snapshot.quietHours) {
            val intervalMs = intervalMinutes().coerceIn(10, 480) * 60_000L
            val due = nextPostAt?.invoke()
            if (due != null && System.currentTimeMillis() < due) return items
            val postKey = due?.let { "tiktok-due-$it" }
                ?: "tiktok-post-${System.currentTimeMillis() / intervalMs}"
            // Closed and completed entries remain as evidence, including when a process
            // dies between queue completion and its cadence callback.
            // Without settling the cadence, that same key is deduped forever and
            // the scheduler wakes on time but can never enqueue another post.
            if (due != null && ownerClosed(postKey)) {
                skipOwnerClosedOpportunity(postKey, intervalMinutes())
                return items
            }
            items.add(WorkItem(
                dedupeKey = postKey,
                domain = Domain.TIKTOK,
                kind = WorkKind.TIKTOK_POST_PUBLISH,
                payload = fixedPayload().put("owner_always_on", alwaysOn()),
                baseValueKes = WorkScorer.defaultBaseValue(WorkKind.TIKTOK_POST_PUBLISH),
                deadline = TikTokCadence.fixedOpportunityExpiresAt(postKey, intervalMinutes()),
                urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.TIKTOK_POST_PUBLISH),
                estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.TIKTOK_POST_PUBLISH),
                requires = setOf(Capability.SCREEN, Capability.NETWORK, Capability.GROQ, Capability.CONSENT_TIER_2),
                riskTier = WorkScorer.defaultRiskTier(WorkKind.TIKTOK_POST_PUBLISH),
            ))
        }

        return items
    }
}

/**
 * InternalSource — proposes internal maintenance tasks.
 * Reconciliation, briefing prep, ledger compaction, health checks.
 */
class InternalSource(
    private val morningBroadcastEnabled: () -> Boolean = { false },
    private val broadcastTime: () -> String = { "07:00" },
    private val configSyncEnabled: () -> Boolean = { false },
    private val memoryBackupEnabled: () -> Boolean = { false },
) : WorkSource {

    override val domain: Domain = Domain.INTERNAL

    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        val items = mutableListOf<WorkItem>()
        val hour = snapshot.currentHour

        if (snapshot.networkAvailable && (configSyncEnabled() || memoryBackupEnabled())) {
            val syncKey = "internal-config-sync-${System.currentTimeMillis() / (12 * 3_600_000L)}"
            items.add(WorkItem(
                dedupeKey = syncKey,
                domain = Domain.INTERNAL,
                kind = WorkKind.INTERNAL_CONFIG_SYNC,
                payload = org.json.JSONObject(),
                baseValueKes = WorkScorer.defaultBaseValue(WorkKind.INTERNAL_CONFIG_SYNC),
                urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.INTERNAL_CONFIG_SYNC),
                estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.INTERNAL_CONFIG_SYNC),
                requires = setOf(Capability.NETWORK),
                riskTier = WorkScorer.defaultRiskTier(WorkKind.INTERNAL_CONFIG_SYNC),
            ))
        }

        val broadcastHour = runCatching { java.time.LocalTime.parse(broadcastTime()).hour }.getOrDefault(7)
        if (morningBroadcastEnabled() && snapshot.canSendExternal && hour == broadcastHour) {
            items.add(WorkItem(
                dedupeKey = "morning-broadcast-${java.time.LocalDate.now()}",
                domain = Domain.WHATSAPP,
                kind = WorkKind.WA_BROADCAST,
                payload = org.json.JSONObject().put("run_module", true),
                baseValueKes = WorkScorer.defaultBaseValue(WorkKind.WA_BROADCAST),
                urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.WA_BROADCAST),
                estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.WA_BROADCAST),
                requires = setOf(Capability.SCREEN, Capability.NETWORK, Capability.GROQ, Capability.CONSENT_TIER_2),
                riskTier = WorkScorer.defaultRiskTier(WorkKind.WA_BROADCAST),
            ))
        }

        // Health check every 30 minutes
        val healthKey = "internal-health-${System.currentTimeMillis() / 1800000}"
        items.add(WorkItem(
            dedupeKey = healthKey,
            domain = Domain.INTERNAL,
            kind = WorkKind.INTERNAL_HEALTH_CHECK,
            payload = org.json.JSONObject(),
            baseValueKes = WorkScorer.defaultBaseValue(WorkKind.INTERNAL_HEALTH_CHECK),
            urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.INTERNAL_HEALTH_CHECK),
            estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.INTERNAL_HEALTH_CHECK),
            requires = emptySet(),
            riskTier = WorkScorer.defaultRiskTier(WorkKind.INTERNAL_HEALTH_CHECK),
        ))

        // Internal planning still enters the shared safety, queue, scoring, and learning path.
        val commercialKey = "commercial-cycle-${System.currentTimeMillis() / (4 * 3_600_000L)}"
        items.add(WorkItem(
            dedupeKey = commercialKey,
            domain = Domain.INTERNAL,
            kind = WorkKind.INTERNAL_COMMERCIAL_CYCLE,
            payload = org.json.JSONObject(),
            baseValueKes = WorkScorer.defaultBaseValue(WorkKind.INTERNAL_COMMERCIAL_CYCLE),
            urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.INTERNAL_COMMERCIAL_CYCLE),
            estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.INTERNAL_COMMERCIAL_CYCLE),
            requires = emptySet(),
            riskTier = WorkScorer.defaultRiskTier(WorkKind.INTERNAL_COMMERCIAL_CYCLE),
        ))

        // Reconciliation every 6 hours
        if (hour in listOf(0, 6, 12, 18)) {
            val reconKey = "internal-recon-${System.currentTimeMillis() / (6 * 3600000)}"
            items.add(WorkItem(
                dedupeKey = reconKey,
                domain = Domain.INTERNAL,
                kind = WorkKind.INTERNAL_RECONCILIATION,
                payload = org.json.JSONObject(),
                baseValueKes = WorkScorer.defaultBaseValue(WorkKind.INTERNAL_RECONCILIATION),
                urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.INTERNAL_RECONCILIATION),
                estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.INTERNAL_RECONCILIATION),
                requires = emptySet(),
                riskTier = WorkScorer.defaultRiskTier(WorkKind.INTERNAL_RECONCILIATION),
            ))
        }

        // Briefing prep every morning
        if (hour == broadcastHour) {
            val briefingKey = "internal-briefing-${System.currentTimeMillis() / 86400000}"
            items.add(WorkItem(
                dedupeKey = briefingKey,
                domain = Domain.INTERNAL,
                kind = WorkKind.INTERNAL_BRIEFING_PREP,
                payload = org.json.JSONObject(),
                baseValueKes = WorkScorer.defaultBaseValue(WorkKind.INTERNAL_BRIEFING_PREP),
                urgencyHalfLifeHours = WorkScorer.defaultHalfLife(WorkKind.INTERNAL_BRIEFING_PREP),
                estimatedScreenSeconds = WorkScorer.defaultScreenSeconds(WorkKind.INTERNAL_BRIEFING_PREP),
                requires = emptySet(),
                riskTier = WorkScorer.defaultRiskTier(WorkKind.INTERNAL_BRIEFING_PREP),
            ))
        }

        return items
    }
}
