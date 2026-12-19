package co.sanaa.agent.modules

import kotlinx.coroutines.sync.withLock
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.api.BackendSync
import co.sanaa.agent.api.GroqClient
import co.sanaa.agent.api.ModuleResult
import co.sanaa.agent.core.ModuleStateStore
import co.sanaa.agent.notifications.NotificationReporter
import co.sanaa.agent.services.AgentService
import co.sanaa.agent.core.knowledge.ConnectivityMonitor

class AgentHealthMonitor(
    private val context: Context, private val groq: GroqClient,
    private val backend: BackendSync, private val accessibility: AccessibilityActions,
    private val state: ModuleStateStore, private val reporter: NotificationReporter,
    /** Periodic retention enforcement over the owner-configured window. */
    private val memory: co.sanaa.agent.core.AmaraMemory? = null,
    private val retentionDays: () -> Int = { 90 },
    /** Safe callbacks supplied by the runtime; neither changes system settings. */
    private val selfHeal: () -> Unit = {},
    private val managerReport: (String, String) -> Boolean = { _, _ -> false },
    private val loopDiagnostics: () -> Map<String, Any> = { emptyMap() },
    private val scheduleBlockers: () -> List<String> = { emptyList() },
    private val reconcile: () -> Unit = {},
    private val governorDashboard: () -> Map<String, Any> = { emptyMap() },
    private val pendingWorkCount: () -> Int? = { null },
    private val businessProgress: (Long) -> List<Map<String, Any>> = { emptyList() },
    private val backgroundReport: (Map<String, Any>) -> Unit = {},
) {
    private val alertDelivery = HealthAlertDelivery(context)
    fun acknowledgeAlerts() {
        val reasons = (snapshot()["blockers"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        alertDelivery.record(reasons)
    }
    private val issueHistory = HealthIssueHistory(context)
    private val sweepMutex = kotlinx.coroutines.sync.Mutex()
    private val backendReadiness = co.sanaa.agent.core.BackendReadiness(context)
    private val healthPrefs = context.getSharedPreferences("operational_health", Context.MODE_PRIVATE)

    /** Owner-facing snapshot. It records observed facts and never implies delivery. */
    fun snapshot(now: Long = System.currentTimeMillis()): Map<String, Any> {
        val network = ConnectivityMonitor(context).getCurrentState()
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val batteryPaused = co.sanaa.agent.core.work.BatteryWorkHold(context).observe(batteryPercent)
        val charging = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) in setOf(
            BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_STATUS_FULL,
        )
        val loop = loopDiagnostics()
        val startedAt = loop["startedAt"] as? Long ?: 0L
        val lastCycleAt = loop["lastCycleAt"] as? Long ?: 0L
        val loopStale = startedAt > 0L && (loop["jobActive"] == false || now - maxOf(lastCycleAt, startedAt) > LOOP_STALE_MS)
        val progress = businessProgress(now)
        val governor = governorDashboard()
        val openBreakers = (governor["openBreakers"] as? List<*>)
            ?.mapNotNull { it as? String }
            .orEmpty()
        val inboundReserveLeft = (governor["inboundReserveSecondsRemaining"] as? Number)?.toInt() ?: 0
        val screenUsed = (governor["screenSecondsToday"] as? Number)?.toInt() ?: 0
        val screenLimit = ((governor["screenLimitMinutes"] as? Number)?.toInt() ?: 90) * 60
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
        val backendStatus = backendReadiness.snapshot()
        val groqRateLimit = groq.rateLimitStatus()
        val publishingPaused = co.sanaa.agent.core.CreativeQualityHold(context).active
        val youtube = co.sanaa.agent.core.shorts.ShortsSettings(context)
        val youtubeConfigured = isInstalled("com.google.android.youtube") &&
            co.sanaa.agent.core.shorts.ShortsMediaPolicy.validHandle(youtube.channel)
        val youtubePolicyState = when {
            !youtube.enabled -> "DISABLED"
            !youtubeConfigured -> "NOT_CONFIGURED"
            else -> co.sanaa.agent.core.shorts.YouTubePolicyStore(context).state().name
        }
        val youtubeReceiptHeld = youtube.enabled && youtubeConfigured && memory?.let {
            co.sanaa.agent.core.shorts.ShortsManagement.hasBlockingReceipt(context, it, youtube.channel)
        } == true
        co.sanaa.agent.core.work.WorkBlockers(context).reconcileYouTubeAlerts(
            youtube.enabled, youtubePolicyState in setOf("OWNER_REVIEWED", "NOT_CONFIGURED"), youtubeReceiptHeld || memory == null,
        )
        val blockers = buildList {
            if (co.sanaa.agent.actions.WhatsAppSessionGuard.held(context)) add(co.sanaa.agent.actions.WhatsAppSessionGuard.REASON)
            progress.filter { it["status"] in setOf("STALLED", "NEEDS_OWNER", "CLOCK_CHANGED") }.forEach {
                add("${it["channel"]}${it["destination"]?.toString()?.takeIf(String::isNotBlank)?.let { name -> " ($name)" }.orEmpty()}: ${if (it["status"] == "CLOCK_CHANGED") "device clock changed; progress timing needs review" else
                    "expected work has no verified result for ${it["eligibleMinutesWithoutResult"]} eligible minutes. " +
                    if (it["status"] == "NEEDS_OWNER") "Owner attention required; recovery has not proven a result." else "Safe recovery is being requested."}")
            }
            if (backendStatus["state"] in setOf("DNS_FAILED", "UNAVAILABLE", "SERVER_ERROR"))
                add(backendStatus["detail"].toString())
            if (!co.sanaa.agent.core.OwnerPower(context).isOn()) add("Amara is off by owner request; work is held until turned on")
            if (!groq.hasConfiguredKey()) add("No Groq credential is configured; model work is unavailable")
            if (publishingPaused) add(co.sanaa.agent.core.CreativeQualityHold.REASON)
            if (youtubePolicyState in setOf("UNKNOWN", "DETECTED"))
                add("YouTube: owner review of the configured channel's upload restrictions is required in Settings; old parked uploads remain held")
            if (groqRateLimit["allRateLimited"] == true)
                add("All configured Groq keys are rate-limited; work that needs AI is waiting for a retry")
            addAll(scheduleBlockers())
            val config = co.sanaa.agent.core.SecureConfig(context)
            val instagram=co.sanaa.agent.core.instagram.InstagramSettings(context)
            if(instagram.enabled && !co.sanaa.agent.core.instagram.InstagramSettings.validAccount(instagram.account)) add("Instagram: choose the exact account in Settings")
            memory?.let { ledger ->
                if(instagram.enabled && ledger.unresolvedSideEffectTransactions(co.sanaa.agent.core.CapabilityIds.POST_INSTAGRAM).any { !co.sanaa.agent.core.OwnerBacklogArchive(context).contains(it) })
                    add("Instagram: earlier publication is unconfirmed; inspect the configured account before retrying")
                if (config.whatsAppStatusEnabled && ledger.unresolvedSideEffectTransactions(co.sanaa.agent.core.CapabilityIds.POST_WHATSAPP_MEDIA_STATUS).any { !co.sanaa.agent.core.OwnerBacklogArchive(context).contains(it) })
                    add("WhatsApp Status: an earlier publication is uncertain. Inspect My Status and match the saved caption; keep its receipt held until resolved.")
                if (config.tikTokStoriesEnabled && ledger.unresolvedSideEffectTransactions(co.sanaa.agent.core.CapabilityIds.POST_TIKTOK_STORY).any { !co.sanaa.agent.core.OwnerBacklogArchive(context).contains(it) })
                    add("TikTok Stories: an earlier Story was tapped but not confirmed. Inspect the selected account's Story or archive and match the content before another attempt.")
            }
            if (youtubeReceiptHeld)
                add("YouTube: an earlier upload on ${youtube.channel} still needs verification. Check the channel's content list before another upload.")
            (loop["blockers"] as? List<*>)?.filterIsInstance<Map<*, *>>()?.forEach { issue ->
                val reason = issue["reason"]?.toString().orEmpty()
                val id = issue["id"]?.toString().orEmpty()
                val duplicatedYouTubeAlert = id == "youtube-policy" ||
                    id.startsWith("failure:YOUTUBE_SHORT_PUBLISH:") &&
                    (reason in setOf("POLICY_STATE_UNKNOWN", "POLICY_STATE_DETECTED") ||
                        reason.startsWith("A previous YouTube upload on this channel is unconfirmed."))
                if (!InquiryHealth.historical(issue,now) && !duplicatedYouTubeAlert && reason.isNotBlank() && issue["managerReport"] != true)
                    add("${issue["task"] ?: "Work"}: $reason")
            }
            val permissions = co.sanaa.agent.permissions.SelfHealingPermissionManager(context)
            for (check in listOf(permissions.diagnoseOverlay(), permissions.diagnoseBattery(),
                permissions.diagnoseNotificationAccess(), permissions.diagnoseNotificationPermission())) {
                if (check.status != co.sanaa.agent.permissions.PermissionStatus.READY) add("${check.label}: ${check.description}")
            }
            if (!isInstalled("com.soko24.soko_seller_terminal")) add("Soko Seller Terminal is not installed")
            if (!network.validated) add(if (network.state == ConnectivityMonitor.ConnectivityState.OFFLINE) "No internet connection" else "Internet connection is limited")
            if (batteryPaused) add(if (batteryPercent >= 0)
                "Battery is $batteryPercent%; screen work is paused until charge rises above 15%"
                else "Battery reading is unavailable; the prior low-battery pause remains until a valid reading rises above 15%")
            if (!batteryPaused && !charging && batteryPercent in 16..20) add("Battery is low; connect power before work pauses at 15%")
            storageBlocker()?.let(::add)
            if (screenLimit - screenUsed < 180) add("Daily screen budget has less than three minutes left; scheduled screen work is waiting for renewal")
            if (governor["state"] == "HALTED") add("Autonomy is halted; owner review is required")
            if (keyguard.isKeyguardLocked) add("Lock screen is showing; scheduled screen work is waiting for unlock")
            if (!accessibility.isAvailable()) add("Phone control is unavailable")
            if (!isServiceRunning()) add("Amara background service is not running")
            if ((loop["lastSummary"] as? String)?.startsWith("Loop recovery waiting") == true) add(loop["lastSummary"].toString())
            if (loopStale) add("Autonomous loop has not completed a cycle recently")
            if (openBreakers.isNotEmpty()) add("Scheduled work is cooling down: ${openBreakers.joinToString()}")
            if (inboundReserveLeft == 0 && screenUsed >= screenLimit)
                add("The inbound reply reserve has been used; new customer replies remain queued until the normal phone-time budget renews")
        }
        val remote = co.sanaa.agent.core.SecureConfig(context)
        return mapOf(
            "nightlyDoctor" to co.sanaa.agent.core.work.NightlyDoctorCleanup.diagnostics(context),
            "backend" to backendStatus, "issueHistory" to issueHistory.rows(), "lastCheckAt" to healthPrefs.getLong("last_at",0L), "checkIntervalMinutes" to 30,
            "historicalInquiryNotices" to InquiryHealth.retained(loop,now).size,
            "healthy" to blockers.isEmpty(), "blockers" to blockers, "network" to network.state.name,
            "transport" to network.transportType, "batteryPercent" to batteryPercent, "batteryPaused" to batteryPaused,
            "charging" to charging,
            "groqRateLimit" to groqRateLimit,
            "adPublishingPaused" to publishingPaused,
            "youtubePolicyState" to youtubePolicyState,
            "accessibilityBound" to accessibility.isAvailable(), "serviceRunning" to isServiceRunning(),
            "ownerAlert" to mapOf("attemptedAt" to healthPrefs.getLong("last_owner_alert_at", 0L),
                "status" to (healthPrefs.getString("last_owner_alert_key", null)?.let { memory?.findSideEffectTransaction(it)?.state?.name }
                    ?: healthPrefs.getString("last_owner_alert_status", "NOT_REQUESTED").orEmpty())),
            "businessProgress" to progress, "loop" to loop, "governor" to governor, "pendingWorkCount" to (runCatching { pendingWorkCount() }.getOrNull() ?: "unknown"), "updatedAt" to now,
            "remoteCommandRevision" to remote.remoteCommandRevision, "remoteWorkPaused" to remote.remoteWorkPaused,
            "systemLockout" to remote.systemLockout,
        )
    }

    suspend fun run(): ModuleResult = sweepMutex.withLock {
        if (!co.sanaa.agent.core.OwnerPower(context).isOn()) { businessProgress(System.currentTimeMillis()); return@withLock ModuleResult(NAME, true, "Amara is off; recovery and manager messages are held") }
        reconcile()
        val now = System.currentTimeMillis()
        val snapshot = snapshot(now)
        val blockers = (snapshot["blockers"] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        val checks = linkedMapOf(
            // A validated Android network is the connectivity signal. Do not make a
            // paid model ping every thirty minutes just to test the internet.
            "Internet" to (snapshot["network"] == ConnectivityMonitor.ConnectivityState.ONLINE.name),
            "Groq intelligence configured" to groq.hasConfiguredKey(),
            "Accessibility service" to accessibility.isAvailable(),
            "Soko Seller Terminal installed" to isInstalled("com.soko24.soko_seller_terminal"),
            "foreground service" to isServiceRunning(),
        )
        // Retention policy enforcement: records beyond the owner's window are pruned
        // on every health sweep (production call site for pruneExpiredData).
        runCatching { memory?.pruneExpiredData(retentionDays()) }
        // Durable-failure observability: send/model failure receipts are surfaced to
        // the owner every sweep instead of sitting unseen in SQLite (production call
        // sites for recentFailures and recentBrainFailures). Counts inform the report;
        // they do not by themselves flip the verdict because each module already owns
        // its own truthful success/failure state.
        val dayAgo = System.currentTimeMillis() - FAILURE_LOOKBACK_MS
        val actionFailures24h = runCatching { memory?.recentFailures(50).orEmpty().count { it.createdAt >= dayAgo } }.getOrDefault(0)
        val brainFailures24h = runCatching { memory?.recentBrainFailures(50).orEmpty().count { it.createdAt >= dayAgo } }.getOrDefault(0)
        if (checks["foreground service"] == false) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, AgentService::class.java)) }
            kotlinx.coroutines.delay(1_000)
            checks["foreground service"] = isServiceRunning()
        }
        var recoveryRequested = false
        // A stale loop can be safely nudged. Permission, battery, and network
        // blockers are only surfaced; Amara never tries to bypass them.
        if (blockers.any { it.contains("loop", true) || it.contains("background service") || it.contains("expected work has no verified result") } &&
            now - healthPrefs.getLong("last_recovery_at", 0L) >= 5 * 60_000L) {
            healthPrefs.edit().putLong("last_recovery_at", now).apply()
            recoveryRequested = runCatching { selfHeal() }.isSuccess
            co.sanaa.agent.core.EvaluationJournal(context).record("health_recovery_requested")
        }
        issueHistory.observe(blockers + InquiryHealth.retained(snapshot["loop"] as? Map<*,*> ?: emptyMap<String,Any>(),now), now, recoveryRequested)
        // Cloud configuration and telemetry are requested after the local sweep.
        val after=snapshot()
        val currentBlockers=(after["blockers"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        issueHistory.observe(currentBlockers + InquiryHealth.retained(after["loop"] as? Map<*,*> ?: emptyMap<String,Any>(),after["updatedAt"] as Long), System.currentTimeMillis())
        checks["Groq intelligence configured"]=groq.hasConfiguredKey()
        checks["foreground service"]=isServiceRunning()
        val failed = (checks.filterValues { !it }.keys + currentBlockers).distinct()
        val failureNote = if (actionFailures24h + brainFailures24h > 0) {
            "; $actionFailures24h action failure(s) and $brainFailures24h model failure(s) recorded in the last 24h"
        } else ""
        val summary = (if (failed.isEmpty()) "All agent health checks are green" else "Needs attention: ${failed.joinToString()}") + failureNote
        if (failed.isEmpty()) state.success(NAME) else state.failure(NAME, summary)
        val distribution = co.sanaa.agent.core.SecureConfig(context)
        co.sanaa.agent.core.EvaluationJournal(context).record("operational_health",
            fields = org.json.JSONObject().put("healthy", failed.isEmpty())
                .put("historical_inquiry_notices",after["historicalInquiryNotices"]).put("blocker_count", currentBlockers.size).put("network", after["network"])
                .put("battery_percent", after["batteryPercent"])
                .put("whatsapp_automation_enabled", distribution.whatsAppAutomationEnabled)
                .put("whatsapp_inbound_enabled", distribution.whatsAppInboundEnabled)
                .put("whatsapp_status_enabled", distribution.whatsAppStatusEnabled)
                .put("whatsapp_groups_enabled", distribution.whatsAppGroupsEnabled)
                .put("tiktok_posting_enabled", distribution.tikTokTestMode)
                .put("tiktok_social_enabled", distribution.tikTokSocialEnabled)
                .put("tiktok_stories_enabled", distribution.tikTokStoriesEnabled)
                .put("loop_stale", currentBlockers.any { it.contains("loop", true) }))
        val operationalSummary = currentBlockers.joinToString("; ").ifBlank { "No operational blockers" }
        healthPrefs.edit().putString("last_summary", operationalSummary).putLong("last_at", System.currentTimeMillis()).apply()
        alertDelivery.reconcile(currentBlockers)
        // The account hold has its own one-per-episode local notification. Never
        // ask the unavailable WhatsApp account to deliver its own recovery alert.
        val newAlerts = alertDelivery.due(currentBlockers.filterNot { it == co.sanaa.agent.actions.WhatsAppSessionGuard.REASON }, now, ALERT_INTERVAL_MS)
        if (newAlerts.isNotEmpty() && shouldAlert(now = System.currentTimeMillis(), signature = alertSignature(newAlerts))) {
            reporter.report("Amara needs attention", operationalSummary, NotificationReporter.Priority.ACTION_NEEDED)
            val source = "operational:${now / ALERT_INTERVAL_MS}:${co.sanaa.agent.core.ContentHashing.hash(alertSignature(currentBlockers))}"
            val body = co.sanaa.agent.core.work.ManagerReportWork.blockerMessage(newAlerts, recoveryRequested)
            val key = co.sanaa.agent.core.work.ManagerReportWork.from(co.sanaa.agent.core.SecureConfig(context).managerWhatsApp, source, body)?.dedupeKey
            val admitted = !co.sanaa.agent.actions.WhatsAppSessionGuard.held(context) &&
                runCatching { managerReport(source, body) }.getOrDefault(false)
            healthPrefs.edit().putLong("last_owner_alert_at", now).putString("last_owner_alert_key", key)
                .putString("last_owner_alert_status", if (admitted) "QUEUED_NOT_VERIFIED" else if(co.sanaa.agent.core.SecureConfig(context).managerWhatsApp.isBlank()) "DISABLED_BY_OWNER" else "NOT_ADMITTED_CHECK_CONFIGURATION").commit()
            if(admitted) alertDelivery.recordAdmitted(newAlerts)
            alertDelivery.recordAttempt(newAlerts, now)
        }
        backgroundReport(after)
        if (currentBlockers.isEmpty()) healthPrefs.edit().remove("alert_signature").apply()
        ModuleResult(NAME, failed.isEmpty(), summary, failed.takeIf { it.isNotEmpty() }?.joinToString())
    }

    private fun isInstalled(packageName: String): Boolean = context.packageManager.getLaunchIntentForPackage(packageName) != null

    private fun storageBlocker(): String? = runCatching {
        val stats = android.os.StatFs(context.filesDir.absolutePath)
        val total = stats.totalBytes
        val free = stats.availableBytes
        val reserve = co.sanaa.agent.actions.AdaptiveMediaStorage.budget(total, free, 0L).reserve
        if (total > 0 && free <= reserve) {
            "Storage is at the device reserve; safe cleanup runs automatically. New media needs free space above ${reserve / co.sanaa.agent.actions.AdaptiveMediaStorage.MIB} MiB. Active and uncertain publication evidence is retained."
        } else null
    }.getOrNull()

    // Battery readings and counters change frequently; alert on the condition,
    // not every percentage point. Epoch in the work key permits later reminders.
    private fun alertSignature(blockers: List<String>): String =
        blockers.map { it.replace(Regex("\\d+"), "#") }.sorted().joinToString("|")

    private fun shouldAlert(now: Long, signature: String): Boolean {
        val conditionKey = "alert_condition:" + co.sanaa.agent.core.ContentHashing.hash(signature)
        val lastConditionAt = healthPrefs.getLong(conditionKey, 0L)
        val lastAnyAt = healthPrefs.getLong("alert_at", 0L)
        // Flapping connectivity must not reset another condition's cooldown.
        if (lastConditionAt > 0 && now >= lastConditionAt && now - lastConditionAt < ALERT_INTERVAL_MS) return false
        if (lastAnyAt > 0 && now >= lastAnyAt && now - lastAnyAt < ALERT_INTERVAL_MS) return false
        healthPrefs.edit().putLong(conditionKey, now).putLong("alert_at", now).apply()
        return true
    }

    @Suppress("DEPRECATION")
    private fun isServiceRunning(): Boolean = (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
        .getRunningServices(Int.MAX_VALUE).any { it.service.className == AgentService::class.java.name }

    companion object {
        const val NAME = "health_monitor"
        private const val FAILURE_LOOKBACK_MS = 24 * 60 * 60 * 1000L
        private const val LOOP_STALE_MS = 45 * 60 * 1000L
        private const val ALERT_INTERVAL_MS = 2 * 60 * 60 * 1000L
    }
}
