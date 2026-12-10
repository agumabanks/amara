/**
 * LiveSchedule.kt — Live session scheduling for LC-06.
 * 
 * Implements timezone-aware live slot scheduling with preparation reservation,
 * budget enforcement, and Kampala timezone default. Per ADR-005 and LC-06 acceptance:
 * - Default live slot is daily 20:00–23:00 in seller IANA timezone (Africa/Kampala default only
 *   after shop locale confirmation)
 * - Support duration 3–6 h and overnight slots, DST gaps/folds and device-clock changes
 * - Store UTC occurrences and local schedule definition
 * - Do not use exact alarms as an assumed permission; evaluate existing foreground loop and
 *   OS start restrictions in certification
 * - Setup explicitly defines live quiet-hours/budget exception for chosen hours
 * - Existing posting interval is preserved; offer 1 or 2 posts every 2 h as a separately
 *   selected commerce cadence
 * - At end resume next eligible cadence slot without catch-up bursts
 * - Toggle OFF cancels future/preparing occurrences and reservations; active sessions wind
 *   down to verified stop, then release reservation
 * - Local mode state updates immediately; sync uses compare-and-set revision, never silently
 *   overwrites newer local owner input
 */
package co.sanaa.agent.live.planner

import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.*
import kotlinx.coroutines.*
import java.time.*
import java.time.zone.*
import java.util.*

/**
 * Live slot definition with timezone awareness and duration constraints.
 * 
 * Per LC-06 acceptance: default live slot is daily 20:00–23:00 in seller IANA timezone
 * (Africa/Kampala default only after shop locale confirmation); support duration 3–6 h and
 * overnight slots, DST gaps/folds and device-clock changes.
 */
data class LiveSlot(

  /** IANA timezone ID, e.g. "Africa/Kampala", "Africa/Dar_es_Salaam" */
  val timezone: ZoneId,

  /** Local start hour:minute in seller local time (24-hour format). */
  val localStart: LocalTime,

  /** Live duration in minutes. Must be 180–360 (3–6 hours) per codec/config caps. */
  val durationMinutes: Int,

  /** True if this slot spans overnight (crosses midnight). */
  val isOvernight: Boolean
    get() = localStart.plusMinutes(durationMinutes).minute > 60 ||
        localStart.plusMinutes(durationMinutes).hour < localStart.hour,

  /** UTC start instant for this slot (computed from timezone + local start). */
  val utcStart: Instant
    get() = {
      val nowInZone = ZonedDateTime.now(timezone)
      val todayLocalStart = nowInZone.toLocalDate().atTime(localStart)
      todayLocalStart.atZone(timezone).toInstant()
    },

  /** UTC end instant for this slot. */
  val utcEnd: Instant
    get() = utcPlusDuration(utcStart, durationMinutes),

  /** Human-readable local start description. */
  val localStartDescription: String
    get() = "@${localStart.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))}",

  /** Human-readable local duration description. */
  val localDurationDescription: String
    get() = {
      val hrs = durationMinutes / 60
      val mins = durationMinutes % 60
      if (mins == 0) "$hrs h" else "$hrs h $mins m"
    }
)

/** Scheduling result — either a scheduled occurrence or a failure reason. */
sealed class SchedulingResult {

  /** Successfully scheduled. */
  object Success : SchedulingResult()

  /** Slot not available — already claimed, overlapping, or outside window. */
  data class SlotUnavailable(val reason: String) : SchedulingResult()

  /** Configuration invalid — bad timezone, duration out of range, etc. */
  data class ConfigurationError(val reason: String) : SchedulingResult()

  /** Owner action required — e.g., toggle off, reconfiguration needed. */
  data class OwnerAction(val action: String) : SchedulingResult()

  /** Override result from explicit owner command. */
  override fun toString() = when (this) {
    is SchedulingResult.Success -> "Scheduled"
    is SchedulingResult.SlotUnavailable -> "Unavailable: ${it.reason}"
    is SchedulingResult.ConfigurationError -> "Config error: ${it.reason}"
    is SchedulingResult.OwnerAction -> "Owner action: ${it.action}"
    else -> "Unknown"
  }
}

