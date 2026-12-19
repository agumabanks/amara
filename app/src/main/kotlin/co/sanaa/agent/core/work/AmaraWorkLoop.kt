package co.sanaa.agent.core.work

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Wake reasons that can rouse the loop from SLEEPING.
 */
sealed class WakeReason {
    data class WhatsAppNotification(val sender: String, val message: String) : WakeReason()
    object ScheduledAlarm : WakeReason()
    object DailyCommercialCycle : WakeReason()
    object NetworkRestored : WakeReason()
    object BatteryCharging : WakeReason()
    data class ExternalEvent(val kind: String, val payload: String) : WakeReason()
}

/**
 * Session execution context.
 */
data class ExecutionSession(
    val grant: PhoneTimeBudgeter.SessionGrant,
    val snapshot: WorldSnapshot,
    val startTimeMs: Long = System.currentTimeMillis(),
)

/**
 * AmaraWorkLoop — the self-directing supervisor coroutine.
 * 
 * State machine: SLEEPING → SENSING → PLANNING → EXECUTING → REPORTING → SLEEPING
 * 
 * The loop sleeps until woken by an event, then:
 * 1. SENSE: reads world state
 * 2. PLAN: discovers work, scores it, checks budget
 * 3. EXECUTE: runs high-value work within budget/safety constraints
 * 4. REPORT: summarizes what was done
 * 
 * Key design: event-wakeable (not polling). Between wake events, it sleeps — zero battery drain.
 */
