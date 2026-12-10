/**
 * LiveSessionManager.kt — Durable on-device session manager for LC-05.
 * 
 * This is the authoritative on-device manager for live session state. Per ADR-003:
 * "Durable on-device manager; backend stores observations. Server cannot assert effects
 * of UI taps. Unknown is a first-class recovery condition."
 * 
 * Session IDs are client UUIDs. Occurrence key is (device, shop, platform, timezone, local date,
 * schedule revision, slot). An exclusive transactional row and monotonically increasing epoch
 * fence all local effects/chunks. Effects are journaled before dispatch and observed afterward;
 * a crash between them produces UNKNOWN, never blind replay.
 * 
 * Normal path: SCHEDULED → PREPARING → LIVE → WINDING_DOWN → ENDED → LOGGING → COMPLETE.
 * Exceptional states: RESCHEDULED, CANCELLED (only before confirmed start), FAILED (known not live),
 * RECOVERING, NEEDS_OWNER (platform status unknown).
 * 
 * A transition requires expected revision/epoch. LIVE needs platform UI evidence, not a
 * successful click. ENDED needs observed end; a missing window is not end proof.
 * Network replica failure cannot undo local truth.
 */
package co.sanaa.agent.live.session

import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.core.ModuleStateStore
import co.sanaa.agent.core.SideEffectTransaction.SideEffectState
import co.sanaa.agent.core.work.*
import kotlinx.coroutines.*

/**
 * LiveSessionManager is authoritative for on-device session state.
 * 
 * Responsibilities:
 * - Manage state transitions with revision/epoch fencing
 * - Persist stop latch and reconciliation records
 * - Dedupe occurrences (prevent double starts)
 * - Reconcile unknown UI states (RECOVERING/NEEDS_OWNER)
 * - Provide UI port for admission gate (EffectAdmission)
 */
