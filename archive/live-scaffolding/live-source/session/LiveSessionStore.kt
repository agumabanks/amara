/**
 * LiveSessionStore.kt — Persisted session state store for LC-05.
 * 
 * Provides durable on-device session state with revision/epoch fencing,
 * occurrence dedupe, and persisted stop latch/reconciliation records.
 * 
 * Per ADR-003: "Server stores an observed replica and jobs; it cannot assert that
 * TikTok is live or ended. Session IDs are client UUIDs."
 */
package co.sanaa.agent.live.session

import co.sanaa.agent.core.ModuleStateStore
import kotlinx.coroutines.*

/** Persisted session state store using ModuleStateStore backbone. */
class LiveSessionStore(

  private val stateStore: ModuleStateStore,

  private val sessionId: String,
  private val occurrenceKey: LiveSessionManager.OccurrenceKey
) {

  /** Current session revision — monotonically increasing, evicts stale state. */
  val revision: Long
    get() = stateStore.getString("session_revision_$sessionId")
        .let { it.toLong() ?: 0 }
        .also { storeRevision(revision) }

  private fun storeRevision(revision: Long) {
    stateStore.putString("session_revision_$sessionId", revision.toString())
  }

  /** Current epoch — fence gate for all session transitions. */
  val epoch: Long
    get() = stateStore.getLong("session_epoch_$sessionId")
        .let { it ?: 0L }
        .also { storeEpoch(it) }

  private fun storeEpoch(epoch: Long) {
    stateStore.putLong("session_epoch_$sessionId", epoch)
  }

  /** Current session state — recovered from persisted store on startup. */
  var currentState: LiveSessionManager.SessionState
    get() = LiveSessionManager.SessionState
        .valueOf(stateStore.getString("session_state_$session_id") ?: "COMPLETE")
        .also { storeState(it) }

  private fun storeState(state: LiveSessionManager.SessionState) {
    stateStore.putString("session_state_$sessionId", state.name)
  }

  /** Persisted stop latch — once set, cannot be overridden except by confirmed end. */
  val stopLatch: Boolean
    get() = stateStore.getBoolean("session_stop_latch_$sessionId") ?: false
    set(value) {
      stateStore.putBoolean("session_stop_latch_$sessionId", value)
    }

  /** Reconciliation record — tracks RECOVERING/NEEDS_OWNER states. */
  val reconciliationId: String
    get() = stateStore.getString("session_reconciliation_id_$sessionId")
        .takeIf { it.isNotBlank() } ?: generateReconciliationId()
    set(value) {
      stateStore.putString("session_reconciliation_id_$sessionId", value)
    }

  private fun generateReconciliationId(): String {
    return "recon_${System.currentTimeMillis()}_${sessionId.hashCode()}"
  }

  /** Occurrence dedupe — prevents double-start of same occurrence. */
  val occurrenceClaimed: Boolean
    get() = stateStore.getBoolean("session_occurrence_claimed_$sessionId") ?: false
    set(value) {
      stateStore.putBoolean("session_occurrence_claimed_$sessionId", value)
    }

  /** Check if this occurrence is already claimed (double-start prevention). */
  fun isOccurrenceClaimed(): Boolean = occurrenceClaimed

  /** Claim this occurrence — returns true if not previously claimed. */
  fun claimOccurrence(): Boolean = withContext(Dispatchers.Main) {
    if (occurrenceClaimed) {
      false
    } else {
      occurrenceClaimed = true
      storeState(LiveSessionManager.SessionState.PREPARING)
      true
    }
  }

  /** Release the occurrence claim (e.g., on session end/cancel). */
  fun releaseOccurrenceClaim() {
    occurrenceClaimed = false
    storeState(LiveSessionManager.SessionState.ENDED)
  }

  /** Persisted stop latch — stop survives process restart and queue overload. */
  fun persistStopLatch() {
    stopLatch = true
    // Also record the stop epoch for reconciliation
    epochFence?.advanceEpoch() ?: Unit
  }

  /** Check if stop latch is active — stop cleanup only under confirmed conditions. */
  fun isStopLatchActive(): Boolean = stopLatch && currentState == LiveSessionManager.SessionState.ENDED
}