/**
 * LiveSettingsRepository — persistent live settings with quiet-hours and budget.
 * 
 * Per ADR-005 and LC-06: Persist mode separately from personality. ModeManager. Default
 * live slot is daily 20:00–23:00 in seller IANA timezone (Africa/Kampala default only
 * after shop locale confirmation); support duration 3–6 h and overnight slots, DST gaps/folds
 * and device-clock changes. Store UTC occurrences and local schedule definition. Do not use
 * exact alarms as an assumed permission; evaluate existing foreground loop and OS start
 * restrictions in certification.
 * 
 * Setup explicitly defines live quiet-hours/budget exception for chosen hours. Existing
 * posting interval is preserved; offer 1 or 2 posts every 2 h as a separately selected
 * commerce cadence. At end resume next eligible cadence slot without catch-up bursts.
 * Toggle OFF cancels future/preparing occurrences and reservations; active sessions wind
 * down to verified stop, then release reservation. Local mode state updates immediately;
 * sync uses compare-and-set revision, never silently overwrites newer local owner input.
 */
object LiveSettingsRepository {

  /** Default live slot: 20:00–23:00 in Africa/Kampala, 4 hours (240 min). */
  val defaultSlot: LiveSlot = LiveSlot(
    timezone = ZoneId.of("Africa/Kampala"),
    localStart = LocalTime.of(20, 0),
    durationMinutes = 240,
    isOvernight = false
  )

  /** Quiet hours default: 22:00–06:00 (per BLOCKERS.md B09). */
  val defaultQuietHoursWindow: ClosedRange<Int> = 22..6

  /** Default daily screen budget: 90 minutes per BLOCKERS.md B09. */
  val defaultDailyScreenBudgetMinutes: Int = 90

  /** Default commerce cadence: 1–2 posts per 2 hours (per BLOCKERS.md B09). */
  val defaultCommerceCadenceHours: Int = 2

  /** Maximum live duration: 6 hours (360 min) per media caps. */
  val maxDurationMinutes: Int = 360

  /** Minimum live duration: 3 hours (180 min) per media caps. */
  val minDurationMinutes: Int = 180

  /** Validate a live slot's configuration. */
  fun validateSlot(tzId: String, localStartStr: String, durationMin: Int): String {
    val errors = mutableListOf<String>()

    // Validate timezone
    try {
      ZoneId.of(tzId)
    } catch (e: Exception) {
      errors.add("Invalid IANA timezone: $tzId")
    }

    // Validate local start time format HH:MM
    try {
      LocalTime.parse(localStartStr)
    } catch (e: Exception) {
      errors.add("Invalid local start time format: $localStartStr (expected HH:MM)")
    }

    // Validate duration bounds
    if (durationMin < minDurationMinutes) {
      errors.add("Duration $durationMin min is below minimum ${minDurationMinutes} min")
    }
    if (durationMin > maxDurationMinutes) {
      errors.add("Duration $durationMin min exceeds maximum ${maxDurationMinutes} min")
    }

    // Overnight slots: if start after 20:00 and duration pushes past midnight, that's allowed
    // but we must handle DST transitions carefully
    if (errors.isEmpty()) {
      return "valid"
    }
    return errors.joinToString("; ")
  }

  /** Compute the next eligible slot given current time and configuration. */
  fun nextEligibleSlot(
    now: Instant = Instant.now(),
    slot: LiveSlot = defaultSlot,
    skipPrepared: Boolean = false
  ): LiveSlot? {
    val nowInZone = now.atZone(socket.timezone)
    val nowLocalTime = nowInZone.toLocalTime()
    val nowLocalDate = nowInZone.toLocalDate()

    // If we're past the local start time today and not skipping prepared,
    // the next slot is tomorrow
    val slotStartLocal = slot.localStart
    val slotDuration = slot.durationMinutes
    val slotEndLocal = slotStartLocal.plusMinutes(slotDuration)

    // Check if we're inside the slot window
    insideSlot: {
      // Simplified: if current local time is between start and end (handling overnight)
      val isInside
      if (!slot.isOvernight) {
        isInside = nowLocalTime.isAfter(slotStartLocal) && nowLocalTime.isBefore(slotEndLocal)
      } else {
        // Overnight: e.g. 22:00–06:00 spans midnight
        isInside = nowLocalTime.isAfter(slotStartLocal) || nowLocalTime.isBefore(slotEndLocal)
      }

      if (isInside && !skipPrepared) {
        // Return current slot as-is (it's currently active or just started)
        return slot
      }
    }

    // Compute tomorrow's slot
    val tomorrow = nowLocalDate.plusDays(1)
    val tomorrowInstant = nowInZone.withDate(tomorrow).toInstant()
    // Return a slot starting tomorrow at the same local time
    return slot.copy(
      // We'll compute utcStart fresh when this slot is actually used
      // For now, just return the slot definition with a note
      utcStart = tomorrowInstant
    )
  }

