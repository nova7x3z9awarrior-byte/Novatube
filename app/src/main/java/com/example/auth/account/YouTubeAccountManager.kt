package com.example.auth.account

import com.example.auth.api.AuthServiceV2Engine
import com.example.auth.api.OAuthClientConfigProvider
import com.example.auth.api.TokenApiResult
import com.example.auth.model.AccountChangeEvent
import com.example.auth.model.AccountManagerState
import com.example.auth.model.AuthFailure
import com.example.auth.model.StoredAccount
import com.example.auth.storage.AccountStorage
import com.example.auth.storage.AuthTokenCache
import com.example.auth.storage.MultiAccountStorePayload
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Layer 5: Central Authentication Source of Truth (YouTubeAccountManager).
 * Manages signed-in accounts, multi-account switching, active account selection,
 * restart restoration, single-flight token refresh with AuthTokenCache, and Guest Mode.
 * Never destroys Guest Mode's local subscriptions or watch history on sign-out.
 */
class YouTubeAccountManager(
  private val storage: AccountStorage,
  private val tokenCache: AuthTokenCache,
  private val authService: AuthServiceV2Engine,
  private val configProvider: OAuthClientConfigProvider,
  private val onClearAccountScopedCaches: suspend () -> Unit = {},
  private val clockMillis: () -> Long = { System.currentTimeMillis() },
) {
  private val refreshMutex = Mutex()
  private val stateMutex = Mutex()

  private val _state = MutableStateFlow(AccountManagerState())
  val state: StateFlow<AccountManagerState> = _state.asStateFlow()

  private val _events = MutableSharedFlow<AccountChangeEvent>(extraBufferCapacity = 16)
  val events: SharedFlow<AccountChangeEvent> = _events.asSharedFlow()

  suspend fun restoreOnStartup() {
    val payload = storage.loadAccounts()
    val validAccounts = payload.accounts.distinctBy { it.accountId }
    val active =
      payload.activeAccountId?.let { id -> validAccounts.firstOrNull { it.accountId == id } }
        ?: validAccounts.firstOrNull().takeIf { payload.activeAccountId != GUEST_MODE_MARKER }

    validAccounts.forEach { acct ->
      if (acct.accessToken.isNotBlank() && acct.accessTokenExpiresAtMillis > clockMillis()) {
        tokenCache.put(acct, acct.tokenType, acct.accessTokenExpiresAtMillis)
      }
    }

    _state.value =
      AccountManagerState(
        isInitialized = true,
        isGuestMode = active == null,
        accounts = validAccounts,
        activeAccount = active,
        sessionWarning = null,
      )

    if (active != null && getValidAccessTokenInternal(forceRefresh = false).isFailure) {
      // If stored token expired on startup and refresh token is absent/revoked, surface warning cleanly
      val currentWarning = _state.value.sessionWarning
      if (currentWarning == null && active.refreshToken.isNullOrBlank()) {
        _state.value = _state.value.copy(sessionWarning = AuthFailure.RevokedCredentials())
      }
    }
  }

  suspend fun addOrSelectAccount(account: StoredAccount) {
    stateMutex.withLock {
      val current = _state.value
      val updatedList =
        (listOf(account) + current.accounts.filterNot { it.accountId == account.accountId })
          .sortedByDescending { it.accountId == account.accountId }

      tokenCache.put(account, account.tokenType, account.accessTokenExpiresAtMillis)
      storage.saveAccounts(
        MultiAccountStorePayload(
          activeAccountId = account.accountId,
          accounts = updatedList,
        )
      )
      _state.value =
        current.copy(
          isInitialized = true,
          isGuestMode = false,
          accounts = updatedList,
          activeAccount = account,
          sessionWarning = null,
        )
    }
    _events.tryEmit(AccountChangeEvent.AccountAdded(account))
  }

  suspend fun switchAccount(accountId: String): Boolean {
    var switched: StoredAccount? = null
    stateMutex.withLock {
      val current = _state.value
      val target = current.accounts.firstOrNull { it.accountId == accountId } ?: return@withLock
      switched = target
      if (target.accessToken.isNotBlank() && target.accessTokenExpiresAtMillis > clockMillis()) {
        tokenCache.put(target, target.tokenType, target.accessTokenExpiresAtMillis)
      }
      storage.saveAccounts(
        MultiAccountStorePayload(
          activeAccountId = target.accountId,
          accounts = current.accounts,
        )
      )
      _state.value =
        current.copy(
          isGuestMode = false,
          activeAccount = target,
          sessionWarning = null,
        )
    }
    if (switched != null) {
      onClearAccountScopedCaches()
      _events.tryEmit(AccountChangeEvent.AccountSwitched(switched))
      return true
    }
    return false
  }

  suspend fun enterGuestMode() {
    stateMutex.withLock {
      val current = _state.value
      storage.saveAccounts(
        MultiAccountStorePayload(
          activeAccountId = GUEST_MODE_MARKER,
          accounts = current.accounts,
        )
      )
      _state.value =
        current.copy(
          isGuestMode = true,
          activeAccount = null,
          sessionWarning = null,
        )
    }
    onClearAccountScopedCaches()
    _events.tryEmit(AccountChangeEvent.SignedOutToGuest)
  }

  suspend fun removeAccount(accountId: String) {
    var targetToRevoke: StoredAccount? = null
    var nextActive: StoredAccount? = null
    stateMutex.withLock {
      val current = _state.value
      targetToRevoke = current.accounts.firstOrNull { it.accountId == accountId }
      val remaining = current.accounts.filterNot { it.accountId == accountId }
      nextActive =
        if (current.activeAccount?.accountId == accountId) remaining.firstOrNull()
        else current.activeAccount
      tokenCache.invalidateAccount(accountId)
      storage.saveAccounts(
        MultiAccountStorePayload(
          activeAccountId = nextActive?.accountId ?: GUEST_MODE_MARKER,
          accounts = remaining,
        )
      )
      _state.value =
        current.copy(
          isGuestMode = nextActive == null,
          accounts = remaining,
          activeAccount = nextActive,
          sessionWarning = null,
        )
    }

    targetToRevoke?.let { acct ->
      val revokeCandidate = acct.refreshToken ?: acct.accessToken
      if (revokeCandidate.isNotBlank()) {
        runCatching { authService.revokeToken(revokeCandidate) }
      }
    }
    onClearAccountScopedCaches()
    _events.tryEmit(AccountChangeEvent.AccountRemoved(accountId))
    _events.tryEmit(AccountChangeEvent.AccountSwitched(nextActive))
  }

  suspend fun signOutAll() {
    val accountsSnapshot = stateMutex.withLock { _state.value.accounts }
    accountsSnapshot.forEach { acct ->
      val revokeTarget = acct.refreshToken ?: acct.accessToken
      if (revokeTarget.isNotBlank()) {
        runCatching { authService.revokeToken(revokeTarget) }
      }
    }
    stateMutex.withLock {
      tokenCache.clearAll()
      storage.clearAll()
      _state.value =
        AccountManagerState(
          isInitialized = true,
          isGuestMode = true,
          accounts = emptyList(),
          activeAccount = null,
          sessionWarning = null,
        )
    }
    onClearAccountScopedCaches()
    _events.tryEmit(AccountChangeEvent.SignedOutToGuest)
  }

  suspend fun getValidAuthorizationHeader(): Result<String> =
    getValidAccessToken().map { token -> "Bearer $token" }

  suspend fun getValidAccessToken(): Result<String> =
    getValidAccessTokenInternal(forceRefresh = false)

  suspend fun invalidateAndRefreshAccessToken(): Result<String> {
    _state.value.activeAccount?.let { tokenCache.invalidateAccount(it.accountId) }
    return getValidAccessTokenInternal(forceRefresh = true)
  }

  private suspend fun getValidAccessTokenInternal(forceRefresh: Boolean): Result<String> {
    val active = _state.value.activeAccount ?: return Result.failure(IllegalStateException("Guest Mode active"))

    if (!forceRefresh) {
      val cachedToken = tokenCache.getValidAccessToken(active.accountId, active.refreshToken)
      if (!cachedToken.isNullOrBlank()) {
        return Result.success(cachedToken)
      }
    }

    return refreshMutex.withLock {
      val latestActive =
        _state.value.activeAccount ?: return@withLock Result.failure(IllegalStateException("Guest Mode active"))

      if (!forceRefresh) {
        val rechecked =
          tokenCache.getValidAccessToken(latestActive.accountId, latestActive.refreshToken)
        if (!rechecked.isNullOrBlank()) {
          return@withLock Result.success(rechecked)
        }
      }

      val refreshToken = latestActive.refreshToken
      if (refreshToken.isNullOrBlank()) {
        val failure = AuthFailure.RevokedCredentials()
        _state.value = _state.value.copy(sessionWarning = failure)
        return@withLock Result.failure(IllegalStateException(failure.message))
      }

      val config = configProvider.getConfig()
      when (val refreshRes = authService.refreshAccessToken(config, refreshToken)) {
        is TokenApiResult.Success -> {
          val tokenResp = refreshRes.token
          val expiresAt = clockMillis() + tokenResp.expiresIn.coerceAtLeast(60L) * 1000L
          val updatedAccount =
            latestActive.copy(
              accessToken = tokenResp.accessToken,
              refreshToken = tokenResp.refreshToken?.takeIf { it.isNotBlank() } ?: refreshToken,
              accessTokenExpiresAtMillis = expiresAt,
              tokenType = tokenResp.tokenType,
            )

          tokenCache.put(updatedAccount, updatedAccount.tokenType, expiresAt)

          stateMutex.withLock {
            val current = _state.value
            val updatedList =
              current.accounts.map { if (it.accountId == updatedAccount.accountId) updatedAccount else it }
            storage.saveAccounts(
              MultiAccountStorePayload(
                activeAccountId = updatedAccount.accountId,
                accounts = updatedList,
              )
            )
            _state.value =
              current.copy(
                accounts = updatedList,
                activeAccount = updatedAccount,
                sessionWarning = null,
              )
          }
          Result.success(tokenResp.accessToken)
        }
        is TokenApiResult.NetworkError,
        is TokenApiResult.TransientServerError -> {
          val msg =
            when (refreshRes) {
              is TokenApiResult.NetworkError -> refreshRes.message
              is TokenApiResult.TransientServerError -> refreshRes.message
              else -> "Temporary network error refreshing session"
            }
          val failure = AuthFailure.NetworkFailure(msg)
          _state.value = _state.value.copy(sessionWarning = failure)
          Result.failure(IllegalStateException(msg))
        }
        is TokenApiResult.Failure -> {
          tokenCache.invalidateAccount(latestActive.accountId)
          _state.value = _state.value.copy(sessionWarning = refreshRes.failure)
          Result.failure(IllegalStateException(refreshRes.failure.message))
        }
        else -> {
          val failure = AuthFailure.RefreshTokenFailure()
          _state.value = _state.value.copy(sessionWarning = failure)
          Result.failure(IllegalStateException(failure.message))
        }
      }
    }
  }

  companion object {
    const val GUEST_MODE_MARKER = "__GUEST__"
  }
}
