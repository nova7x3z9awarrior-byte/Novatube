package com.example.auth.storage

import android.content.Context
import com.example.auth.model.StoredAccount
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class MultiAccountStorePayload(
  val version: Int = 1,
  val activeAccountId: String? = null,
  val accounts: List<StoredAccount> = emptyList(),
)

interface AccountStorage {
  suspend fun loadAccounts(): MultiAccountStorePayload
  suspend fun saveAccounts(payload: MultiAccountStorePayload)
  suspend fun clearAll()
}

class EncryptedAccountStore(
  context: Context,
  private val cipher: TokenCipher,
  private val json: Json = Json { ignoreUnknownKeys = true },
) : AccountStorage {

  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  override suspend fun loadAccounts(): MultiAccountStorePayload {
    val encrypted = prefs.getString(KEY_ACCOUNTS_PAYLOAD, null) ?: return MultiAccountStorePayload()
    val decrypted = cipher.decrypt(encrypted)
    if (decrypted == null) {
      clearAll()
      return MultiAccountStorePayload()
    }
    return runCatching { json.decodeFromString<MultiAccountStorePayload>(decrypted) }
      .getOrElse {
        clearAll()
        MultiAccountStorePayload()
      }
  }

  override suspend fun saveAccounts(payload: MultiAccountStorePayload) {
    val encoded = json.encodeToString(payload)
    val encrypted = cipher.encrypt(encoded)
    prefs.edit().putString(KEY_ACCOUNTS_PAYLOAD, encrypted).apply()
  }

  override suspend fun clearAll() {
    prefs.edit().remove(KEY_ACCOUNTS_PAYLOAD).apply()
  }

  private companion object {
    const val PREFS_NAME = "velotube_encrypted_accounts"
    const val KEY_ACCOUNTS_PAYLOAD = "accounts_bundle_v1"
  }
}
