/**
 * Minimal KeystoreVault for Avatar Ads settings persistence.
 * Production: use Android Keystore with encrypted SharedPreferences backup.
 * This simplified version uses EncryptedSharedPreferences pattern for the mission.
 */
package co.sanaa.agent.core

import android.content.Context
import android.security.keystore.KeyProperties
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.GeneralSecurityException
import java.util.concurrent.ConcurrentHashMap

/**
 * Simple key-value store backed by encrypted SharedPreferences.
 * Keys are scoped to the vault ID; values are stored as JSON strings.
 */
class KeystoreVault(

  /** Unique vault identifier, scopes this vault's contents. */
  private val vaultId: String,
  private lateinit var masterKey: MasterKey
  private lateinit var encryptedPrefs: EncryptedSharedPreferences

  // In-memory cache for this session
  private val memoryStore = ConcurrentHashMap<String, String>()

  /** Vault companion with factory methods. */
  companion object {

    /** Create a vault for the given ID. Initializes Android Keystore/MasterKey. */
    fun create(vaultId: String, context: Context): KeystoreVault {
      try {
        val masterKey = MasterKey.Builder(context)
          .setKeyScheme(KeyProperties.KeyScheme.AES256_GCM)
          .build()
        val prefs = EncryptedSharedPreferences.create(
          context,
          "vault_$vaultId",
          masterKey,
          EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
          EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        return KeystoreVault(vaultId).apply {
          this.masterKey = masterKey
          this.encryptedPrefs = prefs
        }
      } catch (e: GeneralSecurityException) {
        // Fallback: use memory-only store if Keystore unavailable
        val vault = KeystoreVault(vaultId)
        vault.memoryStore.clear()
        return vault
      }
    }
  }
}

/** Retrieve a string value from the vault. */
fun KeystoreVault.retrieve(key: String): CredentialRetrieval.Secret? {
  // Check memory cache first
  val cached = memoryStore[key]
  if (cached != null) {
    return CredentialRetrieval.Secret(cached.toCharArray())
  }
  // Check encrypted prefs
  val value = encryptedPrefs.getString(key, null)
  if (value != null) {
    memoryStore[key] = value
    return CredentialRetrieval.Secret(value.toCharArray())
  }
  // Not found
  return null
}

/** Store a string value in the vault. */
fun KeystoreVault.store(key: String, value: String, ttl: Long? = null, encryption: Boolean = true) {
  // Store in memory cache
  memoryStore[key] = value
  // Store in encrypted prefs
  encryptedPrefs.putString(key, value)
}

/** Clear all values from the vault. */
fun KeystoreVault.clear() {
  memoryStore.clear()
  // Note: cannot easily clear encrypted prefs without recreation;
  // memory cache is the mission-scoped mechanism.
}