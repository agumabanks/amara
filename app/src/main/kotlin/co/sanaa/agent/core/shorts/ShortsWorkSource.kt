package co.sanaa.agent.core.shorts

import android.content.Context
import co.sanaa.agent.core.work.*

class ShortsWorkSource(private val context: Context) : WorkSource {
    override val domain = Domain.YOUTUBE
    override suspend fun proposeDeadlineWork(snapshot: WorldSnapshot): List<WorkItem> =
        if (!snapshot.ownerActive && !snapshot.quietHours &&
            co.sanaa.agent.core.AgentRuntime.get(context).dailyPosting.mode("youtube") == "daily")
            propose(snapshot) else emptyList()
    override suspend fun propose(snapshot: WorldSnapshot): List<WorkItem> {
        val settings = ShortsSettings(context)
        val blockers = WorkBlockers(context)
        if (!settings.enabled) {
            blockers.reconcileYouTubeAlerts(enabled = false, reviewed = false, priorUploadHeld = false)
            return emptyList()
        }
        if (!snapshot.networkAvailable) return emptyList()
        // Exact receipt reconciliation uses public evidence and does not upload.
        // Keep it available while the owner review pauses new uploads.
        if (java.io.File(context.filesDir, "youtube-shared-claims").listFiles().orEmpty().any { file ->
                runCatching {
                    org.json.JSONObject(file.readText()).optString("state") !in setOf("VERIFIED", "NOT_DISPATCHED", "DENIED")
                }.getOrDefault(false)
            }) YouTubeProofRecoveryWorker.enqueue(context)
        if (!snapshot.canSendExternal) return emptyList()
        val policy = YouTubePolicyGuard(context).observe(co.sanaa.agent.core.AgentRuntime.get(context).actions)
        if(policy != YouTubePolicyStore.State.OWNER_REVIEWED) {
            val detected = policy == YouTubePolicyStore.State.DETECTED
            val reason = if (detected) "POLICY_STATE_DETECTED" else "POLICY_STATE_UNKNOWN"
            WorkQueue(context).use { it.parkYouTubePolicy(reason) }
            settings.status("$reason: Owner policy review required; existing jobs remain parked")
            val channel = settings.channel.ifBlank { "the destination channel" }
            val message = if (detected) "YouTube reported an upload restriction for $channel."
                else "Upload eligibility for $channel needs an owner review."
            blockers.flag("youtube-policy", "YouTube upload eligibility", message, ownerAction = true,
                action = "Check the channel in YouTube Studio, then use Amara Settings → YouTube Shorts → Review YouTube upload eligibility.",
                failureClass = "POLICY_BLOCKED", repeatAlert = false)
            return emptyList()
        }
        if (!ShortsMediaPolicy.validHandle(settings.channel) || !settings.audioCleared) {
            settings.status("Choose the destination channel and confirm soundtrack permission in Settings")
            return emptyList()
        }
        val prefs = context.getSharedPreferences("youtube_shorts", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val runtime=co.sanaa.agent.core.AgentRuntime.get(context)
        val daily=runtime.dailyPosting.mode("youtube")=="daily"
        val receipts = runtime.memory.allSideEffectTransactions()
        val nextAt = ShortsCadence.nextAt(receipts, settings.channel, settings.intervalMinutes, prefs.getLong("next_at", 0))
        if (!daily && now < nextAt) {
            settings.status("Next YouTube opportunity after ${java.time.Instant.ofEpochMilli(nextAt).atZone(settings.zone)}")
            return emptyList()
        }
        val attempts = ShortsCadence.dailyDispatches(receipts, settings.channel, now, settings.zone)
        if (attempts >= settings.dailyCap) {
            settings.status("RATE_CAP: Daily Shorts cap reached; waiting for tomorrow")
            WorkBlockers(context).flag("youtube-rate-cap", "YouTube daily cap", "RATE_CAP: Local account daily cap reached",
                action="Wait for the next eligible day. This does not release policy holds or retry uncertain content.",failureClass="POLICY_BLOCKED")
            return emptyList()
        }
        WorkBlockers(context).clear("youtube-rate-cap","Local YouTube receipt count is below the current daily cap")
        // Keep proposals local even when Terminal is refreshing its signed lease.
        // ShortsPublisher rechecks the exact fresh shop before preparation and upload.
        val proposalAccount=if(daily) runtime.dailyPosting.boundProposalAccount("youtube",settings.channel) else null
        if(daily && proposalAccount==null) {
            settings.status("Open Soko Terminal and save the daily schedule for this channel to verify its shop")
            return emptyList()
        }
        val shopScope = proposalAccount?.shop ?: co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(context)
            ?: run { settings.status("Waiting for an observed signed Soko Terminal shop before planning"); return emptyList() }
        if(runtime.activityCycle.enabled && !daily) {
            val key="youtube-original:${settings.channel.lowercase()}:$shopScope:${now/(settings.intervalMinutes.coerceAtLeast(10)*60_000L)}"
            return listOf(WorkItem(key,domain,WorkKind.YOUTUBE_SHORT_PUBLISH,
                org.json.JSONObject().put("catalogue_cycle",true).put("source_post_key",key)
                    .put("youtube_channel",settings.channel).put("shop_scope",shopScope),
                baseValueKes=220.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=180,
                requires=setOf(Capability.SCREEN,Capability.NETWORK,Capability.CONSENT_TIER_2),riskTier=RiskTier.MEDIUM))
        }
        val next = ShortsQueue(context).use {
            // Export inspects recent profile posts; choose recent reviewed artwork before old backlog.
            it.nextForShop(shopScope, co.sanaa.agent.modules.AmaraAdSpec.VERSION, newestFirst = true)
        } ?: run {
            settings.status("Waiting for a verified TikTok source using the current reviewed artwork")
            return emptyList()
        }
        ShortsMediaPolicy.priorDispatch(next.first, receipts)?.let { prior ->
            ShortsQueue(context).use { it.update(next.first,
                if(prior.state==co.sanaa.agent.core.SideEffectState.VERIFIED) "VERIFIED" else "UNCERTAIN",
                "Prior upload receipt recovered; automatic replay blocked") }
            return emptyList()
        }
        val recovery = next.second.optString("shorts_recovery_token").takeIf { it.matches(Regex("[0-9]+")) }
        val key = "youtube:${next.first}:${settings.channel.lowercase()}" + (recovery?.let { ":recovery:$it" } ?: "")
        val slot=if(daily) runtime.dailyPosting.claim(PostingAccount("youtube",settings.channel,shopScope)) ?: return emptyList() else null
        val payload=next.second.put("source_post_key",next.first).put("youtube_channel",settings.channel)
        slot?.bind(payload)
        // Retain the youtube:source: prefix used by crash/replay reconciliation.
        return listOf(WorkItem(if(slot!=null) "$key:daily:${slot.id}:${slot.at}" else key, domain,
            WorkKind.YOUTUBE_SHORT_PUBLISH, payload,
            220.0, deadline=slot?.let { it.at+10*60_000L },urgencyHalfLifeHours=8.0, estimatedScreenSeconds=180,
            requires=setOf(Capability.SCREEN,Capability.NETWORK,Capability.CONSENT_TIER_2),riskTier=RiskTier.MEDIUM))
    }
}
