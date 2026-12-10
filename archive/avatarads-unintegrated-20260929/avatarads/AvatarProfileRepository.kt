/**
 * AvatarProfileRepository — persistent profile storage.
 * Uses simple JSON string operations (no external library dependencies).
 */
package co.sanaa.agent.avatarads

import co.sanaa.agent.core.KeystoreVault
import co.sanaa.agent.core.TerminalShopIdentity

private val TAG = "AvatarProfileRepo"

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

/** Avatar profile repository with Keystore persistence. */
object AvatarProfileRepository {

  private const val VAULT_ID = "avatar_profile"

  /** Load profile for the current shop, or create fresh if none exists. */
  fun loadProfile(currentShopScope: String = TerminalShopIdentity.readFresh("").scope): AvatarProfile {
    val vault = KeystoreVault.create(VAULT_ID, android.content.Context.applicationContext)
    try {
      val raw = vault.retrieve("profile_json")
        .let { it.value }
        .takeIf { it.isNotBlank() }
      if (raw.isNotBlank()) {
        return deserializeProfile(raw, currentShopScope)
      }
    } catch (e: Exception) {
      // Corrupted or missing — create fresh
    }
    return AvatarProfile.create("default", currentShopScope)
  }

  /** Persist profile to Keystore. */
  fun persistProfile(profile: AvatarProfile) {
    val vault = KeystoreVault.create(VAULT_ID, android.content.Context.applicationContext)
    vault.store("profile_json", profile.toJson())
  }

  /** Transition profile state and persist. */
  fun transitionState(
    profile: AvatarProfile,
    newState: ProfileState,
    newConsentVersion: String = "",
    newFaceMediaHash: String = "",
    newRenderVersion: Int = profile.renderVersion + 1,
    newPreviewApprovalId: String = ""
  ): AvatarProfile {
    val updated = AvatarProfile.transitionTo(
      profile, newState, newConsentVersion, newFaceMediaHash,
      newRenderVersion, newPreviewApprovalId
    )
    persistProfile(updated)
    return updated
  }

  /** Reset profile on shop switch or deletion. */
  fun resetProfile(currentShopScope: String): AvatarProfile {
    val fresh = AvatarProfile.create("default", currentShopScope)
    persistProfile(fresh)
    return fresh
  }

  /** Check if profile is READY and enabled for avatar ads. */
  fun isAvatarAdsEnabled(profile: AvatarProfile, adsMode: String): Boolean {
    return profile.isReady && adsMode == "enabled"
  }

  /** JSON deserialization for AvatarProfile. */
private fun String.deserializeProfile(shopScope: String): AvatarProfile {
    val profileId = indexOfJson(this, "profileId") ?: "default"
    val sellerScope = indexOfJson(this, "sellerScope") ?: ""
    val stateName = indexOfJson(this, "state") ?: "NOT_SET_UP"
    val state = ProfileState.valueOf(stateName)
    val consentVersion = indexOfJson(this, "consentVersion") ?: ""
    val faceMediaHash = indexOfJson(this, "faceMediaHash") ?: ""
    val clipDurationSeconds = indexOfJsonInt(this, "clipDurationSeconds")
    val renderVersion = indexOfJsonInt(this, "renderVersion")
    val previewApprovalId = indexOfJson(this, "previewApprovalId") ?: ""
    val createdAt = indexOfJsonLong(this, "createdAt")
    val lastTransitionAt = indexOfJsonLong(this, "lastTransitionAt")
    return AvatarProfile(
      profileId = profileId,
      sellerScope = sellerScope,
      state = state,
      consentVersion = consentVersion,
      faceMediaHash = faceMediaHash,
      clipDurationSeconds = clipDurationSeconds,
      renderVersion = renderVersion,
      previewApprovalId = previewApprovalId,
      shopScope = shopScope,
      createdAt = createdAt,
      lastTransitionAt = lastTransitionAt
    )
  }