class AmaraWorkLoop(
    private val queue: WorkQueue,
    private val sources: List<WorkSource>,
    private val budgeter: PhoneTimeBudgeter,
    private val governor: SafetyGovernor,
    private val ownerMonitor: OwnerPresenceMonitor,
    private val executor: WorkExecutor,
    private val executionBoundary: suspend (suspend () -> WorkResult) -> WorkResult = { it() },
    private val onOutcome: (WorkResult) -> Unit = {},
    private val onChosen: (WorkItem, Int) -> Unit = { _, _ -> },
    private val quietHoursStart: () -> String = { "22:00" },
    private val quietHoursEnd: () -> String = { "06:00" },
    private val whatsAppAlwaysOn: () -> Boolean = { false },
    private val tikTokAlwaysOn: () -> Boolean = { false },
    private val learnedTimeFactor: (WorkKind, Int) -> Double = { _, _ -> 1.0 },
    private val scheduledPostImminent: () -> Boolean = { false },
    private val refreshInboundAdmission: () -> Unit = {},
    private val onReport: suspend (WorkReport) -> Unit = {},
    private val onEscalation: suspend (WorkItem, String) -> Unit = { _, _ -> },
    private val inspectionHold: InspectionHold? = null,
    private val observeProgress: () -> Unit = {},
    private val currentShopScope: () -> String,
) {
    private val publicationHolds = PublicationHoldJournal { key, fields ->
        co.sanaa.agent.core.EvaluationJournal(executor.context).record("publication_held_before_queue",key,fields)
    }
    private val wakeSignal = Channel<WakeReason>(Channel.CONFLATED)
    @Volatile private var inspectionUntil = 0L
    fun pauseForInspection(durationMs: Long) {
        inspectionHold?.pause(durationMs)
        inspectionUntil = System.currentTimeMillis() + durationMs.coerceIn(0, 300_000)
    }


    private fun inspectionPaused(): Boolean = inspectionHold?.active() ?: (System.currentTimeMillis() < inspectionUntil)

    /** Local status reads must describe a maintenance pause without releasing it. */
    fun inspectionPauseActive(): Boolean = inspectionPaused()

    fun supervisorRunning(): Boolean = startedAt.get() > 0L && currentState != LoopState.HALTED

    data class WorkReport(
        val itemsExecuted: Int,
        val itemsFailed: Int,
        val itemsDiscovered: Int,
        val screenSecondsUsed: Int,
        val summary: String,
    )

    enum class LoopState { SLEEPING, WAITING, SENSING, PLANNING, EXECUTING, REPORTING, YIELDING, HALTED }

    @Volatile
    private var currentState: LoopState = LoopState.SLEEPING
    private val startedAt = AtomicLong(0L)
    private val lastWakeAt = AtomicLong(0L)
    private val lastCycleAt = AtomicLong(0L)
    private val lastReportAt = AtomicLong(0L)
    private val wakeCount = AtomicLong(0L)
    private val cycleCount = AtomicLong(0L)
    private val executedCount = AtomicLong(0L)
    private val failedCount = AtomicLong(0L)
    private val lastWakeReason = AtomicReference("not_started")
    private val lastSummary = AtomicReference("Waiting for the first autonomous cycle")
    private val waitingReasons = linkedSetOf<String>()
    private val blockers = WorkBlockers(executor.context)
    private val batteryHold = BatteryWorkHold(executor.context)
    private val resumeState = executor.context.getSharedPreferences("owner_resume_recovery", android.content.Context.MODE_PRIVATE)

    /**
     * Main loop entry point. Runs until cancelled.
     */
    suspend fun run(scope: CoroutineScope) {
        startedAt.compareAndSet(0L, System.currentTimeMillis())
        val waitObserver = scope.launch {
            val monitor = ReplyWaitMonitor(executor.context, queue)
            val sampling = ReplyWaitMonitor.Sampling()
            while (isActive) {
                try {
                    val config = co.sanaa.agent.core.SecureConfig(executor.context)
                    val reason = when {
                        !co.sanaa.agent.core.OwnerPower(executor.context).isOn() || config.remoteWorkPaused || config.systemLockout -> "OWNER_PAUSED"
                        ownerMonitor.isOwnerActive() -> "OWNER_ACTIVE"
                        inspectionPaused() -> "INSPECTION_HOLD"
                        !executor.networkAvailable() -> "NETWORK_UNAVAILABLE"
                        currentState == LoopState.EXECUTING -> "DEVICE_BUSY"
                        else -> "ADMISSION_CHECK"
                    }
                    val enabled = config.whatsAppAutomationEnabled && config.whatsAppInboundEnabled
                    if (sampling.due(enabled, android.os.SystemClock.elapsedRealtime())) {
                        monitor.observe(reason, intervalMs = sampling.intervalMs(enabled))
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) {
                    co.sanaa.agent.core.EvaluationJournal(executor.context).record("reply_wait_monitor_failed",
                        fields = org.json.JSONObject().put("error_class", error.javaClass.simpleName))
                }
                delay(5_000)
            }
        }
        try {
        while (scope.isActive && currentState != LoopState.HALTED) {
            try {
                // SLEEPING: wait for a wake event
                currentState = LoopState.WAITING
                waitForWake()
                co.sanaa.agent.core.OwnerDeviceRequest.clear()
                if (inspectionPaused()) {
                    delay(1_000)
                    wake(WakeReason.ScheduledAlarm)
                    continue
                }

                safelyReport { observeProgress() }

                // SENSING: read world state
                currentState = LoopState.SENSING
                if (co.sanaa.agent.core.SecureConfig(executor.context).systemLockout) {
                    lastSummary.set("System lockout is active${co.sanaa.agent.core.SecureConfig(executor.context).systemLockoutReason.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""}.")
                    delay(5_000)
                    continue
                }
                if (!co.sanaa.agent.core.OwnerPower(executor.context).isOn()) {
                    lastSummary.set("Amara is off. Queued work is held until the owner turns me on.")
                    continue
                }
                if (co.sanaa.agent.core.SecureConfig(executor.context).remoteWorkPaused) {
                    lastSummary.set("Work paused by an authorized Cards command; owner controls remain authoritative.")
                    delay(5_000)
                    continue
                }
                val snapshot = sense()
                blockers.refreshBattery()
                val phoneControlBound=co.sanaa.agent.services.AccessibilityAgentService.isBound()
                if(!phoneControlBound) blockers.flag("device:phone_control", "Phone control",
                    "Android disconnected Amara's phone-control service. Screen work cannot run until it reconnects.",true,
                    "Open Phone access and restore the existing Accessibility permission; queued work and receipts are retained.",global=true)
                else blockers.clear("device:phone_control")
                lastCycleAt.set(System.currentTimeMillis())
                cycleCount.incrementAndGet()

                // YIELD: if owner is active, go back to sleep
                if (snapshot.ownerActive) {
                    currentState = LoopState.YIELDING
                    // Read-only eligibility: a held review, disabled channel or future slot
                    // must not tell the owner that relinquishing the phone can run it.
                    DeadlineWorkDiscovery.refreshForOwnerNotice(queue,sources,snapshot)
                    val excluded=mutableSetOf<String>()
                    var screenWorkReady=false
                    repeat(50) {
                        if(!screenWorkReady) {
                            val candidate=queue.peekBest(System.currentTimeMillis(),excludeKeys=excluded)
                            if(candidate!=null) {
                                excluded.add(candidate.dedupeKey)
                                screenWorkReady=Capability.SCREEN in candidate.requires &&
                                    !governor.isKindBreakerOpen(candidate.kind) &&
                                    budgeter.requestSession(snapshot.copy(ownerActive=false),candidate)!=null
                            }
                        }
                    }
                    if(screenWorkReady && phoneControlBound && governor.getState()!=SafetyGovernor.GovernorState.HALTED) {
                        val remaining=ownerMonitor.idleRemainingMillis()
                        co.sanaa.agent.core.OwnerDeviceRequest.waiting(System.currentTimeMillis()+remaining)
                        scope.launch {
                            delay(remaining.coerceIn(1_000L,30_000L))
                            wake(WakeReason.ExternalEvent("owner_handover_check",""))
                        }
                    }
                    lastSummary.set(ownerYieldSummary(phoneControlBound))
                    // Do not lose an inbound wake merely because the owner touched the
                    // phone at that instant. Retry soon; the normal presence guard still
                    // prevents Amara from taking over while the owner remains active.
                    if (queue.allPending().any { it.payload.optBoolean("owner_always_on", false) }) {
                        scope.launch {
                            delay(30_000)
                            wake(WakeReason.ExternalEvent("owner_idle_retry", ""))
                        }
                    }
                    continue
                }

                // Check governor state
                if (governor.getState() == SafetyGovernor.GovernorState.HALTED) {
                    blockers.flag("device:governor", "Autonomy", "The safety governor has halted autonomy.", true,
                        "Open Work and review the safety governor before resuming.", global = true)
                    lastSummary.set("Cycle stopped at the safety governor because autonomy is halted")
                    continue
                }
                blockers.clear("device:governor")
                blockers.clear("device:loop")

                val power = co.sanaa.agent.core.OwnerPower(executor.context)
                val resumedAt = power.lastOnAt()
                if (OwnerResumePolicy.needsCalibration(power.lastOffAt(),resumedAt,resumeState.getLong("calibrated_on_at",0L))) {
                    lastSummary.set("Rechecking work after the owner pause; unconfirmed deliveries remain held")
                    // No editor/back presses: only restore our own app before normal
                    // fresh account/session checks and per-module work discovery.
                    co.sanaa.agent.core.DeviceActivityMonitor.beginAutomation()
                    val returned = try { ReturnToAmara.recover(ownerActive={ownerMonitor.isOwnerActive()},
                        currentPackage={co.sanaa.agent.actions.AccessibilityActions(executor.context).foregroundPackageName()}, agentPackage=executor.context.packageName,
                        launch={val launch=executor.context.packageManager.getLaunchIntentForPackage(executor.context.packageName)
                            if(launch==null) false else { executor.context.startActivity(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));true }},
                        refresh={co.sanaa.agent.services.AccessibilityAgentService.instance?.refreshScreenObservation()},
                        settle={delay(300)}) } finally { co.sanaa.agent.core.DeviceActivityMonitor.endAutomation() }
                    ownerMonitor.rememberAutomationForeground()
                    if(returned==ReturnToAmara.Outcome.OWNER_ACTIVE) {
                        lastSummary.set("Waiting for the owner to finish using the phone before recalibrating")
                        continue
                    }
                    if(returned==ReturnToAmara.Outcome.RETURNED)
                        check(resumeState.edit().putLong("calibrated_on_at",resumedAt).commit())
                    // An unavailable app return cannot block independent work.
                    co.sanaa.agent.core.EvaluationJournal(executor.context).record(
                        if(returned==ReturnToAmara.Outcome.RETURNED) "owner_resume_recalibrated" else "owner_resume_return_unavailable",fields=org.json.JSONObject()
                        .put("pause_duration_ms",(resumedAt-power.lastOffAt()).coerceAtLeast(0L))
                        .put("queued_work",queue.pendingCount()).put("receipts_preserved",true).put("publication_attempted",false))
                }

                // PLANNING: discover work and check budget
                currentState = LoopState.PLANNING
                waitingReasons.clear()
                queue.expireStale(System.currentTimeMillis())
                discoverAndEnqueue(snapshot)
                queue.refreshPendingChannelHours(whatsAppAlwaysOn(), tikTokAlwaysOn())

                // Check if there's anything worth doing
                val now = System.currentTimeMillis()
                val grant = budgeter.selectEligible(
                    queue, snapshot, now,
                    successRate = governor::successRate,
                    timeFactor = { learnedTimeFactor(it, snapshot.currentHour) },
                ) { item, reason ->
                    blockers.deferred(item, reason)
                    waitingReasons.add(reason)
                    lastSummary.set("Waiting: " + waitingReasons.joinToString("; "))
                    co.sanaa.agent.core.EvaluationJournal(executor.context).record("session_budget_deferred", item.dedupeKey,
                        org.json.JSONObject().put("kind", item.kind.name).put("reason", reason)
                            .put("battery_percent", snapshot.batteryPercent).put("thermal", snapshot.thermalState.name)
                            .put("screen_minutes_used_today", snapshot.screenMinutesUsedToday)
                            .put("screen_limit_minutes", budgeter.dailyLimitMinutes())
                            .put("remaining_daily_seconds", budgeter.remainingDailySeconds(snapshot)))
                }
                if (grant == null) {
                    if (waitingReasons.isEmpty()) lastSummary.set(if(queue.pendingCount()>0)
                        "${queue.pendingCount()} queued tasks are waiting for their schedule, permission, or delivery review; other channels continue"
                        else "Cycle completed safely; no eligible work was waiting")
                    continue
                }

                // EXECUTING: run work within budget
                currentState = LoopState.EXECUTING
                val session = ExecutionSession(grant, snapshot)
                val results = executeSession(session, scope)

                // REPORTING: summarize
                currentState = LoopState.REPORTING
                val report = WorkReport(
                    itemsExecuted = results.count { it.status == WorkStatus.DONE },
                    itemsFailed = results.count { it.status == WorkStatus.FAILED },
                    itemsDiscovered = results.sumOf { it.discoveredWork.size },
                    screenSecondsUsed = results.sumOf { it.screenSecondsUsed },
                    summary = buildReportSummary(results),
                )
                onReport(report)
                lastReportAt.set(System.currentTimeMillis())
                executedCount.addAndGet(report.itemsExecuted.toLong())
                failedCount.addAndGet(report.itemsFailed.toLong())
                lastSummary.set(report.summary)

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { blockers.flag("device:loop", "Autonomous loop", "Cycle failed: ${e.javaClass.simpleName}.",
                    action = "Amara will retry in 30 seconds. If this repeats, open Work for inspection.", global = true) }
                lastSummary.set("Loop recovery waiting after ${e.javaClass.simpleName}; retry in 30 seconds")
                co.sanaa.agent.core.EvaluationJournal(executor.context).record("loop_iteration_failed",
                    fields = org.json.JSONObject().put("error_class", e.javaClass.simpleName))
                android.util.Log.e("AmaraWorkLoop", "Loop iteration failed", e)
                delay(30_000) // Wait 30s before retrying
            }
        }
        } finally { waitObserver.cancel() }
    }

    /**
     * Wake the loop from sleep.
     */
    fun wake(reason: WakeReason) {
        lastWakeAt.set(System.currentTimeMillis())
        lastWakeReason.set(reason.toLabel())
        wakeCount.incrementAndGet()
        wakeSignal.trySend(reason)
    }

    /** Wait-free owner-visible proof that the autonomous supervisor is alive. */
    fun idleForQuietMaintenance():Boolean = !ownerMonitor.isOwnerActive() && queue.activeClaimCount(System.currentTimeMillis())==0

    fun diagnostics(): Map<String, Any> {
        blockers.refreshBattery()
        return mapOf(
        "blockers" to blockers.rows(),
        "tikTokPostingRemainingSeconds" to governor.tikTokPostingSecondsRemaining(),
        "tikTokPostingLimitMinutes" to governor.tikTokPostingLimitMinutes(),
        "ownerOn" to co.sanaa.agent.core.OwnerPower(executor.context).isOn(),
        "running" to (co.sanaa.agent.core.OwnerPower(executor.context).isOn() && supervisorRunning()),
        "inspectionHeld" to inspectionPauseActive(),
        "state" to currentState.name,
        "startedAt" to startedAt.get(),
        "lastWakeAt" to lastWakeAt.get(),
        "lastCycleAt" to lastCycleAt.get(),
        "lastReportAt" to lastReportAt.get(),
        "lastWakeReason" to lastWakeReason.get(),
        "wakeCount" to wakeCount.get(),
        "cycleCount" to cycleCount.get(),
        "itemsExecuted" to executedCount.get(),
        "itemsFailed" to failedCount.get(),
        "lastSummary" to lastSummary.get(),
        "sourceCount" to sources.size,
    )
    }

    private suspend fun waitForWake(): WakeReason {
        return withTimeoutOrNull(queue.nextWakeDelayMillis(System.currentTimeMillis())) { wakeSignal.receive() }
            ?: WakeReason.ScheduledAlarm
    }

    private fun WakeReason.toLabel(): String = when (this) {
        is WakeReason.WhatsAppNotification -> "whatsapp_notification"
        WakeReason.ScheduledAlarm -> "scheduled_alarm"
        WakeReason.DailyCommercialCycle -> "commercial_cycle"
        WakeReason.NetworkRestored -> "network_restored"
        WakeReason.BatteryCharging -> "battery_charging"
        is WakeReason.ExternalEvent -> "external:$kind"
    }

    private fun sense(): WorldSnapshot {
        val ownerActive = ownerMonitor.isOwnerActive()
        val powerManager = executor.context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
        val batteryIntent = executor.context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val batteryPct = batteryIntent?.let {
            val level = it.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val scale = it.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        } ?: -1

        val now = java.time.LocalTime.now()
        val hour = now.hour
        val quietStart = runCatching { java.time.LocalTime.parse(quietHoursStart()) }.getOrDefault(java.time.LocalTime.of(22, 0))
        val quietEnd = runCatching { java.time.LocalTime.parse(quietHoursEnd()) }.getOrDefault(java.time.LocalTime.of(6, 0))
        val quietHours = if (quietStart <= quietEnd) now >= quietStart && now < quietEnd else now >= quietStart || now < quietEnd

        return WorldSnapshot(
            ownerActive = ownerActive,
            screenOn = powerManager.isInteractive,
            batteryPercent = batteryPct,
            // ColorOS reports aggregate THERMAL_STATUS_SEVERE for normal sustained
            // workloads on this device, which previously disabled all autonomy. Use
            // battery temperature—the relevant hardware safety signal for unattended
            // phone work—while retaining conservative warm/hot thresholds.
            thermalState = batteryThermalState(
                batteryIntent?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1,
            ),
            networkAvailable = executor.networkAvailable(),
            currentHour = hour,
            quietHours = quietHours,
            messagesSentToday = governor.messagesSentToday(),
            screenMinutesUsedToday = governor.screenSecondsToday() / 60,
            groqCallsToday = 0,
        ).also { snapshot ->
            co.sanaa.agent.core.EvaluationJournal(executor.context).record("world",
                fields=org.json.JSONObject().put("owner_active",snapshot.ownerActive)
                    .put("screen_on",snapshot.screenOn).put("network",snapshot.networkAvailable)
                    .put("battery_percent",snapshot.batteryPercent).put("thermal",snapshot.thermalState.name)
                    .put("quiet_hours",snapshot.quietHours))
        }
    }

    private suspend fun discoverAndEnqueue(snapshot: WorldSnapshot) {
        refreshInboundAdmission()
        if (queue.hasPriorityIncomingReply()) return
        val selected = withContext(Dispatchers.IO) { ShopPlanning.select(currentShopScope) }
        for (source in sources) {
            // Sources may claim scheduled opportunities while proposing. Finish
            // the current proposal, but do not start another ahead of a fresh enquiry.
            // Older intake backlog must not prevent due work from being admitted.
            if (queue.hasPriorityIncomingReply()) return
            if (source.domain == Domain.WHATSAPP &&
                co.sanaa.agent.actions.WhatsAppSessionGuard.held(executor.context)) continue
            val sourceName="${source.domain}:${source.javaClass.simpleName}"
            try {
                val available = selected != null &&
                    selected == co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(executor.context)
                val items = boundedProposal { source.propose(snapshot.copy(shopPlanningAvailable = available)) }
                    ?: throw IllegalStateException("Work source exceeded its 15-second proposal budget; other sources continue")
                for (item in items) {
                    if ((item.domain == Domain.WHATSAPP || item.kind in regularWhatsAppKinds) &&
                        co.sanaa.agent.actions.WhatsAppSessionGuard.held(executor.context)) {
                        safelyReport {
                            PublicationObservation.fields(item)?.let { fields ->
                                publicationHolds.record(item.dedupeKey, fields.put("reason","WHATSAPP_SESSION_REQUIRED"),
                                    System.currentTimeMillis())
                            }
                        }
                        continue
                    }
                    val observed = co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(executor.context)
                    val planned = ShopPlanning.admit(item, selected, observed)
                    if (planned == null) {
                        safelyReport {
                            PublicationObservation.fields(item)?.let { fields ->
                                val reason = when {
                                    selected == null || observed == null -> "SHOP_UNAVAILABLE"
                                    selected != observed || ShopPlanning.conflicts(item.payload,selected) -> "SHOP_CHANGED"
                                    else -> "ORIGIN_UNBOUND"
                                }
                                publicationHolds.record(item.dedupeKey,fields.put("reason",reason),System.currentTimeMillis())
                            }
                        }
                        continue
                    }
                    queue.offer(planned)
                }
                queue.sourceRecovered(sourceName)
            } catch (e: Exception) {
                if(e is CancellationException) throw e
                queue.sourceFailed(sourceName,e)
                android.util.Log.w("AmaraWorkLoop", "WorkSource ${source.domain} failed", e)
            }
        }
    }

    private suspend fun executeSession(
        session: ExecutionSession,
        scope: CoroutineScope,
    ): List<WorkResult> {
        val results = mutableListOf<WorkResult>()
        val activityCycle=BusinessActivityCycle(executor.context) { TikTokCadence(executor.context).effectiveIntervalMinutes(co.sanaa.agent.core.SecureConfig(executor.context).tikTokPostIntervalMinutes) }
        val excludedKinds = mutableSetOf<WorkKind>()
        val excludedKeys = mutableSetOf<String>()
        var priorityWakeScheduled=false

        while (System.currentTimeMillis() < session.grant.hardStopAt && scope.isActive) {
            if (co.sanaa.agent.core.SecureConfig(executor.context).systemLockout) break
            if (!co.sanaa.agent.core.OwnerPower(executor.context).isOn()) break
            if (co.sanaa.agent.core.SecureConfig(executor.context).remoteWorkPaused) break
            // Re-sense before every atomic item. A session grant is not permission
            // to ignore lost internet or charge reaching the owner's 15% floor.
            val liveSnapshot = sense()
            if (inspectionPaused() || liveSnapshot.ownerActive) break
            // A session can span several minutes, while saved slots have a 60s
            // claim window. Discover their existing due work between atomic tasks.
            refreshInboundAdmission()
            DeadlineWorkDiscovery.refresh(queue, sources, liveSnapshot,
                replyReady = { queue.hasReadyIncomingReply(excludeKinds = excludedKinds, excludeKeys = excludedKeys) })

            // One bounded turn per enabled promotional lane in this interval.
            // Customer replies and maintenance remain independent of this rotation.
            if(activityCycle.enabled) queue.allPending().filter { activityCycle.completedTurn(it) }
                .forEach { excludedKeys.add(it.dedupeKey) }
            // Get best item
            val item = queue.peekBest(
                System.currentTimeMillis(),
                excludeKinds = excludedKinds,
                excludeKeys = excludedKeys,
                successRate = governor::successRate,
                timeFactor = { learnedTimeFactor(it, session.snapshot.currentHour) },
            ) ?: break
            if (inspectionPaused() || liveSnapshot.ownerActive) break
            val publicationExcluded = queue.allPending().filter { candidate ->
                !co.sanaa.agent.core.CreativeQualityHold.isAd(candidate) ||
                    candidate.dedupeKey in excludedKeys || activityCycle.completedTurn(candidate) ||
                    governor.isKindBreakerOpen(candidate.kind) || budgeter.requestSession(liveSnapshot,candidate)==null
            }.map { it.dedupeKey }.toSet()
            val readyPublication = queue.peekBest(System.currentTimeMillis(),excludeKinds=excludedKinds,
                excludeKeys=excludedKeys+publicationExcluded)?.let(co.sanaa.agent.core.CreativeQualityHold::isAd)==true
            if (AtomicWorkPriority.yieldsToPublication(item, scheduledPostImminent(),readyPublication)) {
                // Keep optional work pending and select another candidate from this
                // same session. Breaking here can starve the due post behind it.
                excludedKeys.add(item.dedupeKey)
                if(!priorityWakeScheduled) {
                    priorityWakeScheduled=true
                    scope.launch {
                        delay(30_000L)
                        wake(WakeReason.ExternalEvent("scheduled_post_priority", ""))
                    }
                }
                waitingReasons.add("An original scheduled publication takes priority; other work will resume afterward")
                co.sanaa.agent.core.EvaluationJournal(executor.context).record("scheduled_post_priority_yield",item.dedupeKey,
                    org.json.JSONObject().put("kind",item.kind.name).put("work_retained",true))
                continue
            }
            if(co.sanaa.agent.core.owner.OwnerActionChallenge.authenticationPending()) {
                waitingReasons.add("Owner authentication is in progress; queued work is retained")
                break
            }
            if (shouldStopForDeviceHealth(liveSnapshot, item, batteryHold.observe(liveSnapshot.batteryPercent))) {
                blockers.deferred(item, budgeter.denialReason(liveSnapshot, item))
                break
            }

            // A background/reply grant must never authorize a different item's
            // quiet-hours or daily-budget bypass later in the same session.
            if (budgeter.requestSession(liveSnapshot, item) == null) {
                val reason = budgeter.denialReason(liveSnapshot, item)
                blockers.deferred(item, reason)
                excludedKeys.add(item.dedupeKey)
                queue.deferPending(item.dedupeKey, System.currentTimeMillis() + 60_000L)
                waitingReasons.add(reason)
                continue
            }

            // Reporting-only hold: do not claim, consume an attempt, or alter unrelated work.
            if(co.sanaa.agent.core.PublicationReportingControl(executor.context).holds(item.payload)) {
                waitingReasons.add("Publication reporting is paused")
                excludedKeys.add(item.dedupeKey)
                continue
            }
            // Check safety governor
            val sessionScreenSeconds = ((System.currentTimeMillis() - session.startTimeMs) / 1000).toInt()
            val verdict = governor.isAllowed(
                item,
                sessionScreenSeconds,
                results.count { it.consumesExternalAction },
                liveSnapshot,
            )
            if (!verdict.allowed) {
                blockers.deferred(item, verdict.reason)
                co.sanaa.agent.core.EvaluationJournal(executor.context).record("policy_deferred", item.dedupeKey,
                    org.json.JSONObject().put("kind",item.kind.name).put("reason",verdict.reason).put("retry_after_ms", verdict.retryAfterMs))
                android.util.Log.i("AmaraWorkLoop", "Item blocked: ${verdict.reason}")
                val cooldown = verdict.retryAfterMs
                if (cooldown > 0) queue.deferPending(item.dedupeKey, System.currentTimeMillis() + cooldown)
                waitingReasons.add(verdict.reason)
                excludedKeys.add(item.dedupeKey)
                continue
            }

            // Locked-screen autonomy still needs an honestly observable foreground.
            // Wake only for screen work, never attempt a secure keyguard, and leave
            // the item pending when Android cannot provide an available surface.
            if (Capability.SCREEN in item.requires) {
                // Recheck after admission too: an OEM disconnect must not consume
                // a work attempt, publication opportunity or breaker allowance.
                if (!co.sanaa.agent.services.AccessibilityAgentService.isBound()) {
                    val reason = "Phone control is disconnected; restore Accessibility before screen work can resume"
                    blockers.deferred(item, reason)
                    queue.deferPending(item.dedupeKey, System.currentTimeMillis() + 60_000L)
                    waitingReasons.add(reason)
                    excludedKeys.add(item.dedupeKey)
                    continue
                }
                val availability = co.sanaa.agent.core.DeviceAvailabilityGuard.ensureAvailable(executor.context)
                if (!availability.available) {
                    blockers.deferred(item, availability.reason)
                    android.util.Log.i(
                        "AmaraWorkLoop",
                        "Screen work ${item.kind} deferred: ${availability.blocker} (${availability.reason})",
                    )
                    queue.deferPending(item.dedupeKey, System.currentTimeMillis() + 60_000L)
                    waitingReasons.add(availability.reason)
                    lastSummary.set("Waiting: ${availability.reason}")
                    co.sanaa.agent.core.EvaluationJournal(executor.context).record("device_unavailable", item.dedupeKey,
                        org.json.JSONObject().put("kind", item.kind.name).put("blocker", availability.blocker.name))
                    excludedKinds.add(item.kind)
                    continue
                }
            }

            // An enquiry can arrive after selection while permissions are checked.
            // Re-select before claiming lower-priority work; no attempt or cadence is consumed.
            if (item.kind!=WorkKind.WA_REPLY_INBOUND) {
                if (IncomingReplyCheckpoint.waitingCustomer(item, queue, excludedKinds, excludedKeys)) continue
            }
            // Execute
            val timeoutMs = itemTimeoutMs(item.kind)
            // Keep the claim valid throughout execution and the queue update after it returns.
            if (!queue.markInFlight(item.dedupeKey, leaseMs = maxOf(300_000L, timeoutMs + 30_000L))) continue
            safelyReport { blockers.admitted(item) }
            val result = isolateClaim(item) { kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
                executionBoundary {
                    try {
                        safelyReport { onChosen(item, session.snapshot.currentHour) }
                        co.sanaa.agent.core.RuntimeStatusBus.report(co.sanaa.agent.core.WorkStatus(
                            workerId = co.sanaa.agent.core.RuntimeStatusBus.QUEUE_WORKER_ID,
                            targetApp = item.domain.name.lowercase().replaceFirstChar(Char::titlecase),
                            taskLabel = item.kind.name.lowercase().replace('_', ' ').replaceFirstChar(Char::titlecase),
                            phase = co.sanaa.agent.core.RuntimePhase.ACT,
                            stepIndex = 0, stepCount = 0, retryCount = item.attempt))
                        if (Capability.SCREEN in item.requires) {
                            co.sanaa.agent.core.ScreenController.withScreenAwake(executor.context, timeoutMs + 5_000L) {
                                if (item.attempt in 1..3)
                                    co.sanaa.agent.services.AccessibilityAgentService.instance?.refreshScreenObservation()
                                executor.execute(item)
                            }
                        } else executor.execute(item)
                    } finally {
                        co.sanaa.agent.core.RuntimeStatusBus.clear(co.sanaa.agent.core.RuntimeStatusBus.QUEUE_WORKER_ID)
                        if (Capability.SCREEN in item.requires) ownerMonitor.rememberAutomationForeground()
                    }
                }
            } ?: WorkResult(item, WorkStatus.ESCALATED,
                screenSecondsUsed = if (Capability.SCREEN in item.requires) (timeoutMs / 1000).toInt() else 0,
                failure = FailureInfo(FailureClass.UNKNOWN,
                    "Task exceeded its time budget; saved for review. Any external effect is unproven and must not be blindly retried.", false))
            }
            if (result.yieldedBeforeDispatch) {
                val memory = co.sanaa.agent.core.AgentRuntime.get(executor.context).memory
                val released = queue.releaseForIncomingReply(result, { memory.findSideEffectTransaction(it) != null })
                if (!released) {
                    queue.requireReview(item, IncomingReplyCheckpoint.REVIEW_REASON)
                    blockers.flag("priority-handoff:" + co.sanaa.agent.core.ContentHashing.hash(item.dedupeKey),
                        "Preparation handoff", "Work could not safely yield to an incoming inquiry; original occurrence retained for review", true)
                }
                excludedKeys.add(item.dedupeKey)
                co.sanaa.agent.core.EvaluationJournal(executor.context).record("reply_priority_handoff", item.dedupeKey,
                    org.json.JSONObject().put("kind", item.kind.name).put("attempt", item.attempt)
                        .put("release_proven", released).put("this_attempt_dispatch_attempted", false))
                wake(WakeReason.ExternalEvent("reply_priority_handoff", ""))
                continue
            }
            results.add(result)
            co.sanaa.agent.core.EvaluationJournal(executor.context).record("outcome", item.dedupeKey,
                org.json.JSONObject().put("kind", item.kind.name).put("status", result.status.name)
                    .put("failure_class", result.failure?.klass?.name ?: "")
                    .put("failure_reason", result.failure?.summary?.let(co.sanaa.agent.core.Redactor::redact) ?: "")
                    .put("observed_at", item.payload.optLong("inbound_observed_at")))

            // Handle result
            if (deferPromoteWait(queue,result,System.currentTimeMillis())) {
                // No dispatch was attempted; retain the occurrence and its retry budget.
            } else if (result.status == WorkStatus.DONE) {
                queue.complete(item.dedupeKey)
                safelyReport { blockers.outcome(result) }
            } else if (result.status == WorkStatus.FAILED || result.status == WorkStatus.SKIPPED || result.status == WorkStatus.PARTIAL) {
                // Apply failure recovery
                val recovery = if(activityCycle.retireFailedOccurrence(result)) RecoveryDecision.Drop
                    else executor.decideRecovery(item, result, item.attempt + 1)
                when (recovery) {
                    is RecoveryDecision.Drop -> queue.complete(item.dedupeKey)
                    is RecoveryDecision.Requeue -> queue.requeue(
                        item.dedupeKey,
                        System.currentTimeMillis() + recovery.delayMs,
                        item.attempt + 1
                    )
                    is RecoveryDecision.Escalate -> {
                        if(item.kind in setOf(WorkKind.WA_REPLY_INBOUND,WorkKind.WA_FOLLOWUP)) queue.requireReview(item,recovery.reason)
                        else queue.complete(item.dedupeKey)
                        if (!(item.kind == WorkKind.WA_BROADCAST && result.status == WorkStatus.SKIPPED))
                            safelyReport { onEscalation(item, recovery.reason) }
                    }
                    else -> {}
                }
                safelyReport { blockers.outcome(result, recovery) }

                // Group destinations have independent authorization and recovery.
                // A held group must not consume the entire broadcast lane.
                isolateAfterOutcome(item, excludedKinds, excludedKeys)
            } else if (result.status == WorkStatus.ESCALATED) {
                safelyReport { blockers.outcome(result) }
                if(item.kind in setOf(WorkKind.WA_REPLY_INBOUND,WorkKind.WA_FOLLOWUP)) queue.requireReview(item,result.failure?.summary ?: "Unresolved reply")
                else queue.complete(item.dedupeKey)
                result.failure?.let { failure -> safelyReport { onEscalation(item, failure.summary) } }
                isolateAfterOutcome(item, excludedKinds, excludedKeys)
            }

            // Durable disposition precedes fallible analytics; telemetry cannot strand work.
            safelyReport { governor.recordExecution(result) }
            safelyReport { activityCycle.outcome(result) }
            safelyReport { onOutcome(result) }
            // Discovery is useful even when a later audit surface fails. Each
            // item has a durable dedupe key, so offering partial findings is safe.
            for (discovered in result.discoveredWork) {
                queue.offer(discovered)
            }

            lastSummary.set("${item.kind.name}: ${result.status.name}" + (result.failure?.let { " — ${it.summary}" } ?: ""))
            if (Capability.SCREEN in item.requires && !ownerMonitor.isOwnerActive() &&
                !queue.hasReadyIncomingReply(excludeKinds = excludedKinds, excludeKeys = excludedKeys)) {
                safelyReport { withTimeoutOrNull(8_000L) { executionBoundary {
                    val actions=co.sanaa.agent.actions.AccessibilityActions(executor.context)
                    val returned=ReturnToAmara.recover(ownerActive={ownerMonitor.isOwnerActive()},
                        currentPackage={actions.foregroundPackageName()},agentPackage=executor.context.packageName,
                        launch={
                            val intent=executor.context.packageManager.getLaunchIntentForPackage(executor.context.packageName)
                            if(intent==null) false else {
                                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                executor.context.startActivity(intent);true
                            }
                        },refresh={co.sanaa.agent.services.AccessibilityAgentService.instance?.refreshScreenObservation()},
                        settle={delay(250)})
                    ownerMonitor.rememberAutomationForeground()
                    co.sanaa.agent.core.EvaluationJournal(executor.context).record(
                        when(returned) { ReturnToAmara.Outcome.RETURNED -> "returned_to_amara"
                            ReturnToAmara.Outcome.OWNER_ACTIVE -> "return_to_amara_owner_yield"
                            ReturnToAmara.Outcome.UNAVAILABLE -> "return_to_amara_unverified" },item.dedupeKey)
                    if(returned==ReturnToAmara.Outcome.RETURNED) blockers.clear("device:app_return","Amara foreground observed after the job; no delivery inferred")
                    else if(returned==ReturnToAmara.Outcome.UNAVAILABLE) blockers.flag("device:app_return","App navigation",
                        "Could not observe Amara after bounded return attempts. This job is settled; other eligible work continues.",
                        ownerAction=true,action="Open Amara. If phone access disconnected, restore it in Android Accessibility.")
                    result
                } } }
            }
            // Small delay between items
            delay(500)
        }

        return results
    }

    private suspend fun safelyReport(block: suspend () -> Unit) {
        isolateReporting(block) {
            co.sanaa.agent.core.EvaluationJournal(executor.context).record("reporting_failure")
            android.util.Log.e("AmaraWorkLoop", "Outcome reporting failed after durable disposition")
        }
    }

    companion object {
        internal fun deferPromoteWait(queue: WorkQueue, result: WorkResult, now: Long): Boolean {
            if(!result.isPromotePreparationWait) return false
            queue.requeue(result.item.dedupeKey,now+result.failure!!.retryAfterMs!!.coerceAtMost(
                co.sanaa.agent.core.promote.PromoteCampaign.MAX_DURATION_MILLIS),result.item.attempt)
            return true
        }
        internal suspend fun boundedProposal(timeoutMs:Long=15_000, propose:suspend ()->List<WorkItem>):List<WorkItem>? =
            withTimeoutOrNull(timeoutMs) { propose() }

        internal fun ownerYieldSummary(phoneControlBound: Boolean): String = if(phoneControlBound)
            "Cycle observed the phone in use and yielded to the owner"
            else "Phone control is disconnected; restore Accessibility to resume screen work"
        /** A claimed task can throw outside the executor (screen wake, boundary or cleanup).
         * Leave the original transaction intact and settle only this occurrence. */
        internal suspend fun isolateClaim(item:WorkItem, run:suspend ()->WorkResult):WorkResult =
            try { run() } catch (cancelled:CancellationException) {
                throw cancelled
            } catch (failure:Exception) {
                WorkResult(item, WorkStatus.ESCALATED, failure=FailureInfo(FailureClass.UNKNOWN,
                    "Task interrupted by ${failure.javaClass.simpleName}. Any external effect is unproven. Review before retrying.",false))
            }

        internal fun isolateAfterOutcome(item: WorkItem, excludedKinds: MutableSet<WorkKind>, excludedKeys: MutableSet<String>) {
            when (item.kind) {
                WorkKind.WA_REPLY_INBOUND -> excludedKeys.add(item.dedupeKey)
                WorkKind.WA_BROADCAST -> excludedKeys.add(item.dedupeKey)
                else -> excludedKinds.add(item.kind)
            }
        }

        internal suspend fun isolateReporting(block: suspend () -> Unit, onFailure: () -> Unit) {
            try { block() } catch (error: Exception) {
                if (error is CancellationException) throw error
                onFailure()
            }
        }
        internal fun itemTimeoutMs(kind: WorkKind): Long = when (kind) {
            // Reply preparation includes exact notification-route proof, a bounded
            // model call and a 90s delivery verifier. The former 90s outer timeout
            // could cancel a valid transaction before its verifier finished.
            WorkKind.WA_REPLY_INBOUND -> 180_000L
            WorkKind.WA_BROADCAST -> 240_000L
            WorkKind.TIKTOK_COMMENT_REPLY -> 180_000L // Bounded profile/discovery + model + exact comment verification.
            WorkKind.INSTAGRAM_PUBLISH -> 360_000L
            WorkKind.YOUTUBE_SHORT_PUBLISH -> 600_000L
            WorkKind.TIKTOK_POST_PUBLISH -> 480_000L // Render/session recovery plus the bounded publication transaction.
            WorkKind.TIKTOK_STORY_PUBLISH -> 420_000L
            WorkKind.SOKO_AUDIT, WorkKind.SOKO_INVENTORY_CHECK -> 240_000L
            else -> 120_000L
        }

        internal fun batteryThermalState(tenthsCelsius: Int): ThermalState = when {
            tenthsCelsius < 0 -> ThermalState.NORMAL
            tenthsCelsius >= 450 -> ThermalState.HOT
            tenthsCelsius >= 400 -> ThermalState.WARM
            else -> ThermalState.NORMAL
        }

        internal fun shouldStopForDeviceHealth(snapshot: WorldSnapshot, item: WorkItem? = null, batteryHeld: Boolean = false): Boolean =
            (snapshot.thermalState == ThermalState.HOT &&
                (item == null || !co.sanaa.agent.core.CreativeQualityHold.isAd(item)) &&
                item?.payload?.optBoolean("owner_canary", false) != true &&
                item?.payload?.optBoolean("owner_command", false) != true) ||
                snapshot.batteryPercent <= 15 || batteryHeld ||
                (item != null && co.sanaa.agent.core.CreativeQualityHold.isAd(item) && !snapshot.networkAvailable)
    }

    private fun buildReportSummary(results: List<WorkResult>): String {
        if (results.isEmpty()) return if(waitingReasons.isNotEmpty()) "Waiting: " + waitingReasons.joinToString("; ")
            else if(queue.pendingCount()>0) "${queue.pendingCount()} queued tasks are waiting for their schedule, permission, or delivery review; other channels continue"
            else "No eligible work is due."
        val succeeded = results.count { it.status == WorkStatus.DONE }
        val failed = results.count { it.status == WorkStatus.FAILED }
        val discovered = results.sumOf { it.discoveredWork.size }
        return "Session complete: $succeeded done, $failed failed, $discovered new work discovered."
    }
}

sealed class RecoveryDecision {
    object Drop : RecoveryDecision()
    data class Requeue(val delayMs: Long) : RecoveryDecision()
    data class Escalate(val reason: String) : RecoveryDecision()
}
