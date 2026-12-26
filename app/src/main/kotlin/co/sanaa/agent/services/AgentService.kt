package co.sanaa.agent.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import co.sanaa.agent.MainActivity
import co.sanaa.agent.R
import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.core.TerminalShopIdentity
import co.sanaa.agent.core.RuntimePhase
import co.sanaa.agent.core.RuntimeStatusBus
import co.sanaa.agent.core.WorkStatus
import co.sanaa.agent.core.knowledge.ConnectivityMonitor
import co.sanaa.agent.core.work.WakeReason
import co.sanaa.agent.core.work.WorkBlockers
import co.sanaa.agent.notifications.NotificationReporter
import co.sanaa.agent.overlay.OverlayService
import co.sanaa.agent.permissions.PermissionStatus
import co.sanaa.agent.permissions.SelfHealingPermissionManager
import co.sanaa.agent.workers.AgentWorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class AgentService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onCreate() {
        super.onCreate()
        startForegroundAndInitialize {
            OverlayService.start(applicationContext)
            // Durable recovery/migrations can be substantial on a long-lived
            // employee install. Constructing AgentRuntime in Service.onCreate
            // blocked the process main thread, delaying Flutter's first frame
            // and causing Android to mark the accessibility service crashed.
            val runtime = AgentRuntime.get(applicationContext).awaitReady()
            if (co.sanaa.agent.BuildConfig.DEBUG && scope.isActive) inspectionScope = scope
            RuntimeStatusBus.clear(STARTUP_WORKER_ID)
            restoreDurableRuntimeStatus(runtime)
            AgentWorkScheduler.scheduleAll(applicationContext, runtime.config.broadcastTime)
            scope.launch { monitorConnectivity(runtime) }
            scope.launch { monitorTerminalShop(runtime) }
            runtime.requestBackgroundSync()
            accessibilityWatchdog(runtime)
        }
    }

    /** Foreground registration must precede Settings/provider, preference and runtime reads. */
    internal fun startForegroundAndInitialize(initialization: suspend () -> Unit) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Agent status", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Keeps Amara available for scheduled business work"
            setShowBadge(false)
        })
        startForegroundCompat(startupNotification("Amara is starting",
            "Checking phone access and restoring scheduled work."))
        scope.launch {
            try { initialization() }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) {
                android.util.Log.e("AgentService", "Scheduled work could not initialize", failure)
                RuntimeStatusBus.report(WorkStatus(workerId=STARTUP_WORKER_ID,
                    targetApp=null, taskLabel="Start scheduled work", phase=RuntimePhase.BLOCKED,
                    stepIndex=0, stepCount=1, retryCount=0, blocker="Scheduled work could not start"))
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID,
                    startupNotification("Amara could not start work",
                        "Scheduled work is stopped. Open Amara Doctor or restart Amara to restore work."))
            }
        }
    }

    private fun startupNotification(title: String, detail: String): android.app.Notification {
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_agent).setContentTitle(title)
            .setContentText(detail).setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setContentIntent(openApp).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).build()
    }

    internal fun phoneControlNotification(diagnosis: co.sanaa.agent.permissions.PermissionDiagnosis): android.app.Notification {
        val ready = diagnosis.status == PermissionStatus.READY
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val detail = if (ready) "Watching for eligible business work." else
            "WhatsApp groups and TikTok are waiting. ${diagnosis.description}"
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_agent)
            .setContentTitle(if (ready) "Amara is available" else "Amara is blocked: phone access")
            .setContentText(detail).setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setContentIntent(openApp).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
        if (!ready && diagnosis.fixIntent != null) builder.addAction(R.drawable.ic_agent, "Restore phone access",
            PendingIntent.getActivity(this, PHONE_ACCESS_NOTIFICATION_ID, diagnosis.fixIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        return builder.build()
    }

    /** Signed Terminal identity is the authority; a remembered shop name is never a fallback. */
    private suspend fun monitorTerminalShop(runtime: AgentRuntime) {
        val blockers = WorkBlockers(applicationContext)
        var seenScope: String? = null
        var reportedScope: String? = null
        var identityUnavailable = false
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            val identity = try { TerminalShopIdentity.readFresh(applicationContext) }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            if (identity == null) {
                seenScope = null
                reportedScope = null
                if (!identityUnavailable) {
                    blockers.flag("device:terminal_shop", "Soko Terminal shop",
                        "The logged-in Terminal shop cannot be verified; shop content is waiting.",
                        ownerAction = true,
                        action = "Open Soko Terminal and sign in to the shop you want Amara to use.")
                    identityUnavailable = true
                }
            } else {
                // The alert is durable; this process-local flag resets after an
                // app crash. A fresh signed proof also clears a prior process's alert.
                blockers.clear("device:terminal_shop", "Current signed Terminal shop verified")
                identityUnavailable = false
                if (identity.scope != seenScope) {
                    seenScope = identity.scope
                    reportedScope = null
                    runtime.workLoop.wake(WakeReason.ExternalEvent("terminal_shop_changed", ""))
                }
                if (runtime.config.configSyncEnabled && runtime.config.ownerAllowsWork() &&
                    runtime.config.agentToken.isNotBlank() && (identity.scope != reportedScope ||
                        runtime.config.telemetryOptIn && runCatching {
                            runtime.backend.eventOutbox.needsShopObservation(identity.scope)
                        }.getOrDefault(false))) {
                    try {
                        if (runtime.backend.observeTerminalShop(identity) &&
                            TerminalShopIdentity.readFresh(applicationContext).scope == identity.scope) {
                            reportedScope = identity.scope
                            try { runtime.backend.syncEvents() }
                            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                            catch (_: Exception) { /* Durable events remain queued for retry. */ }
                        }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (_: Exception) { /* Retry the signed observation on the next check. */ }
                }
            }
            delay(30_000)
        }
    }

    private suspend fun monitorConnectivity(runtime: AgentRuntime) {
        val blockers = WorkBlockers(applicationContext)
        var previous: ConnectivityMonitor.ConnectivityState? = null
        runtime.connectivityMonitor.connectivityFlow()
            .map { it.state }
            .distinctUntilChanged()
            .collectLatest { state ->
                if (state == ConnectivityMonitor.ConnectivityState.ONLINE) {
                    blockers.clear("device:internet", "Android reported a validated internet connection")
                    if (previous != null && previous != ConnectivityMonitor.ConnectivityState.ONLINE)
                        runtime.workLoop.wake(WakeReason.NetworkRestored)
                    try { runtime.backend.syncEvents() }
                    catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (_: Exception) { /* Durable events remain queued for retry. */ }
                } else {
                    // A new network can report LIMITED briefly before Android validates it.
                    delay(5_000)
                    blockers.flag("device:internet", "Internet connection",
                        if (state == ConnectivityMonitor.ConnectivityState.OFFLINE)
                            "This phone has no internet connection; network work is waiting."
                        else "This phone's connection is limited; Android has not validated internet access.",
                        ownerAction = true,
                        action = "Restore a working Wi-Fi or mobile data connection. Network work resumes when Android validates it.",
                        global = false)
                }
                previous = state
            }
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                foregroundType(android.os.Build.VERSION.SDK_INT),
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        captureLastForegroundForTest(notification)
    }

    @androidx.annotation.VisibleForTesting
    internal fun lastForegroundNotificationForTest(): android.app.Notification? = lastForegroundNotification

    @Volatile private var lastForegroundNotification: android.app.Notification? = null
    private fun captureLastForegroundForTest(notification: android.app.Notification) {
        lastForegroundNotification = notification
    }

    private suspend fun accessibilityWatchdog(runtime: co.sanaa.agent.core.AgentRuntime) {
        val manager = SelfHealingPermissionManager(applicationContext)
        var previouslyReady: Boolean? = null
        var lastHealthCheckAt = 0L
        var healthJob: kotlinx.coroutines.Job? = null
        while (true) {
            val diagnosis = manager.diagnoseAccessibility()
            val bound = AccessibilityAgentService.isBound()
            val ready = diagnosis.status == PermissionStatus.READY && bound
            runtime.state.putBool("accessibility_bound", bound)
            if (!ready) {
                RuntimeStatusBus.report(
                    WorkStatus(
                        workerId = PERMISSION_WORKER_ID,
                        targetApp = "Android settings",
                        taskLabel = "Restore phone control",
                        phase = RuntimePhase.BLOCKED,
                        stepIndex = 0,
                        stepCount = 1,
                        retryCount = 0,
                        blocker = "Accessibility",
                    ),
                )
            } else {
                RuntimeStatusBus.clear(PERMISSION_WORKER_ID)
            }
            // One persistent status + one actionable transition alert, not a new
            // notification ID on every tick. Recovery removes the old alert.
            if (previouslyReady != ready) {
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, phoneControlNotification(diagnosis))
                if (!ready) runtime.reporter.report(
                    "Amara needs phone access",
                    "WhatsApp groups and TikTok cannot run. ${diagnosis.description}",
                    NotificationReporter.Priority.ACTION_NEEDED,
                    notificationId = PHONE_ACCESS_NOTIFICATION_ID, ongoing = true,
                    actionIntent = diagnosis.fixIntent, actionLabel = "Restore phone access",
                ) else {
                    getSystemService(NotificationManager::class.java).cancel(PHONE_ACCESS_NOTIFICATION_ID)
                    WorkBlockers(applicationContext).clear("device:phone_control", "Android phone control connected")
                    // Request immediate READ-ONLY recovery after connection, never
                    // clear an uncertain receipt or turn a recovery check into a send.
                    runtime.contacts.listAll().filter { it.isGroup }.forEach { entry ->
                        val row = runtime.groupSettings.row(entry)
                        val unresolved = (entry.aliases + entry.displayName).any {
                            runtime.memory.unresolvedSideEffectTransactions(co.sanaa.agent.core.CapabilityIds.BROADCAST_GROUP_WHATSAPP, it).isNotEmpty()
                        }
                        if (row["paused"] == true && co.sanaa.agent.modules.GroupRecoveryPolicy.canRetry(
                                row["lastWorkKey"].toString(), row["lastDispatchState"].toString(), unresolved) ||
                            (row["paused"] == true && row["lastDispatchState"] == "VERIFIED" && row["lastWorkKey"].toString().isNotBlank()))
                            runtime.groupSettings.requestRecovery(entry, automatic = true)
                    }
                    runtime.workLoop.wake(WakeReason.ExternalEvent("phone_control_connected", ""))
                }
            }
            if (healthJob?.isActive != true && System.currentTimeMillis() - lastHealthCheckAt >= 5 * 60_000L) {
                lastHealthCheckAt = System.currentTimeMillis()
                // Independent of work admission; periodic worker is the backup.
                healthJob = scope.launch {
                    runCatching {
                        kotlinx.coroutines.withTimeout(120_000L) {
                            co.sanaa.agent.core.GroupPromotionHealth.observe(runtime)
                            runtime.health.run()
                        }
                    }
                }
            }
            previouslyReady = ready
            delay(5_000)
        }
    }

    /** Rehydrates truthful terminal state after install/restart; moving work is not resumed here. */
    private fun restoreDurableRuntimeStatus(runtime: AgentRuntime) {
        val storedPhase = runtime.state.string(co.sanaa.agent.core.AutonomyController.PHASE_KEY, "idle")
        val detail = runtime.state.string(co.sanaa.agent.core.AutonomyController.DETAIL_KEY, "Ready for the next thing")
        val phase = durableRuntimePhase(storedPhase, detail)
        if (phase == RuntimePhase.IDLE) {
            RuntimeStatusBus.clear(co.sanaa.agent.core.AutonomyController.RUNTIME_WORKER_ID)
            return
        }
        RuntimeStatusBus.report(
            WorkStatus(
                workerId = co.sanaa.agent.core.AutonomyController.RUNTIME_WORKER_ID,
                targetApp = null,
                taskLabel = "Owner task",
                phase = phase,
                stepIndex = 0,
                stepCount = 0,
                retryCount = 0,
                blocker = detail.takeIf { phase == RuntimePhase.BLOCKED || phase == RuntimePhase.FAILED },
            ),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        if (inspectionScope === scope) inspectionScope = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        // A shell inspection may outlive the broadcast timeout. Never start a
        // stopped service for a diagnostic or retain a pending broadcast result.
        @Volatile private var inspectionScope: CoroutineScope? = null
        internal fun inspectWhileRunning(block: suspend () -> Unit): Boolean {
            if (!co.sanaa.agent.BuildConfig.DEBUG) return false
            val running = inspectionScope?.takeIf { it.isActive } ?: return false
            running.launch { block() }
            return true
        }

        internal fun foregroundType(sdk: Int): Int = if (sdk >= 34)
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        else 0

        const val CHANNEL = "agent_status"
        const val NOTIFICATION_ID = 1001
        internal const val PHONE_ACCESS_NOTIFICATION_ID = 1002
        internal const val STARTUP_WORKER_ID = "runtime-startup"
        internal const val PERMISSION_WORKER_ID = "permission-accessibility"

        internal fun durableRuntimePhase(storedPhase: String, detail: String): RuntimePhase {
            val normalizedDetail = detail.lowercase()
            return when {
                storedPhase == "blocked" || storedPhase == "needs_owner" -> RuntimePhase.BLOCKED
                storedPhase == "failed" || storedPhase == "unsupported" -> RuntimePhase.FAILED
                storedPhase == "complete" || storedPhase == "completed" -> RuntimePhase.COMPLETE
                // Compatibility for releases that wrote `idle`/`report` even when
                // their owner-facing detail plainly described a terminal blocker.
                listOf("wait", "attention", "stopped", "couldn’t", "couldn't", "unavailable")
                    .any(normalizedDetail::contains) -> RuntimePhase.BLOCKED
                else -> RuntimePhase.IDLE
            }
        }
    }
}
