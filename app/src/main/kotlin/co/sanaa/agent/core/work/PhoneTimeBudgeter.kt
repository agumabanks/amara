package co.sanaa.agent.core.work

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import co.sanaa.agent.core.DeviceActivityMonitor
import java.time.Duration
import java.time.LocalTime

/**
 * Monitors owner presence using layered detection (cheapest first).
 * 
 * Layer 1: screen on + unlocked → owner holding phone
 * Locked or non-interactive means the owner is not actively using the phone.
 * Unlocked + interactive means Amara must yield immediately.
 */
class OwnerPresenceMonitor(
    private val context: Context,
    private val foregroundPackage: () -> String? = { null },
) {

    enum class OwnerPresence { ACTIVE, IDLE_SHORT, IDLE_LONG, ASLEEP }

    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    private var automationForeground: String? = null
    private var observedForeground: String? = null
    private var foregroundChangedAt: Long = 0L

    fun rememberAutomationForeground() {
        automationForeground = foregroundPackage()
    }

    /**
     * Check if the owner is currently active.
     */
    fun isOwnerActive(): Boolean {
        if(co.sanaa.agent.core.UiStartupWindow.active()) return true
        val recentInteraction = DeviceActivityMonitor.isUserLikelyActive()
        if (recentInteraction) automationForeground = null
        val currentPackage = foregroundPackage()
        val now = android.os.SystemClock.elapsedRealtime()
        if (currentPackage != observedForeground) {
            observedForeground = currentPackage
            foregroundChangedAt = now
        }
        return screenIndicatesOwnerActive(
            interactive = powerManager.isInteractive,
            deviceLocked = keyguardManager.isDeviceLocked,
            recentHumanInteraction = recentInteraction,
            foregroundPackage = currentPackage,
            agentPackage = context.packageName,
            automationOwnsForeground = currentPackage != null && currentPackage == automationForeground,
            foregroundIdle = currentPackage != null && now - foregroundChangedAt >= 30_000L,
        )
    }

    fun idleRemainingMillis():Long = maxOf(DeviceActivityMonitor.idleRemainingMillis(),
        if(observedForeground!=null && observedForeground!=context.packageName && observedForeground!=automationForeground)
            (30_000L-(android.os.SystemClock.elapsedRealtime()-foregroundChangedAt)).coerceAtLeast(0L) else 0L)

    /**
     * Get current owner presence state.
     */
    fun getPresence(): OwnerPresence {
        if (isOwnerActive()) return OwnerPresence.ACTIVE

        // Check if asleep (after 22:00 and no activity for 45+ min)
        val hour = java.time.LocalTime.now().hour
        if (hour >= 22 || hour < 6) {
            val lastActive = getLastActiveTime()
            if (lastActive != null && Duration.between(
                    java.time.Instant.ofEpochMilli(lastActive).atZone(java.time.ZoneId.systemDefault()).toLocalTime(),
                    java.time.Instant.ofEpochMilli(System.currentTimeMillis()).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                ).toMinutes() > 45
            ) {
                return OwnerPresence.ASLEEP
            }
        }

        return OwnerPresence.IDLE_LONG
    }

    private fun getLastActiveTime(): Long? {
        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as android.app.usage.UsageStatsManager
        val now = System.currentTimeMillis()
        val stats = usageStatsManager.queryUsageStats(
            android.app.usage.UsageStatsManager.INTERVAL_DAILY,
            now - 60 * 60 * 1000, // last hour
            now
        )
        return stats?.maxByOrNull { it.lastTimeUsed }?.lastTimeUsed
    }

    companion object {
        /** Pure policy used by device and regression certification. */
        internal fun screenIndicatesOwnerActive(
            interactive: Boolean,
            deviceLocked: Boolean,
            recentHumanInteraction: Boolean = false,
            foregroundPackage: String? = null,
            agentPackage: String = "co.sanaa.agent",
            automationOwnsForeground: Boolean = false,
            foregroundIdle: Boolean = false,
        ): Boolean {
            if (!interactive || deviceLocked) return false
            if (recentHumanInteraction) return true
            if (automationOwnsForeground) return false
            if (foregroundIdle && !foregroundPackage.isNullOrBlank()) return false
            // An awake screen showing Amara is commonly the result of Amara's own
            // scheduled wake. Any other or unreadable foreground stays conservative.
            return foregroundPackage.isNullOrBlank() || foregroundPackage != agentPackage
        }
    }
}