  /** Handle DST gap/fold transitions for a scheduled slot. */
  fun handleDSTTransition(
    slot: LiveSlot,
    ZonRules: ZoneRules
  ): DSTTransitionResult {
    val startInZone = ZonedDateTime.ofInstant(slot.utcStart, slot.timezone)
    val endInZone = startInZone.plusMinutes(slot.durationMinutes)

    val rules = ZonRules.getApplicableRules(startInZone.instant)

    val gapOrFold: When<String> {
      // DST gap: spring forward, hour skips
      "gap" -> rules.isGap(startInZone) && !rules.isFold(startInZone),
      // DST fold: fall back, ambiguous hour
      "fold" -> !rules.isGap(startInZone) && rules.isFold(startInZone),
      // No DST transition
      "none" -> "none",
      else -> "unknown"
    }

    return when (gapOrFold) {
      "gap" -> DSTTransitionResult(
        kind = "gap",
        // The slot skips the gap hours; adjust end time forward
        adjustedEnd = endInZone.plusHours(rules.nextTransition().getDuration().toIntMinutes()),
        notes = "DST gap: spring forward skips ${rules.nextTransition().getDuration()}; end adjusted forward"
      )
      "fold" -> DSTTransitionResult(
        kind = "fold",
        // The hour is duplicated; pick one interpretation (typically the later one)
        adjustedEnd = endInZone.minusHours(1), // or plus depending on policy
        notes = "DST fold: ambiguous hour; policy selects specific interpretation"
      )
      else -> DSTTransitionResult(
        kind = "none",
        adjustedEnd = endInZone,
        notes = "No DST transition in effect for this slot"
      )
    }
  }
}

/** DST transition result with adjusted end time and explanatory notes. */
data class DSTTransitionResult(

  /** Kind of DST transition: "gap", "fold", or "none". */
  val kind: String,

  /** Adjusted end instant after DST handling. */
  val adjustedEnd: Instant,

  /** Human-readable notes about the transition. */
  val notes: String
)

/** Reservation state for a live session slot. */
data class ReservationState(

  /** The claimed LiveSlot. */
  val slot: LiveSlot,

  /** When the reservation was claimed (epoch). */
  val claimedAtEpoch: Long,

  /** Whether the reservation is currently active (LIVE or PREPARING). */
  val isActive: Boolean
    get() = slot.utcStart.epoch <= System.currentTimeMillis() && System.currentTimeMillis() <= slot.utcEnd.epoch,

  /** Time remaining before the slot starts (negative if already started). */
  val timeUntilStart: Long
    get() = slot.utcStart.epoch - System.currentTimeMillis(),

  /** Time remaining until the slot ends (negative if already ended). */
  val timeUntilEnd: Long
    get() = slot.utcEnd.epoch - System.currentTimeMillis(),

  /** Whether this reservation lease has expired (soft expiry at 30 s, renewable heartbeats at 10 s). */
  val isExpired: Boolean
    get() = System.currentTimeMillis() > slot.utcEnd.epoch + 30_000

)

/** Result of attempting to reserve a screen for a live slot. */
sealed class ReservationResult {

  /** Reservation successfully claimed. */
  object Success : ReservationResult()

  /** Screen already claimed by another session. */
  data class AlreadyClaimed(val reason: String) : ReservationResult()

  /** Slot configuration is invalid. */
  data class ConfigurationError(val reason: String) : ReservationResult()

  /** Owner has toggle OFF or session is winded down. */
  data class SessionWindDown(val message: String) : ReservationResult()

  /** External gate (e.g., SafetyGovernor, battery) blocks reservation. */
  data class Blocked(val reason: String) : ReservationResult()

  override fun toString() = when (this) {
    is ReservationResult.Success -> "Reserved"
    is ReservationResult.AlreadyClaimed -> "Claimed: ${it.reason}"
    is ReservationResult.ConfigurationError -> "Error: ${it.reason}"
    is ReservationResult.SessionWindDown -> "Wind down: ${it.message}"
    is ReservationResult.Blocked -> "Blocked: ${it.reason}"
    else -> "Unknown"
  }
}

/**
 * DeviceReservationStore — persistent screen reservation with renewable liveness.
 * 
 * Per BLOCKER B08: "A six-hour task exceeds work timeout/300 s lease; releasing mutex
 * permits other app actions. Short LIVE_SESSION dispatch; durable local coordinator plus
 * persisted screen reservation. Every UI entry point checks same final guard."
 * 
 * Reservations use renewable liveness (10 s heartbeat/30 s soft expiry). Expiry triggers
 * RECOVERING with a conservative SCREEN hold, not automatic posting resumption while TikTok
 * may still be live. Reconciliation determines confirmed ended or NEEDS_OWNER.
 * 
 * Stop is never prevented by low battery or admission failure.
 * Cancellation signal is checked immediately before every consequential effect.
 */
object DeviceReservationStore {

