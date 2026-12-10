/**
 * AvatarAdsSettingsRepository — persistent settings storage.
 * Uses simple JSON string operations (no external library dependencies).
 */
package co.sanaa.agent.avatarads

import co.sanaa.agent.core.KeystoreVault
import co.sanaa.agent.core.TerminalShopIdentity

private fun indexOfJson(str: String, key: String): String? {
  val keyQuoted = "\"" + key + "\":"
  val start = str.indexOf(keyQuoted)
  if (start < 0) return null
  val valStart = start + keyQuoted.length
  val remaining = str.substring(valStart)
  val endIdx = remaining.indexOf(",")
  if (endIdx >= 0) return remaining.substring(0, endIdx).replace("\"", "")
  val endIdx2 = remaining.indexOf("}")
  if (endIdx2 >= 0) return remaining.substring(0, endIdx2).replace("\"", "")
  return remaining.replace("\"", "")
}

private fun indexOfJsonInt(str: String, key: String): Int {
  val valStr = indexOfJson(str, key) ?: return 0
  return valStr.toIntOrElse(0)
}

private fun indexOfJsonLong(str: String, key: String): Long {
  val valStr = indexOfJson(str, key) ?: return System.currentTimeMillis()
  return valStr.toLongOrElse(System.currentTimeMillis())
}

/** Avatar Ads settings repository with Keystore persistence. */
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
        return deserializeSettingsFromRaw(raw)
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
private fun String.deserializeSettingsFromRaw(raw: String): AvatarAdsSettings {
    val mode = indexOfJson(this, "mode") ?: AvatarAdsMode.NOT_SET_UP
    val profileState = indexOfJson(this, "profileState") ?: "not_set_up"
    val shopScope = indexOfJson(this, "shopScope") ?: TerminalShopIdentity.readFresh("").scope
    val profileVersion = indexOfJsonInt(this, "profileVersion")
    val consentVersion = indexOfJson(this, "consentVersion") ?: ""
    val faceMediaHash = indexOfJson(this, "faceMediaHash") ?: ""
    val renderVersion = indexOfJsonInt(this, "renderVersion")
    val previewApprovalId = indexOfJson(this, "previewApprovalId") ?: ""
    val setupEpochMs = indexOfJsonLong(this, "setupEpochMs")
    val toggleEpochMs = indexOfJsonLong(this, "toggleEpochMs")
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