/**
 * Manages phone time budget for Amara's autonomous work.
 * 
 * Default: 90 min/day, spent in discrete sessions based on time of day.
 */
class PhoneTimeBudgeter(
    private val context: Context,
    private val tikTokRemainingSeconds: () -> Int = { 0 },
    private val screenControlAvailable: () -> Boolean = { true },
    private val publishingRemainingSeconds: (WorkItem) -> Int = { 0 },
    private val config: () -> Int = { 90 }, // Keep the legacy trailing-lambda configuration API.
) {
    private val batteryHold = BatteryWorkHold(context)

    /** Read-only budget evidence for the owner UI and durable deferment journal. */
    fun remainingDailySeconds(snapshot: WorldSnapshot): Int =
        ((config() - snapshot.screenMinutesUsedToday) * 60).coerceAtLeast(0)

    fun dailyLimitMinutes(): Int = config().coerceIn(10, 1440)

    data class SessionGrant(
        val maxDurationSeconds: Int,
        val hardStopAt: Long,
        val grantId: String,
    )

    /**
     * Request a session grant based on current conditions.
     * Returns null if no session should be granted.
     */
    fun requestSession(snapshot: WorldSnapshot, bestItem: WorkItem): SessionGrant? {
        val posting=co.sanaa.agent.core.CreativeQualityHold.isAd(bestItem)
        if(posting && !snapshot.networkAvailable) return null
        if (Capability.SCREEN in bestItem.requires && !screenControlAvailable()) return null
        if (batteryHold.observe(snapshot.batteryPercent)) return null
        val remainingSeconds = if (Capability.SCREEN !in bestItem.requires) 300 else if (bestItem.kind == WorkKind.TIKTOK_POST_PUBLISH)
            maxOf(remainingDailySeconds(snapshot), tikTokRemainingSeconds()) else maxOf(remainingDailySeconds(snapshot),publishingRemainingSeconds(bestItem))
        // Customer replies receive one small emergency session after the ordinary
        // daily budget is spent. SafetyGovernor accounts for this reserve durably.
        val inboundReserve = bestItem.kind == WorkKind.WA_REPLY_INBOUND && !bestItem.payload.optBoolean("manager_report") && remainingSeconds < 180
        // Retain the daily-budget reserve boundary; shorter sessions only relax
        // the thermal/battery slice floor, not the governor's daily allowance.
        if (Capability.SCREEN in bestItem.requires && remainingSeconds < 180 && !inboundReserve) return null

        // Base slice by time of day
        val hour = snapshot.currentHour
        val baseSliceSeconds = when {
            bestItem.payload.optBoolean("owner_always_on", false) -> 480
            snapshot.quietHours -> if (Capability.SCREEN !in bestItem.requires && Capability.CONSENT_TIER_2 !in bestItem.requires) 300 else 0
            hour in 6..8 -> 900      // 15 min morning
            hour in 9..16 -> 480     // 8 min steady-state
            hour in 17..20 -> 720    // 12 min evening
            else -> 480 // Owner-configured quiet hours, not a hidden night window.
        }

        // Apply thermal cap
        val ownerAuthorizedOverride = bestItem.payload.optBoolean("owner_canary", false) ||
            bestItem.payload.optBoolean("owner_command", false)
        val thermalMultiplier = if (posting || ownerAuthorizedOverride) 1.0 else when (snapshot.thermalState) {
            ThermalState.NORMAL -> 1.0
            ThermalState.WARM -> 0.5
            ThermalState.HOT -> 0.0
        }

        // Apply battery cap
        val batteryMultiplier = when {
            posting && snapshot.batteryPercent > 15 -> 1.0
            snapshot.batteryPercent > 50 -> 1.0
            snapshot.batteryPercent > 15 -> 0.5
            else -> 0.0
        }

        val sessionLengthSeconds = minOf(
            (baseSliceSeconds * thermalMultiplier * batteryMultiplier).toInt(),
            if (Capability.SCREEN !in bestItem.requires) 300 else if (inboundReserve) 180 else remainingSeconds
        )

        // Short work can fit a thermally reduced session. A fixed three-minute
        // floor starves 45-second replies when warm + half battery yields 120s.
        val minimumSession = bestItem.estimatedScreenSeconds.coerceIn(30, 180)
        if (sessionLengthSeconds < minimumSession) return null

        // Don't grant if owner is active
        if (snapshot.ownerActive) return null

        return SessionGrant(
            maxDurationSeconds = sessionLengthSeconds,
            hardStopAt = System.currentTimeMillis() + (sessionLengthSeconds * 1000L),
            grantId = "grant-${System.currentTimeMillis()}"
        )
    }

    /** Bounded admission scan. Deferred work remains durable and consumes no attempt. */
    fun selectEligible(
        queue: WorkQueue,
        snapshot: WorldSnapshot,
        now: Long = System.currentTimeMillis(),
        successRate: (WorkKind) -> Double = { 0.5 },
        timeFactor: (WorkKind) -> Double = { 1.0 },
        onDeferred: (WorkItem, String) -> Unit = { _, _ -> },
    ): SessionGrant? {
        val excluded = mutableSetOf<String>()
        repeat(50) {
            val item = queue.peekBest(now, excludeKeys = excluded, successRate = successRate, timeFactor = timeFactor) ?: return null
            val grant = requestSession(snapshot, item)
            if (grant != null) return grant
            // A short durable delay removes only this item from admission. Never
            // rearm completed/uncertain effects or suppress its whole work kind.
            excluded.add(item.dedupeKey)
            queue.deferPending(item.dedupeKey, now + 60_000L)
            onDeferred(item, denialReason(snapshot, item))
        }
        return null
    }

    fun denialReason(snapshot: WorldSnapshot, item: WorkItem): String = when {
        Capability.SCREEN in item.requires && !screenControlAvailable() -> "Phone control is disconnected; restore Accessibility before screen work can resume"
        snapshot.ownerActive -> "Phone is in use; waiting for the owner to finish"
        co.sanaa.agent.core.CreativeQualityHold.isAd(item) && !snapshot.networkAvailable -> "Internet unavailable; posting resumes when connected"
        batteryHold.observe(snapshot.batteryPercent) -> "Battery work paused at 15% or below; posting resumes above 15%"
        snapshot.thermalState == ThermalState.HOT && !co.sanaa.agent.core.CreativeQualityHold.isAd(item) && !item.payload.optBoolean("owner_canary") && !item.payload.optBoolean("owner_command") -> "Phone is too hot; waiting for it to cool"
        snapshot.quietHours && !item.payload.optBoolean("owner_always_on") &&
            (Capability.SCREEN in item.requires || Capability.CONSENT_TIER_2 in item.requires) -> "Quiet hours; scheduled screen work will resume afterwards"
        item.kind == WorkKind.TIKTOK_POST_PUBLISH && remainingDailySeconds(snapshot) < 180 && tikTokRemainingSeconds() < 180 ->
            "TikTok posting allowance and shared screen budget have less than three minutes remaining; waiting for daily renewal"
        Capability.SCREEN in item.requires && remainingDailySeconds(snapshot) < 180 && publishingRemainingSeconds(item)<180 && item.kind != WorkKind.WA_REPLY_INBOUND ->
            "Daily screen budget has less than three minutes remaining; waiting for renewal"
        else -> "No safe session available; work remains queued for a later cycle"
    }

    /**
     * Get remaining minutes in the daily budget.
     */
    fun remainingMinutes(screenSecondsUsedToday: Int): Int {
        val dailyBudgetSeconds = config() * 60
        return ((dailyBudgetSeconds - screenSecondsUsedToday) / 60).coerceAtLeast(0)
    }
}
