package co.sanaa.agent.core

import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Immutable, wait-free read of the runtime's status surface that the Flutter
 * `autonomyStatus` 2-second poll and the overlay chip render from. The
 * snapshot is the ONLY object the status handlers read; AgentRuntime /
 * AmaraMemory are touched exclusively by the background [RuntimeStatusRefresher]
 * loop, which calls `AgentRuntime.get(context).awaitReady()` once and then
 * samples the underlying state every two seconds.
 *
 * Thread safety: the snapshot is held in an [AtomicReference]; reads are
 * wait-free and never block, so a 2s poll on the main thread is bounded by
 * the cost of a volatile read plus a shallow [toMap] copy.
 */
data class RuntimeStatusSnapshot(
    val isReady: Boolean = false,
    val phase: String = "idle",
    val detail: String = "Ready for the next thing",
    val active: Boolean = false,
    val blocked: Boolean = false,
    val targetApp: String = "",
    val taskLabel: String = "",
    val stepIndex: Int = 0,
    val stepCount: Int = 0,
    val retryCount: Int = 0,
    val autonomyPhase: String = "idle",
    val certificationLevel: Int = 0,
    val updatedAtMillis: Long = 0L,
    val readinessState: String = "UNKNOWN",
    val readinessDetail: String = "",
    val groupHoldCount: Int = 0,
    val unresolvedEffectCount: Int = 0,
) {
    fun toMap(): Map<String, Any> = mapOf(
        "phase" to phase,
        "active" to active,
        "blocked" to blocked,
        "detail" to Redactor.redactForExport(detail, 600),
        "targetApp" to Redactor.redactCredentialShapes(targetApp).take(120),
        "taskLabel" to Redactor.redactForExport(taskLabel, 180),
        "stepIndex" to stepIndex,
        "stepCount" to stepCount,
        "retryCount" to retryCount,
        "autonomyPhase" to autonomyPhase,
        "certificationLevel" to certificationLevel,
        "isReady" to isReady,
        "updatedAtMillis" to updatedAtMillis,
        "readinessState" to readinessState,
        "readinessDetail" to Redactor.redactForExport(readinessDetail, 400),
        "groupHoldCount" to groupHoldCount,
        "unresolvedEffectCount" to unresolvedEffectCount,
    )
}

/**
 * Single source of truth for the runtime status snapshot. Reads are
 * wait-free and never touch the durable runtime, so the Flutter 2s poll
 * can be answered from the main thread without ever invoking
 * [AgentRuntime.get] or [AmaraMemory]. The background
 * [RuntimeStatusRefresher] is the only writer.
 */
object RuntimeStatusRegistry {
    private val snapshotRef = AtomicReference(RuntimeStatusSnapshot())
    private val started = AtomicBoolean(false)
    private var refreshJob: Job? = null
    private val refreshCount = AtomicLong(0L)
    private val lastRefreshError = AtomicReference<String?>(null)

    /**
     * Synchronous, wait-free read of the latest snapshot. The status path on
     * the main thread never touches AgentRuntime or AmaraMemory; it only reads
     * this atomic ref.
     */
    fun snapshot(): RuntimeStatusSnapshot = snapshotRef.get()

    /** Replaces the snapshot atomically. Called only from the background loop. */
    fun replace(next: RuntimeStatusSnapshot) {
        // The snapshot crosses the native/Flutter boundary. Sanitize on write
        // so secrets do not remain in the shared live status object, then again
        // in toMap() as the final serialization guard.
        snapshotRef.set(next.copy(
            detail = Redactor.redactForExport(next.detail, 600),
            targetApp = Redactor.redactCredentialShapes(next.targetApp).take(120),
            taskLabel = Redactor.redactForExport(next.taskLabel, 180),
            readinessDetail = Redactor.redactForExport(next.readinessDetail, 400),
        ))
        refreshCount.incrementAndGet()
    }

    /** True after [start] has been called. Test seam. */
    fun isStarted(): Boolean = started.get()

    fun refreshCount(): Long = refreshCount.get()

    fun lastRefreshError(): String? = lastRefreshError.get()

    fun recordRefreshError(message: String?) {
        lastRefreshError.set(message)
    }

    fun markStarted() {
        started.set(true)
    }

