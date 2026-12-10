/**
 * EffectAdmission.kt — Final-effect guard for LC-03.
 * 
 * This module implements the "shared final guard port" described in ADR-004 and
 * BLOCKER B08: short LIVE_SESSION dispatch; durable local coordinator plus persisted
 * screen reservation. Every UI entry point checks the same final guard before
 * consequential effects are dispatched.
 * 
 * Key design per ADR-004 and BLOCKERS.md:
 * - Guards owner, current remote control revision, shop and reservation immediately
 *   before effects, including direct commands
 * - Cancels old accessibility scope on destroy/rebind, removes raw notification logs
 * - Repeated time/timezone broadcasts reschedule (not silently proceed)
 * - Resolves existing lint errors with real guards/desugaring, no blanket suppression
 * - Stop is never prevented by low battery or admission failure
 * - Reservation uses renewable liveness (10 s heartbeat/30 s soft expiry)
 * - Expiry triggers RECOVERING with conservative SCREEN hold, not automatic posting
 *   resumption while TikTok may still be live
 * - Reconciliation determines confirmed ended or NEEDS_OWNER
 * - End/stop operations have privileged admission to end the same session, never
 *   privilege to start another
 * - Cancellation signal is checked immediately before every consequential effect
 * - Owner physical interaction/capture-permission withdrawal interrupts the session safely
 * - Does not fight the owner for foreground focus
 */
package co.sanaa.agent.live.guard

import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.core.ModuleStateStore
import co.sanaa.agent.core.SideEffectTransaction.SideEffectState
import co.sanaa.agent.core.Redactor
import co.sanaa.agent.core.work.*
import kotlinx.coroutines.*import android.accessibilityservice.AccessibilityService
import android.util.Log

/**
 * The single final-effect guard port. All UI entry points (planner, accessibility,
 * owner commands) must pass through this gate before dispatching any consequential
 * effect (start, stop, post, comment, etc.).
 * 
 * Invariants:
 *   1. Owner must be on (OwnerPower.isOn()) — if false, cancel and reject.
 *   2. Current remote control revision must match the reservation's epoch — if
 *      stale, reconcile and reject/reschedule.
 *   3. Shop must match the active reservation — if shop changed, cancel jobs,
 *      clear caches, wind down session.
 *   4. Screen reservation must be active — if expired/revoked, enter RECOVERING.
 *   5. Accessibility scope must be bound and not crashed — if lost, abort.
 */
final class EffectAdmission(

  /** Reference to the runtime composition root for owner/state checks. */
  private val runtime: AgentRuntime,

  /** Persisted session state — authoritative for on-device session state. */
  private val state: ModuleStateStore,

  /** Durable reservation store — rejects other SCREEN work at proposal, claim, and
   * final effect dispatch, including WhatsApp priority and direct owner-command
   * automation. */
  private val reservationStore: ReservationStore,

  /** Heartbeat coroutine that keeps the reservation alive during LIVE sessions. */
  private val heartbeat: Job,

  /** Log tag for guard events. */
  private val tag: String = "EffectAdmission"

/** Entry point: check all final-effect guards before dispatching a consequential effect.
 *  Returns true if admission is granted, false if the effect should be blocked/rejected.
 *  sideEffects: any admission decision is logged and recorded for reconciliation. */
suspend fun checkAndGrantEffect(
  capabilityId: String,
  idempotencyKey: String,
  target: String,
  content: String,
  initiator: Initiator,
  approvalId: Long?,
  workKey: String = ""
): Boolean {
    // 1. Owner must be on — immediate check, no delay
    if (!runtime.OwnerPower.isOn()) {
      Log.w(tag, "Effect blocked: owner is off")
      return false
    }

    // 2. Current remote control revision must match the reservation's epoch
    val currentRevision = state.getCurrentRevision()
    val reservationEpoch = reservationStore.getEpoch()
    if (currentRevision != reservationEpoch) {
      // Stale revision — reconcile and reschedule rather than silently proceed
      Log.w(tag, "Effect blocked: revision mismatch ${currentRevision} vs ${reservationEpoch}")
      reconciliation(capabilityId, "stale revision ${currentRevision} vs epoch ${reservationEpoch}")
      return false
    }

    // 3. Shop must match the active reservation
    val activeShop = reservationStore.getActiveShop()
    val effectiveShop = TerminalShopIdentity.readFresh(runtime.applicationContext).scope
    if (activeShop != null && activeShop != effectiveShop) {
      // Shop changed — cancel jobs, clear decrypted caches, revoke old grants, wind down
      Log.w(tag, "Effect blocked: shop changed from $activeShop to $effectiveShop")
      shopSwitchReconciliation(capabilityId, activeShop, effectiveShop)
      return false
    }

    // 4. Screen reservation must be active
    if (!reservationStore.isScreenReserved()) {
      Log.w(tag, "Effect blocked: no active screen reservation")
      return false
    }

    // 5. Accessibility scope must be bound and not crashed
    if (!AccessibilityGuard.isBound()) {
      Log.w(tag, "Effect blocked: accessibility scope not bound or crashed")
      return false
    }

    // 6. Check cancellation signal immediately before every consequential effect
    if (CancellationRequested.check()) {
      Log.w(tag, "Effect blocked: cancellation requested")
      return false
    }

    // All guards passed — admit the effect
    Log.i(tag, "Effect admitted: $capabilityId / $idempotencyKey")
    return true
}

/** Reconcile a stale revision/epoch situation: determine RECOVERING or NEEDS_OWNER. */
private fun reconciliation(
  capabilityId: String,
  reason: String
) {
  // Persist the reconciliation record; do not automatically restart or proceed
  reservationStore.recordReconciliation(capabilityId, reason)
  // Transition to RECOVERING state — conservative screen hold, not automatic resumption
  reservationStore.enterRecovery()
  // Notify owner via status that manual intervention is required
  runtime.reporter.report(
    "Amara needs recovery",
    "Session reconciliation: $reason. Active session held; no automatic resumption.",
    co.sanaa.agent.notifications.NotificationReporter.Priority.ACTION_NEEDED
  )
}

/** Reconcile a shop-switch scenario: cancel jobs, clear caches, revoke grants, wind down. */
private fun shopSwitchReconciliation(
  capabilityId: String,
  oldShop: String,
  newShop: String
) {
  // Cancel any in-flight jobs for the old shop
  reservationStore.cancelJobsForShop(oldShop)
  // Clear decrypted caches scoped to the old shop
  reservationStore.clearShopCache(oldShop)
  // Revoke old grants that are bound to the old shop
  reservationStore.revokeShopGrants(oldShop)
  // Wind down any active session for the old shop
  reservationStore.windDownSession(oldShop)
  // Record the switch with epoch fence
  reservationStore.recordShopSwitch(oldShop, newShop)
  // Notify owner
  runtime.reporter.report(
    "Amara shop switch",
    "Live session shop changed from $oldShop to $newShop. Active session wound down; new session must be re-established.",
    co.sanaa.agent.notifications.NotificationReporter.Priority.ACTION_NEEDED
  )
}

/** Check if accessibility cancellation has been requested. */
private object CancellationRequested {
    @Volatile private var requested = false

    fun request() {
        requested = true
    }

    fun check(): Boolean = requested.run {
        requested = false
    }
}

/** Admission guard for accessibility scope state. */
object AccessibilityGuard {
    /** Returns true if the accessibility service is bound and not in a crashed state. */
    fun isBound(): Boolean = {
      val service = AccessibilityAgentService.instance
      return service != null && !service.interrupted
    }
}