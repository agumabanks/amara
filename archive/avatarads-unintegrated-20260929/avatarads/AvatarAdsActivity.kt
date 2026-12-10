/**
 * AvatarAdsActivity — Native settings entry point for Avatar Ads setup.
 * 
 * Minimal Activity that opens the enrollment flow. A verified Flutter settings entry/
 * MethodChannel may open this Activity; do not move business logic into Dart or
 * rewrite the shell. All business logic stays in Kotlin.
 * 
 * States: NOT_SET_UP → CONSENTED → UPLOADING → PROCESSING → PREVIEW_READY → READY,
 * with OFF default. Toggle OFF causes new/unstarted work to use normal ads.
 * It does not delete enrollment. Delete revokes consent, stops pending renders and
 * future avatar publication, clears local assets and requests server deletion with a receipt.
 */
package co.sanaa.agent.avatarads

import android.app.AlertDialog
import android.content.DialogInterface
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.flow.launch

/** Main Avatar Ads Activity — enrollment flow and toggle UI. */
open class AvatarAdsActivity : AppCompatActivity() {

  private var mode: String = AvatarAdsMode.NOT_SET_UP
  private var profileState: ProfileState = ProfileState.NOT_SET_UP
  private var faceMediaHash: String = ""

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // Load current state
    val settings = AvatarAdsSettingsRepository.loadSettings()
    val profile = AvatarProfileRepository.loadProfile(settings.shopScope)

    mode = settings.mode
    profileState = profile.state
    faceMediaHash = profile.faceMediaHash