open class LiveSessionManager(

  /** Reference to the runtime composition root. */
  private val runtime: AgentRuntime,

  /** Persisted module state store for epoch/revision tracking. */
  private val stateStore: ModuleStateStore,

  /** Durable reservation store for screen claims and epoch fencing. */
  private val reservationStore: ReservationStore,

  /** Unique session ID (client UUID). */
  private val sessionId: String,

  /** Occurrence key: (device, shop, platform, timezone, local date, schedule revision, slot). */
  private val occurrenceKey: OccurrenceKey,

  /** Monotonically increasing epoch fence. */
  private val epochFence: EpochFence,

  /** Current session state. */
  private var currentState: SessionState = SessionState.ENDED,

  /** Last transition revision. */
  private var lastRevision: Long = 0,

  /** Journal of effect dispatches for crash recovery. */
  private val effectJournal: EffectJournal

) {

  /** Current session snapshot — one StateFlow-retained snapshot. */
  val snapshot: SessionSnapshot
    get() = SessionSnapshot(
      state = currentState,
      revision = lastRevision,
      sessionId = sessionId,
      occurrenceKey = occurrenceKey,
      epoch = epochFence.currentEpoch,
      timestamp = System.currentTimeMillis(),
    )

  /** Transition to a new state, requiring expected revision/epoch.
   *  Returns true if transition succeeded, false if guard blocked. */
  suspend fun transitionState(
    newState: SessionState,
    expectedRevision: Long = -1,
    expectedEpoch: Long = -1,
    evidence: String = ""
  ): Boolean = withContext(Dispatchers.Main) {
    // Revision/epoch fence: stale coroutines and media are fenced out
    if (expectedRevision >= 0 && lastRevision != expectedRevision) {
      Log.w("LiveSessionManager",
        "State transition blocked: expected revision $expectedRevision, current $lastRevision")
      effectJournal.record("transitionBlockedStaleRevision", mapOf(
        "expected" to expectedRevision, "current" to lastRevision))
      return false
    }
    if (expectedEpoch >= 0 && epochFence.currentEpoch != expectedEpoch) {
      Log.w("LiveSessionManager",
        "State transition blocked: expected epoch $expectedEpoch, current ${epochFence.currentEpoch}")
      effectJournal.record("transitionBlockedStaleEpoch", mapOf(
        "expected" to expectedEpoch, "current" to epochFence.currentEpoch))
      return false
    }

    // Fence stale coroutines and media before state change
    epochFence.fenceStaleCoroutines()

    // Record the transition in the journal before dispatch
    val now = System.currentTimeMillis()
    lastRevision++
    currentState = newState

    effectJournal.recordTransition(
      sessionId, occurrenceKey, lastRevision, newState, now, evidence)

    Log.i("LiveSessionManager",
      "State transition: ${currentState.name} rev=$lastRevision epoch=${epochFence.currentEpoch}")

    // Post-transition: if entering LIVE, claim screen reservation; if ENDED, release
    when (newState) {
      SessionState.LIVE -> reservationScreenForLive()
      SessionState.ENDED -> reservationRelease()
      SessionState.RECOVERING -> reservationEnterRecovery()
    }

    true
  }

  /** Reserve the screen for LIVE session: claim at -60 min, prepare at -5 min. */
  private fun reservationScreenForLive() {
    if (!reservationStore.claimScreenForSession(sessionId, occurrenceKey)) {
      Log.w("LiveSessionManager", "Failed to claim screen for LIVE session")
      // Enter RECOVERING rather than proceed without screen
      transitionState(SessionState.RECOVERING, evidence = "Screen claim failed")
    }
  }

  /** Release the screen reservation when session ends. */
  private fun reservationRelease() {
    reservationStore.releaseScreenReservation(sessionId)
    effectJournal.record("screenReleased", mapOf("sessionId" to sessionId))
  }

  /** Enter RECOVERING state with conservative screen hold. */
  private fun reservationEnterRecovery() {
    reservationStore.enterRecoveryConservative(sessionId)
    effectJournal.record("enterRecovery", mapOf("sessionId" to sessionId))
  }

  /** Check if current state requires platform UI evidence. */
  fun requiresUiEvidence(state: SessionState): Boolean
    get() = state == SessionState.LIVE || state == SessionState.ENDED

  /** Get the current session state. */
  fun getCurrentState(): SessionState = currentState

/** Session state enumeration per ADR-003. */
enum class SessionState {
    SCHEDULED, PREPARING, LIVE, WINDING_DOWN, ENDED, LOGGING, COMPLETE,
    RESCHEDULED, CANCELLED, FAILED, RECOVERING, NEEDS_OWNER
}

/** Occurrence key for session identification. */
data class OccurrenceKey(
  val device: String,
  val shop: String,
  val platform: String,
  val timezone: String,
  val localDate: String,
  val scheduleRevision: Long,
  val slot: Int
)

/** Epoch fence — monotonically increasing, guards stale coroutines and media. */
class EpochFence(

  private var _currentEpoch: Long = 0,
  private val journal: EffectJournal

) {
  val currentEpoch: Long get() = _currentEpoch

  /** Increment epoch on significant session events. */
  fun advanceEpoch() {
    _currentEpoch++
    journal.record("epochAdvanced", mapOf("newEpoch" to _currentEpoch))
  }

  /** Fence stale coroutines and media — invalidate references that cross epoch boundaries. */
  fun fenceStaleCoroutines() {
    // In a full implementation, this would scan and cancel coroutines,
    // invalidate media references, and reconcile pending work that
    // references an older epoch. For now, record the intent.
    journal.record("fencedStaleCoroutines", mapOf("epoch" to _currentEpoch))
  }
}

/** Persisted effect journal for crash recovery and truthful stale-content handling. */
class EffectJournal(private val db: SessionStateDatabase) {

  fun recordTransition(
    sessionId: String,
    occurrenceKey: OccurrenceKey,
    revision: Long,
    newState: SessionState.SessionState,
    timestamp: Long,
    evidence: String
  ) = db.recordTransition(sessionId, occurrenceKey, revision, newState, timestamp, evidence)

  fun record(event: String, properties: Map<String, Any?> = emptyMap()) = db.recordEvent(event, properties)

  fun recordReconciliation(capabilityId: String, reason: String) = db.recordReconciliation(capabilityId, reason)

  fun finalizeSession(sessionId: String, finalState: SessionState, evidence: String) = db.finalizeSession(
    sessionId, finalState, evidence)
}

/** Session data class for StateFlow retention. */
data class SessionSnapshot(
  val state: SessionState,
  val revision: Long,
  val sessionId: String,
  val occurrenceKey: OccurrenceKey,
  val epoch: Long,
  val timestamp: Long
)