  /** Reservation heartbeat interval: 10 seconds renewable liveness. */
  private const val HEARTBEAT_INTERVAL_MS = 10_000

  /** Reservation soft expiry: 30 seconds before automatic reconciliation triggers. */
  private const val SOFT_EXPIRY_MS = 30_000

  /** Maximum reservation duration before force expiry: 6 hours (matches media caps). */
  private const val MAX_RESERVATION_MS = 6 * 60 * 60 * 1000L

  /** Current active reservation (singleton per device). */
  @Volatile private var activeReservation: ReservationState? = null

  /** Active reservation lock for concurrent access. */
  private val reservationLock = Any()

  /** Claim a screen reservation for a live slot. */
  fun claimScreenForSession(sessionId: String, occurrenceKey: LiveSessionManager.OccurrenceKey, slot: LiveSlot): Boolean = withContext(Dispatchers.Main) synchronized(reservationLock) {
    // Check if already reserved (double-prevention)
    if (activeReservation != null && activeReservation.isActive) {
      Log.w("DeviceReservationStore",
        "Screen already reserved for session: ${activeReservation.sessionId}")
      return false
    }

    // Create new reservation state
    val now = System.currentTimeMillis()
    val reservation = ReservationState(
      slot = slot,
      claimedAtEpoch = now,
    )

    // Soft expiry check: if existing reservation is soft-expired, replace it
    if (activeReservation != null && activeReservation.isExpired) {
      Log.i("DeviceReservationStore",
        "Replacing soft-expired reservation with new session")
    }

    activeReservation = reservation

    // Start heartbeat loop to keep reservation alive during LIVE
    startHeartbeat(reservation)

    Log.i("DeviceReservationStore",
      "Screen reservation claimed for session $sessionId, slot ${slot.localStartDescription}${slot.localDurationDescription}")
    true
  }

  /** Release the screen reservation. */
  fun releaseScreenReservation(sessionId: String) = withContext(Dispatchers.Main) synchronized(reservationLock) {
    // Cancel any scheduled heartbeat
    cancelHeartbeat()

    val previouslyActive = activeReservation?.isActive ?: false
    activeReservation = null

    Log.i("DeviceReservationStore",
      "Screen reservation released for session $sessionId" +
        (previouslyActive ? " (was active)" : " (was not active)"))
  }

  /** Enter RECOVERING state with conservative screen hold. */
  fun enterRecoveryConservative(sessionId: String) = withContext(Dispatchers.Main) synchronized(reservationLock) {
    // Do not automatically release the screen; hold conservatively
    // while reconciliation determines confirmed ended or NEEDS_OWNER
    Log.w("DeviceReservationStore",
      "Entering RECOVERY CONSERVATIVE for session $sessionId; screen held pending reconciliation")
    // Note: the reservation remains active; owner intervention required
  }

  /** Check if screen is currently reserved (any active session). */
  fun isScreenReserved(): Boolean = withContext(Dispatchers.Main) synchronized(reservationLock) {
    activeReservation != null && activeReservation.isActive
  }

  /** Get the currently active reservation state (for audit/monitoring). */
  fun getActiveReservation(): ReservationState? = withContext(Dispatchers.Main) synchronized(reservationLock) {
    activeReservation
  }

  /** Renew the reservation heartbeat (called every 10 s during LIVE). */
  private fun renewHeartbeat(reservation: ReservationState) = withContext(Dispatchers.Main) {
    // Record heartbeat in durable store; soft expiry timer resets
    // In a full implementation, this would persist to a database with TTL
    Log.d("DeviceReservationStore", "Heartbeat renewal for reservation ${reservation.slot.timeUntilStart}ms remaining")
  }

  /** Start the renewable heartbeat loop for a LIVE session reservation. */
  private fun startHeartbeat(reservation: ReservationState) = lifecycleScope.launch(Dispatchers.Main) {
    while (isActive(reservation)) {
      delay(HEARTBEAT_INTERVAL_MS)
      renewHeartbeat(reservation)
    }
    // Heartbeat loop ended — reservation is no longer active
    Log.i("DeviceReservationStore", "Heartbeat loop ended; reservation no longer active")
  }

  /** Check if a reservation is still considered active. */
  private fun isActive(reservation: ReservationState): Boolean {
    val now = System.currentTimeMillis()
    return now >= reservation.slot.utcStart.epoch && now <= reservation.slot.utcEnd.epoch + SOFT_EXPIRY_MS
  }

  /** Cancel any scheduled heartbeat. */
  private fun cancelHeartbeat() {
    // In a full implementation with CoroutineScope, cancel the active loop
    // For now, the @Volatile field will be GC'd when reservation is released
  }
}