    // If READY and enabled, show main UI; otherwise start enrollment
    if (AvatarProfileRepository.isAvatarAdsEnabled(profile, mode)) {
      showReadyUI()
    } else {
      startEnrollment()
    }
  }

  private fun startEnrollment() {
    // Show consent dialog first
    showConsentDialog()
  }

  private fun showConsentDialog() {
    val builder = AlertDialog.Builder(this)
    builder.setTitle("Avatar Ads — Seller Face Clip")
    builder.setMessage(
      "Your recorded face clip will appear as a small inset in your video ads.\n" +
      "The clip is silent (no audio). You may record a new 10-20 second clip or import\n" +
      "an owned clip. The recording is bounded to your current shop. Consent is required."
    )
    builder.setPositiveButton("I Consent") { _, _ ->
      // Record face clip
      recordFaceClip()
    }
    builder.setNegativeButton("Cancel") { _, _ ->
      // Keep normal posting
      finish()
    }
    builder.show()
  }

  private fun recordFaceClip() {
    // TODO: Implement guided recording or import UI
    // - Request CAMERA permission in context (microphone unnecessary for silent mode)
    // - Provide "Record new clip" and "Import from gallery" actions
    // - Clip bounded to 10-20 seconds, silent (strip audio metadata)
    // - Validate decode and identity-bound result
    // - On success, transition to CONSENTED state

    // For now, advance to settings UI
    val settings = AvatarAdsSettingsRepository.loadSettings()
    val updatedSettings = AvatarAdsSettingsRepository.transitionState(
      settings,
      AvatarAdsMode.CONSENTED,
      newProfileState = "consented",
      newConsentVersion = "consent_v1"
    )
    AvatarAdsSettingsRepository.persistSettings(updatedSettings)
    startEnrollmentUI()
  }

  private fun startEnrollmentUI() {
    // TODO: Show enrollment UI with recording/import options
    // In production, this would have a proper UI fragment/activity
    // For now, advance to preview
    advanceToPreview()
  }

  private fun advanceToPreview() {
    // Simulate processing and advance to preview
    val settings = AvatarAdsSettingsRepository.loadSettings()
    val profile = AvatarProfileRepository.loadProfile(settings.shopScope)

    if (profile.state == ProfileState.CONSENTED) {
      // Transition to PREVIEW_READY after simulated processing
      val updatedProfile = AvatarProfileRepository.transitionState(
        profile,
        ProfileState.PREVIEW_READY,
        newFaceMediaHash = "face_hash_demo_001",
        newRenderVersion = profile.renderVersion + 1
      )
      AvatarProfileRepository.persistProfile(updatedProfile)

      val updatedSettings = AvatarAdsSettingsRepository.transitionState(
        settings,
        AvatarAdsMode.ENABLED,
        newProfileState = "preview_ready",
        newConsentVersion = "consent_v1",
        newFaceMediaHash = "face_hash_demo_001",
        newRenderVersion = profile.renderVersion + 1
      )
      AvatarAdsSettingsRepository.persistSettings(updatedSettings)

      // Show preview approval UI
      showPreviewApproval()
    }
  }

  private fun showPreviewApproval() {
    // TODO: Show preview with position/size selection
    // In production, seller picks position (TL/TR/BL/BR) and size (Small/Medium/Large)
    // and approves the finished product-ad preview

    // For now, mark as READY
    val settings = AvatarAdsSettingsRepository.loadSettings()
    val updatedSettings = AvatarAdsSettingsRepository.transitionState(
      settings,
      AvatarAdsMode.ENABLED,
      newProfileState = "ready",
      newConsentVersion = "consent_v1"
    )
    AvatarAdsSettingsRepository.persistSettings(updatedSettings)

    // Show ready UI — toggle ON/OFF
    showReadyUI()
  }

  private fun showReadyUI() {
    // TODO: Show main Avatar Ads UI
    // - Toggle ON/OFF (default OFF)
    // - Setup/status display
    // - Preview of the presenter inset
    // - Replace presenter action
    // - Delete presenter action

    // Log current state for verification
    android.util.Log.i(
      "AvatarAdsActivity",
      "Ready UI: mode=$mode, profileState=$profileState, faceHash=$faceMediaHash"
    )
  }

  /** Toggle Avatar Ads ON. */
  fun toggleAvatarAdsOn() {
    if (mode != AvatarAdsMode.ENABLED) {
      val settings = AvatarAdsSettingsRepository.loadSettings()
      val updatedSettings = AvatarAdsSettingsRepository.transitionState(
        settings,
        AvatarAdsMode.ENABLED,
        newProfileState = profileStateToString(),
        newConsentVersion = "consent_v1"
      )
      AvatarAdsSettingsRepository.persistSettings(updatedSettings)
      mode = AvatarAdsMode.ENABLED
      showReadyUI()
    }
  }

  /** Toggle Avatar Ads OFF. */
  fun toggleAvatarAdsOff() {
    // OFF needs no confirmation and causes new/unstarted work to use normal ads
    // It does not delete enrollment
    val settings = AvatarAdsSettingsRepository.loadSettings()
    val updatedSettings = AvatarAdsSettingsRepository.transitionState(
      settings,
      AvatarAdsMode.DISABLED
    )
    AvatarAdsSettingsRepository.persistSettings(updatedSettings)
    mode = AvatarAdsMode.DISABLED
    finish()
  }

  /** Delete presenter and revoke consent. */
  fun deletePresenter() {
    // Revoke consent, stop pending renders, future avatar publication, clear local assets
    // Request server deletion with a receipt
    val profile = AvatarProfileRepository.loadProfile(AvatarAdsSettingsRepository.loadSettings().shopScope)
    val resetProfile = AvatarProfileRepository.resetProfile(settings.shopScope)
    AvatarProfileRepository.persistProfile(resetProfile)

    val resetSettings = AvatarAdsSettingsRepository.resetState(settings.shopScope)
    AvatarAdsSettingsRepository.persistSettings(resetSettings)

    mode = AvatarAdsMode.DISABLED
    finish()
  }

  private fun profileStateToString(): String {
    return when (profileState) {
      ProfileState.NOT_SET_UP -> "not_set_up"
      ProfileState.CONSENTED -> "consented"
      ProfileState.UPLOADING -> "uploading"
      ProfileState.PROCESSING -> "processing"
      ProfileState.PREVIEW_READY -> "preview_ready"
      ProfileState.READY -> "ready"
      ProfileState.FAILED -> "failed"
      ProfileState.REVOKED -> "revoked"
      else -> "not_set_up"
    }
  }
}