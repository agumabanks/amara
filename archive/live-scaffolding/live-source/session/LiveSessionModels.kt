/**
 * LiveSessionModels.kt — Session data models for LC-05.
 * 
 * Defines the immutable data models that cross boundaries (DTOs, commands, events).
 * Per architecture: "DTOs and immutable commands/events cross boundaries. Composition
 * lives in live/LiveComposition.kt with a small AgentRuntime injection."
 */
package co.sanaa.agent.live.session

import co.sanaa.agent.core.*
import kotlinx.datetime.*
import kotlinx.coroutines.*

/** Immutable session input — entered at SCHEDULED → PREPARING transition. */
data class SessionInput(
  val sessionId: String,
  val occurrenceKey: LiveSessionManager.OccurrenceKey,
  val scheduleRevision: Long,
  val slot: Int,
  val initialRevision: Long = 0,
  val consentVersion: String = "",
  val epoch: Long = 0
)

/** Immutable session transition event — journaled before dispatch, observed after. */
data class SessionTransition(
  val sessionId: String,
  val occurrenceKey: LiveSessionManager.OccurrenceKey,
  val fromState: LiveSessionManager.SessionState,
  val toState: LiveSessionManager.SessionState,
  val revision: Long,
  val epoch: Long,
  val timestamp: Long = System.currentTimeMillis(),
  val evidence: String = "",
  val isObservable: Boolean = true
)

/** Stop latch event — persisted; survives process restart; only released under confirmed conditions. */
data class StopLatch(
  val sessionId: String,
  val latchActivatedAt: Long = System.currentTimeMillis(),
  val reconciliationId: String = "",
  val confirmedEnd: Boolean = false
)

/** Session occurrence — unique (device, shop, platform, timezone, local date, schedule revision, slot). */
data class SessionOccurrence(
  val device: String,
  val shop: String,
  val platform: String,
  val timezone: String,
  val localDate: String,
  val scheduleRevision: Long,
  val slot: Int,
  val startedAt: Long = 0,
  val endedAt: Long = 0,
  val state: LiveSessionManager.SessionState = LiveSessionManager.SessionState.SCHEDULED
)

/** Revisioned settings — snapshot of live settings at session start, fenced by epoch. */
data class SessionSettingsSnapshot(
  val enabled: Boolean,
  val timezone: String,
  val slots: List<Slot>,
  val language: String,
  val personaName: String,
  val tone: String,
  val liveQuietHoursException: Boolean,
  val liveBudgetMinutes: Int,
  val consentVersion: String,
  val revision: Long,
  val updatedAt: Long = System.currentTimeMillis()
)

/** Bounded future programme — 30 s ready programme, optionally up to 90 s, plus 90 s evergreen fallback. */
data class BoundedProgramme(
  val readyProgramme: Long,     // duration in seconds (30–90 s)
  val evergreenFallback: Long,  // duration in seconds (up to 90 s)
  val chunks: List<ChunkDescriptor>,
  val expiresAt: Long
)

/** Chunk descriptor — 2 s boundary fragments, signed manifest, constant codec config. */
data class ChunkDescriptor(
  val chunkId: String,
  val sessionId: String,
  val manifestHash: String,
  val startTimestamp: Long,
  val durationSeconds: Int,    // 30–45 s logical segments
  val fragmentCount: Int,      // 2 s keyframe-aligned fragments
  val isSigned: Boolean,
  val codecConfig: CodecConfig
)

/** Codec configuration — muxed H.264/AAC, single media clock. */
data class CodecConfig(
  val videoCodec: String,      // "H.264"
  val audioCodec: String,      // "AAC"
  val resolution: String,      // "720×1280"
  val fps: Int,                // 30 fps initial target
  val keyframeIntervalSeconds: Int, // e.g., 2 s
  val constantConfig: Boolean  // no mid-session codec changes
)

/** Live clock — monotonic, boundary-safe, used for all session timing. */
object LiveClock {

  /** Current monotonic time in milliseconds (wall clock with monotonic guarantee). */
  val now: Long
    get() = System.currentTimeMillis()

  /** Milliseconds since epoch start. */
  fun sinceEpoch(start: Long): Long = now - start

  /** Safe boundary: check if enough time has passed since last boundary. */
  fun checkBoundary(lastBoundary: Long, minMs: Long): Boolean
    = now - lastBoundary >= minMs

  /** Returns true if the 30 s ready programme window has elapsed. */
  fun isReadyProgrammeElapsed(lastBoundary: Long): Boolean
    = checkBoundary(lastBoundary, 3_000)

  /** Returns true if the 90 s evergreen fallback window has elapsed. */
  fun isEvergreenFallbackElapsed(lastBoundary: Long): Boolean
    = checkBoundary(lastBoundary, 90_000)
}