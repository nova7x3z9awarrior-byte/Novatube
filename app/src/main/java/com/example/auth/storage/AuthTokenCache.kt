package com.example.auth.storage

import com.example.auth.model.AuthTokenCacheEntry
import com.example.auth.model.StoredAccount
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory expiry-aware Authorization header cache (~60 minutes) keyed by account ID
 * and bound to the account's current refresh token identity.
 */
class AuthTokenCache(
  private val clockMillis: () -> Long = { System.currentTimeMillis() },
) {
  private val cache = ConcurrentHashMap<String, AuthTokenCacheEntry>()

  fun put(account: StoredAccount, tokenType: String = account.tokenType, rawExpiresAtMillis: Long) {
    if (account.accessToken.isBlank()) return
    val now = clockMillis()
    val cappedExpiry =
      minOf(
        rawExpiresAtMillis,
        now + AuthTokenCacheEntry.CACHE_MAX_TTL_MILLIS,
      )
    val headerPrefix = if (tokenType.equals("Bearer", ignoreCase = true)) "Bearer" else tokenType
    val entry =
      AuthTokenCacheEntry(
        accountId = account.accountId,
        refreshTokenFingerprint = fingerprint(account.refreshToken),
        accessToken = account.accessToken,
        authorizationHeader = "$headerPrefix ${account.accessToken}",
        expiresAtMillis = cappedExpiry,
      )
    cache[account.accountId] = entry
  }

  fun getValidHeader(accountId: String, currentRefreshToken: String?): String? {
    val entry = cache[accountId] ?: return null
    val expectedFingerprint = fingerprint(currentRefreshToken)
    if (entry.refreshTokenFingerprint != expectedFingerprint) {
      cache.remove(accountId)
      return null
    }
    if (!entry.isValid(clockMillis())) {
      cache.remove(accountId)
      return null
    }
    return entry.authorizationHeader
  }

  fun getValidAccessToken(accountId: String, currentRefreshToken: String?): String? {
    val entry = cache[accountId] ?: return null
    if (entry.refreshTokenFingerprint != fingerprint(currentRefreshToken)) {
      cache.remove(accountId)
      return null
    }
    if (!entry.isValid(clockMillis())) {
      cache.remove(accountId)
      return null
    }
    return entry.accessToken
  }

  fun invalidateAccount(accountId: String) {
    cache.remove(accountId)
  }

  fun clearAll() {
    cache.clear()
  }

  companion object {
    fun fingerprint(refreshToken: String?): String {
      if (refreshToken.isNullOrBlank()) return "none"
      val digest = MessageDigest.getInstance("SHA-256").digest(refreshToken.toByteArray(Charsets.UTF_8))
      return digest.take(12).joinToString("") { "%02x".format(it) }
    }
  }
}
