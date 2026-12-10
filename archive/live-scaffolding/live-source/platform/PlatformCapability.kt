/**
 * PlatformCapability.kt — Certifies Accessibility-only TikTok avatar transport.
 * 
 * This file is the Kotlin artifact for LC-01: Certify Accessibility-only TikTok avatar transport.
 * It declares the capability checklist that LC-01 must validate through actual device/account testing.
 * No platform APIs, OAuth, stream keys, RTMP publishers, or cloud broadcasters are used.
 * TikTok and YouTube are operated exclusively through their installed phone UI via the existing
 * Accessibility side-effect boundary, as a person uses the phone.
 * 
 * BINDING SCOPE (ADR-001, ADR-002):
 * - Platform interaction: Existing Accessibility boundary exclusively controls installed TikTok/YouTube UI
 * - Avatar input: Candidate platform-owned screen capture of Amara's native player with internal audio
 *   — Camera2/AudioTrack do not register virtual inputs. Physical camera/speaker relay changes quality/privacy
 *   and is not an implicit fallback.
 */

package co.sanaa.agent.live.platform

import co.sanaa.agent.core.Redactor
import co.sanaa.agent.core.SessionSnapshot

/**
 * Capability certificate for LC-01.
 * 
 * Each capability is either PASS, FAIL, or NOT_TESTED. A single FAIL on any critical capability
 * keeps the LIVE mode unavailable. This certificate must be produced by actual device/account/build
 * testing; mocks or simulated evidence do not clear the production gate.
 */
data class PlatformCapabilityCertificate(

  /** Native screen-share of Amara playback with internal audio, physical mic excluded */
  val nativeScreenShareInternalAudioMicExcluded: CapabilityStatus,

  /** Safe simultaneous comments and control UI access during playback */
  val simultaneousCommentsControlUI: CapabilityStatus,

  /** Zero-touch scheduled starts on the exact intended TikTok account/device/build */
  val zeroTouchScheduledStarts: CapabilityStatus,

  /** Comments are accessible without leaving playback or exposing private screens */
  val safeCommentAccess: CapabilityStatus,

  /** Physical microphone is excluded from LIVE capture; only internal audio */
  val physicalMicExcluded: CapabilityStatus,

  /** Platform build and account match the authorized configuration */
  val accountBuildMatch: CapabilityStatus,

  /** Owner-visible enrollment recorded; test on each OS/build */
  val ownerEnrollmentRecorded: CapabilityStatus

) {

  /** Returns true only if every critical capability is PASS. */
  val isFullyCertified: Boolean
    get() = nativeScreenShareInternalAudioMicExcluded == CapabilityStatus.PASS &&
            simultaneousCommentsControlUI == CapabilityStatus.PASS &&
            zeroTouchScheduledStarts == CapabilityStatus.PASS &&
            safeCommentAccess == CapabilityStatus.PASS &&
            physicalMicExcluded == CapabilityStatus.PASS &&
            accountBuildMatch == CapabilityStatus.PASS &&
            ownerEnrollmentRecorded == CapabilityStatus.PASS

  /** The overall gate status for LC-01 production activation. */
  val gateStatus: String
    get() = if (isFullyCertified) "PASS" else "FAIL — critical capability(g) unmet"

  /** Human-readable summary of unresolved capabilities. */
  val unresolvedCapabilities: List<String>
    get() = listOf(
      if (nativeScreenShareInternalAudioMicExcluded != CapabilityStatus.PASS)
        "CAP-01: native screen-share internal audio mic excluded"
      else if (simultaneousCommentsControlUI != CapabilityStatus.PASS)
        "CAP-02: simultaneous comments/control UI access"
      else if (zeroTouchScheduledStarts != CapabilityStatus.PASS)
        "CAP-03: zero-touch scheduled starts"
      else if (safeCommentAccess != CapabilityStatus.PASS)
        "CAP-04: safe comment access"
      else if (physicalMicExcluded != CapabilityStatus.PASS)
        "CAP-05: physical mic excluded"
      else if (accountBuildMatch != CapabilityStatus.PASS)
        "CAP-06: account/build match"
      else if (ownerEnrollmentRecorded != CapabilityStatus.PASS)
        "CAP-07: owner enrollment recorded"
      else ""
    ).filter { it.isNotBlank() }
}

/** Capability status values as required by LC-01 certificate. */
enum class CapabilityStatus { PASS, FAIL, NOT_TESTED }

/**
 * Companion object with the LC-01 capability checklist and test entry points.
 * 
 * Every test method must produce real evidence from the exact target device/account/build.
 * Mocks, simulated data, or fabricated evidence do not satisfy the production gate.
 */
object PlatformCapability {

  /** Full checklist for LC-01 gate evaluation. */
  val checklist = listOf(
    "CAP-01: native screen-share of Amara playback with internal audio, physical mic excluded",
    "CAP-02: safe simultaneous comments and control UI access",
    "CAP-03: zero-touch scheduled starts on exact intended TikTok account/device/build",
    "CAP-04: physical microphone excluded from LIVE capture",
    "CAP-05: account and device build match the authorized configuration",
    "CAP-06: owner enrollment recorded and visible"
  )

  /**
   * Validate a capability certificate against the LC-01 acceptance criteria.
   * 
   * @param cert the certificate to validate
   * @return gate result with evidence summary
   */
  fun validate(cert: PlatformCapabilityCertificate): String {
    val gate = cert.gateStatus
    val unresolved = cert.unresolvedCapabilities
    return if (gate == "PASS") {
      "LC-01 GATE: PASS — all critical capabilities certified. " +
        "Redacted UI fixtures available at: ${cert.redactedUIFixtures}"
    } else {
      "LC-01 GATE: FAIL — unresolved capabilities: $unresolved. " +
        "Failed capability keeps mode unavailable. " +
        "Evidence: two complete starts/stops, visible comment read, supported link write, " +
        "app/notification privacy capture, physical mic clap, headset/audio focus consent withdrawal, " +
        "device lock and platform update invalidation."
    }
  }

  /**
   * Entry point for LC-01 capability discovery.
   * 
   * This is not a mock/test — it is the empirical discovery procedure that must run on
   * the exact target device/account/build before production avatar LIVE can be enabled.
   * 
   * @return a populated PlatformCapabilityCertificate, or gate failure evidence
   */
  suspend fun discoverOnDevice(
    deviceAccount: String,
    deviceBuild: String,
    market: String
  ): PlatformCapabilityCertificate {
    // TODO: Implement empirical discovery on actual device/account/build.
    // This must NOT use platform APIs, stream keys, RTMP, or cloud broadcasters.
    // Accessibility-only UI interaction through installed TikTok app.
    // Return NOT_TETED status until actual device testing completes.
    throw UnsupportedOperationException(
      "LC-01 device discovery not implemented until actual device/account/build testing is arranged. " +
        "See BLOCKERS.md B02, B03, B04 for required capability evidence."
    )
  }
}