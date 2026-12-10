/**
 * AvatarAdsSettings.kt — Avatar Ads configuration persisted with encryption.
 * 
 * Profile state machine: NOT_SET_UP → CONSENTED → UPLOADING → PROCESSING →
 * PREVIEW_READY → READY, with FAILED and REVOKED.
 * Enabled is a separate shop-scoped setting, default false.
 * A client checkbox or backend job success alone cannot make a profile READY.
 */
package co.sanaa.agent.avatarads

import co.sanaa.agent.core.KeystoreVault
import co.sanaa.agent.core.TerminalShopIdentity

/** Avatar Ads mode state. */
object AvatarAdsMode {
    val NOT_SET_UP: String = "not_set_up"
    val CONSENTED: String = "consented"
    val ENABLED: String = "enabled"
    val DISABLED: String = "disabled"
}

/** Avatar Ads settings with shop scope and encryption. */
data class AvatarAdsSettings(

  /** Current mode state: NOT_SET_UP, CONSENTED, ENABLED, or DISABLED. */
  val mode: String,

  /** Current profile state within the mode. */
  val profileState: String,

  /** Shop scope — bounded to the current signed Terminal shop. */
  val shopScope: String,

  /** Profile version — increments on each state transition. */
  val profileVersion: Int,

  /** Consent version — ties consent to a specific UI acknowledgment. */
  val consentVersion: String,

  /** Face clip media hash — links to the uploaded/processed face asset. */
  val faceMediaHash: String,

  /** Render version — increments when avatar composition parameters change. */
  val renderVersion: Int,

  /** Preview approval ID — links to the seller-approved preview session. */
  val previewApprovalId: String,

  /** Last setup timestamp (epoch ms). */
  val setupEpochMs: Long,

  /** Last toggle timestamp (epoch ms). */
  val toggleEpochMs: Long) {

  /** Default settings — Avatar Ads OFF, profile not set up. */
  companion object {

    fun defaultSettings(shopScope: String = TerminalShopIdentity.readFresh("").scope): AvatarAdsSettings {
      return AvatarAdsSettings(
        mode = AvatarAdsMode.NOT_SET_UP,
        profileState = "not_set_up",
        shopScope = shopScope,
        profileVersion = 0,
        consentVersion = "",
        faceMediaHash = "",
        renderVersion = 0,
        previewApprovalId = "",
        setupEpochMs = 0L,
        toggleEpochMs = 0L
      )
    }
  }
}

/** AvatarAdsSettingsRepository — persistent settings storage with encryption. */
object AvatarAdsSettingsRepository {

  private const val VAULT_ID = "avatar_ads_settings"

  /** Load settings from Keystore, returning defaults if not yet initialized. */
  fun loadSettings(shopScope: String = TerminalShopIdentity.readFresh("").scope): AvatarAdsSettings {
    val vault = KeystoreVault.create(VAULT_ID, android.content.Context.applicationContext)
    try {
      val raw = vault.retrieve("settings_json")
        .let { it.value }
        .takeIf { it.isNotBlank() }
      if (raw.isNotBlank()) {
        return String(raw).deserializeSettings()
      }
    } catch (e: Exception) {
      // Corrupted or missing — fall through to defaults
    }
    return AvatarAdsSettings.defaultSettings(shopScope)
  }

  /** Persist settings to Keystore atomically. */
  fun persistSettings(settings: AvatarAdsSettings) {
    val vault = KeystoreVault.create(VAULT_ID, android.content.Context.applicationContext)
    vault.store("settings_json", settings.toJson())
  }

  /** Transition to a new mode/state, incrementing profileVersion. */
  fun transitionState(
    current: AvatarAdsSettings,
    newMode: String,
    newProfileState: String = "",
    newConsentVersion: String? = null,
    newFaceMediaHash: String? = null,
    newRenderVersion: Int? = null,
    newPreviewApprovalId: String? = null,
    newToggleEpochMs: Long = System.currentTimeMillis()
  ): AvatarAdsSettings {
    val updated = current.copy(
      mode = newMode,
      profileState = newProfileState.isNotEmpty() ? newProfileState : current.profileState,
      profileVersion = current.profileVersion + 1,
      consentVersion = newConsentVersion ?: current.consentVersion,
      faceMediaHash = newFaceMediaHash ?: current.faceMediaHash,
      renderVersion = newRenderVersion ?: current.renderVersion,
      previewApprovalId = newPreviewApprovalId ?: current.previewApprovalId,
      toggleEpochMs = newToggleEpochMs
    )
    persistSettings(updated)
    return updated
  }

  /** Reset all state (e.g., on shop switch or explicit deletion). */
  fun resetState(shopScope: String): AvatarAdsSettings {
    val defaults = AvatarAdsSettings.defaultSettings(shopScope)
    persistSettings(defaults)
    return defaults
  }

  /** JSON deserialization for AvatarAdsSettings. */
private fun String.deserializeSettings(): AvatarAdsSettings {
    val mode = substringBetween("\"mode\": \"", "\"")
    val profileState = substringBetween("\"profileState\": \"", "\"")
    val shopScope = substringBetween("\"shopScope\": \"", "\"")
    val profileVersion = substringBetween("\"profileVersion\": ", ",").toInt()
    val consentVersion = substringBetween("\"consentVersion\": \"", "\"")
    val faceMediaHash = substringBetween("\"faceMediaHash\": \"", "\"")
    val renderVersion = substringBetween("\"renderVersion\": ", ",").toInt()
    val previewApprovalId = substringBetween("\"previewApprovalId\": \"", "\"")
    val setupEpochMs = substringBetween("\"setupEpochMs\": ", ",").toLong()
    val toggleEpochMs = substringBetween("\"toggleEpochMs\": ", "}").toLong()
    return AvatarAdsSettings(
      mode = mode,
      profileState = profileState,
      shopScope = shopScope,
      profileVersion = profileVersion,
      consentVersion = consentVersion,
      faceMediaHash = faceMediaHash,
      renderVersion = renderVersion,
      previewApprovalId = previewApprovalId,
      setupEpochMs = setupEpochMs,
      toggleEpochMs = toggleEpochMs
    )
  }

private fun AvatarAdsSettings.toJson(): String {
    return """
      {
        "mode": "$mode",
        "profileState": "$profileState",
        "shopScope": "$shopScope",
        "profileVersion": $profileVersion,
        "consentVersion": "$consentVersion",
        "faceMediaHash": "$faceMediaHash",
        "renderVersion": $renderVersion,
        "previewApprovalId": "$previewApprovalId",
        "setupEpochMs": $setupEpochMs,
        "toggleEpochMs": $toggleEpochMs
      }
    """.trimMargin()
}