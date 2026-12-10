/**
 * AvatarProfile.kt — Seller avatar profile with consent and media metadata.
 * 
 * Profile state machine: NOT_SET_UP → CONSENTED → UPLOADING → PROCESSING →
 * PREVIEW_READY → READY, with FAILED and REVOKED.
 * Enabled is a separate shop-scoped setting, default false.
 */
package co.sanaa.agent.avatarads

import co.sanaa.agent.core.TerminalShopIdentity

/** Profile state enumeration per AA-01. */
enum class ProfileState {
    NOT_SET_UP, CONSENTED, UPLOADING, PROCESSING, PREVIEW_READY, READY, FAILED, REVOKED
}

/** Immutable avatar profile bounded to a shop and seller identity. */
data class AvatarProfile(

  /** Unique profile ID within the shop. */
  val profileId: String,

  /** Seller identity (Terminal scope). */
  val sellerScope: String,

  /** Current profile state. */
  val state: ProfileState,

  /** Consent version — ties consent to a specific acknowledgment UI. */
  val consentVersion: String,

  /** Face clip media hash (SHA-256 of uploaded/processed bytes). */
  val faceMediaHash: String,

  /** Clipped face duration in seconds. */
  val clipDurationSeconds: Int,

  /** Max 20 seconds; validated at upload. */
  val maxAllowedDuration: Int = 20,

  /** Render version — increments when composition parameters change. */
  val renderVersion: Int,

  /** Preview approval ID — seller-approved version. */
  val previewApprovalId: String,

  /** Shop scope at profile creation. */
  val shopScope: String,

  /** Profile creation epoch (ms). */
  val createdAt: Long,

  /** Last state transition epoch (ms). */
  val lastTransitionAt: Long) {

  /** Whether profile is READY for use in video ads. */
  val isReady: Boolean
    get() = state == ProfileState.READY

  /** Whether profile may be uploaded/transitioned (state allows it). */
  val canUpload: Boolean
    get() = state == ProfileState.CONSENTED || state == ProfileState.UPLOADING ||
        state == ProfileState.PROCESSING || state == ProfileState.PREVIEW_READY || state == ProfileState.READY
)

/** AvatarProfile object with factory and utility functions. */
object AvatarProfile {

  /** Create a new profile initialized to NOT_SET_UP. */
  fun create(profileId: String, sellerScope: String): AvatarProfile {
    val now = System.currentTimeMillis()
    return AvatarProfile(
      profileId = profileId,
      sellerScope = sellerScope,
      state = ProfileState.NOT_SET_UP,
      consentVersion = "",
      faceMediaHash = "",
      clipDurationSeconds = 0,
      renderVersion = 0,
      previewApprovalId = "",
      shopScope = sellerScope,
      createdAt = now,
      lastTransitionAt = now
    )
  }

  /** Transition to a new state, updating timestamps. */
  fun transitionTo(profile: AvatarProfile, newState: ProfileState,
                   newConsentVersion: String = "",
                   newFaceMediaHash: String = "",
                   newRenderVersion: Int = profile.renderVersion + 1,
                   newPreviewApprovalId: String = ""): AvatarProfile {
    return AvatarProfile(
      profileId = profile.profileId,
      sellerScope = profile.sellerScope,
      state = newState,
      consentVersion = newConsentVersion,
      faceMediaHash = newFaceMediaHash,
      clipDurationSeconds = profile.clipDurationSeconds,
      renderVersion = newRenderVersion,
      previewApprovalId = newPreviewApprovalId,
      shopScope = profile.shopScope,
      createdAt = profile.createdAt,
      lastTransitionAt = System.currentTimeMillis()
    )
  }

  /** Reset profile to NOT_SET_UP (e.g., on shop switch). */
  fun reset(profile: AvatarProfile): AvatarProfile =
    AvatarProfile(
      profileId = profile.profileId,
      sellerScope = profile.sellerScope,
      state = ProfileState.NOT_SET_UP,
      consentVersion = "",
      faceMediaHash = "",
      clipDurationSeconds = profile.clipDurationSeconds,
      lastTransitionAt = System.currentTimeMillis()
    )
}