    /** One process-wide updater; opening a second activity must not double polling. */
    @Synchronized
    internal fun startRefreshJob(scope: kotlinx.coroutines.CoroutineScope, block: suspend () -> Unit): Boolean {
        if (refreshJob?.isActive == true) return false
        val job = scope.launch(start = CoroutineStart.LAZY) { block() }
        refreshJob = job
        started.set(true)
        job.start()
        return true
    }

    /**
     * Test seam: clears the started flag and resets the snapshot/error state.
     * Production code never calls this; tests use it to start a fresh loop.
     */
    @Synchronized
    internal fun resetForTest() {
        refreshJob?.cancel()
        refreshJob = null
        started.set(false)
        snapshotRef.set(RuntimeStatusSnapshot())
        refreshCount.set(0L)
        lastRefreshError.set(null)
    }
}

/**
 * Background coroutine that owns the AgentRuntime / AmaraMemory reads needed
 * to populate [RuntimeStatusRegistry]. Started by [MainActivity] on
 * `Dispatchers.IO`; suspends until `AgentRuntime.get(context).awaitReady()`
 * completes, then samples the chip state, certification level, and autonomy
 * detail periodically and atomically swaps the snapshot. The status path on the main
 * thread never invokes this — it only reads the registry.
 */
class RuntimeStatusRefresher(
    private val appContext: android.content.Context,
    private val scope: kotlinx.coroutines.CoroutineScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    ),
    private val sampleOverride: (suspend () -> RuntimeStatusSnapshot)? = null,
    private val settle: suspend () -> Unit = { delay(2_000L) },
) {
    private var certificationCheckedAt=0L
    private var certificationCached=0
    suspend fun refreshOnce(): RuntimeStatusSnapshot {
        val runtime = AgentRuntime.get(appContext.applicationContext).awaitReady()
        val chip = RuntimeStatusBus.canonicalChipState()
        val state = ModuleStateStore(appContext.applicationContext)
        val detail = chip.status?.blocker
            ?: chip.status?.taskLabel
            ?: state.string(AutonomyController.DETAIL_KEY, "Ready for the next thing")
        val now=android.os.SystemClock.elapsedRealtime()
        if(!UiStartupWindow.active() && (certificationCheckedAt==0L || now-certificationCheckedAt>=60_000L)) {
            certificationCached=runCatching {
                co.sanaa.agent.certification.CertificationEvaluator.promoteToLevel(
                    co.sanaa.agent.certification.CertificationEvaluator.compute(runtime.certificationRunRecords()))
            }.getOrDefault(0)
            certificationCheckedAt=now
        }
        val certLevel=certificationCached
        return RuntimeStatusSnapshot(
            isReady = true,
            phase = chip.phase.name.lowercase(),
            detail = detail,
            active = (chip.working || chip.acting),
            blocked = chip.blocked,
            targetApp = (chip.status?.targetApp ?: ""),
            taskLabel = (chip.status?.taskLabel ?: ""),
            stepIndex = (chip.status?.stepIndex ?: 0),
            stepCount = (chip.status?.stepCount ?: 0),
            retryCount = (chip.status?.retryCount ?: 0),
            autonomyPhase = chip.phase.name.lowercase(),
            certificationLevel = certLevel,
            updatedAtMillis = System.currentTimeMillis(),
            readinessState = when {
                !runtime.config.whatsAppAutomationEnabled -> "AUTOPILOT_OFF"
                !runtime.config.whatsAppGroupsEnabled -> "FEATURE_OFF"
                !co.sanaa.agent.services.AccessibilityAgentService.isBound() -> "ACCESSIBILITY_UNBOUND"
                else -> "UNKNOWN"
            },
            readinessDetail = "Account and destination readiness require a fresh WhatsApp observation",
            groupHoldCount = runtime.contacts.listAll().count { it.isGroup && runtime.groupSettings.row(it)["paused"] == true },
            unresolvedEffectCount = runtime.memory.unresolvedGroupEffectCount(),
        )
    }

    fun start() {
        RuntimeStatusRegistry.startRefreshJob(scope) {
            while (kotlinx.coroutines.currentCoroutineContext().isActive) {
                try {
                    RuntimeStatusRegistry.replace(sampleOverride?.invoke() ?: refreshOnce())
                    RuntimeStatusRegistry.recordRefreshError(null)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    // Keep the last observation and retry on the next bounded tick.
                    RuntimeStatusRegistry.recordRefreshError(Redactor.safeDiagnostic(error))
                }
                settle()
            }
        }
    }
}
