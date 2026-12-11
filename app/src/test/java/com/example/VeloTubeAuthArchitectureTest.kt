package com.example

import com.example.auth.account.YouTubeAccountManager
import com.example.auth.api.AuthServiceV2Engine
import com.example.auth.api.DeviceCodeApiResult
import com.example.auth.api.OAuthClientConfigProvider
import com.example.auth.api.TokenApiResult
import com.example.auth.api.TokenResponse
import com.example.auth.model.AccountManagerState
import com.example.auth.model.AuthFailure
import com.example.auth.model.DeviceAuthPrompt
import com.example.auth.model.OAuthClientConfig
import com.example.auth.model.SignInScreenState
import com.example.auth.model.StoredAccount
import com.example.auth.presenter.SignInView
import com.example.auth.presenter.YTSignInPresenter
import com.example.auth.service.YouTubeSignInService
import com.example.auth.storage.AccountStorage
import com.example.auth.storage.AuthTokenCache
import com.example.auth.storage.MultiAccountStorePayload
import com.example.auth.storage.TokenCipher
import com.example.ui.signin.QrCodeGenerator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VeloTubeAuthArchitectureTest {

  private class FakeXorCipher : TokenCipher {
    override fun encrypt(plaintext: String): String =
      "AESMOCK:" + plaintext.toByteArray().joinToString(",") { (it.toInt() xor 0x5A).toString() }

    override fun decrypt(ciphertext: String): String? {
      if (!ciphertext.startsWith("AESMOCK:")) return null
      val bytes =
        ciphertext
          .removePrefix("AESMOCK:")
          .split(",")
          .filter { it.isNotEmpty() }
          .map { (it.toInt() xor 0x5A).toByte() }
          .toByteArray()
      return String(bytes)
    }
  }

  private class InMemoryEncryptedAccountStore(private val cipher: TokenCipher) : AccountStorage {
    var rawCiphertext: String? = null
      private set
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun loadAccounts(): MultiAccountStorePayload {
      val enc = rawCiphertext ?: return MultiAccountStorePayload()
      val plain = cipher.decrypt(enc) ?: return MultiAccountStorePayload()
      return runCatching { json.decodeFromString<MultiAccountStorePayload>(plain) }
        .getOrDefault(MultiAccountStorePayload())
    }

    override suspend fun saveAccounts(payload: MultiAccountStorePayload) {
      rawCiphertext = cipher.encrypt(json.encodeToString(payload))
    }

    override suspend fun clearAll() {
      rawCiphertext = null
    }
  }

  private class FakeAuthServiceV2Engine(
    private val clockMillis: () -> Long,
  ) : AuthServiceV2Engine {
    val promptQueue = ArrayDeque<DeviceCodeApiResult>()
    val pollQueue = ArrayDeque<TokenApiResult>()
    var requestCodeCalls = 0
    var pollCalls = 0
    var refreshCalls = 0
    var refreshDelayMs = 0L
    var refreshResult: TokenApiResult =
      TokenApiResult.Success(
        TokenResponse(
          accessToken = "ya29.refreshed_token_1",
          expiresIn = 3600L,
          tokenType = "Bearer",
          scope = "https://www.googleapis.com/auth/youtube",
          refreshToken = null,
        )
      )
    var accountProfileResult: Result<StoredAccount>? = null
    val revokedTokens = mutableListOf<String>()

    override suspend fun requestDeviceAuthorization(
      config: OAuthClientConfig,
      nowMillis: Long,
    ): DeviceCodeApiResult {
      requestCodeCalls++
      if (!config.isConfigured()) {
        return DeviceCodeApiResult.Failure(AuthFailure.DeveloperConfigurationRequired())
      }
      if (promptQueue.isNotEmpty()) return promptQueue.removeFirst()
      val n = requestCodeCalls
      return DeviceCodeApiResult.Success(
        DeviceAuthPrompt(
          deviceCode = "dev_code_$n",
          userCode = "VELO-000$n",
          signInUrl = "https://www.google.com/device",
          fullSignInUrl = "https://www.google.com/device?user_code=VELO-000$n",
          expiresInSeconds = 600,
          expiresAtEpochMillis = clockMillis() + 600_000L,
          intervalSeconds = 5,
        )
      )
    }

    override suspend fun pollAccessToken(
      config: OAuthClientConfig,
      deviceCode: String,
    ): TokenApiResult {
      pollCalls++
      return if (pollQueue.isNotEmpty()) pollQueue.removeFirst() else TokenApiResult.Pending
    }

    override suspend fun refreshAccessToken(
      config: OAuthClientConfig,
      refreshToken: String,
    ): TokenApiResult {
      refreshCalls++
      if (refreshDelayMs > 0) delay(refreshDelayMs)
      return refreshResult
    }

    override suspend fun fetchAuthenticatedAccount(
      accessToken: String,
      refreshToken: String?,
      expiresAtMillis: Long,
      tokenType: String,
      grantedScopes: List<String>,
    ): Result<StoredAccount> {
      accountProfileResult?.let { return it }
      return Result.success(
        StoredAccount(
          accountId = "yt_${accessToken.hashCode()}",
          channelId = "UC_TEST_1",
          title = "Test Channel",
          handle = "@testchannel",
          avatarUrl = "https://example.com/a.jpg",
          subscriberCountFormatted = "12.3K subscribers",
          grantedScopes = grantedScopes,
          hasYouTubeChannel = true,
          accessToken = accessToken,
          refreshToken = refreshToken,
          accessTokenExpiresAtMillis = expiresAtMillis,
          tokenType = tokenType,
        )
      )
    }

    override suspend fun revokeToken(token: String): Boolean {
      revokedTokens += token
      return true
    }
  }

  private class RecordingSignInView : SignInView {
    val shownCodes = mutableListOf<Triple<String, String, String>>()
    var successCount = 0
    val shownErrors = mutableListOf<String>()
    var closeCount = 0

    override fun showCode(userCode: String, signInUrl: String, fullSignInUrl: String) {
      shownCodes += Triple(userCode, signInUrl, fullSignInUrl)
    }

    override fun showSuccess() {
      successCount++
    }

    override fun showError(message: String) {
      shownErrors += message
    }

    override fun close() {
      closeCount++
    }
  }

  private data class Harness(
    val presenter: YTSignInPresenter,
    val accountManager: YouTubeAccountManager,
    val storage: InMemoryEncryptedAccountStore,
    val tokenCache: AuthTokenCache,
    val engine: FakeAuthServiceV2Engine,
    val view: RecordingSignInView,
    var keepaliveStarted: Int = 0,
    var keepaliveStopped: Int = 0,
    val notifications: MutableList<String> = mutableListOf(),
  )

  private fun createHarness(
    scope: TestScope,
    clockMillis: () -> Long,
    config: OAuthClientConfig =
      OAuthClientConfig("123456-tvclient.apps.googleusercontent.com", "tv_secret"),
  ): Harness {
    val storage = InMemoryEncryptedAccountStore(FakeXorCipher())
    val tokenCache = AuthTokenCache(clockMillis)
    val engine = FakeAuthServiceV2Engine(clockMillis)
    val configProvider = OAuthClientConfigProvider { config }
    val accountManager =
      YouTubeAccountManager(
        storage = storage,
        tokenCache = tokenCache,
        authService = engine,
        configProvider = configProvider,
        clockMillis = clockMillis,
      )
    val signInService = YouTubeSignInService(engine, configProvider, clockMillis)
    val view = RecordingSignInView()

    lateinit var harness: Harness
    val presenter =
      YTSignInPresenter(
        signInService = signInService,
        accountManager = accountManager,
        onStartKeepalive = { harness.keepaliveStarted++ },
        onStopKeepalive = { harness.keepaliveStopped++ },
        onNotifySignInComplete = { harness.notifications += it },
        scope = scope,
      )
    harness = Harness(presenter, accountManager, storage, tokenCache, engine, view)
    presenter.attachView(view)
    return harness
  }

  @Test
  fun `presenter lifecycle LOADING to READY to WAITING to SUCCESS with slow_down, duplicate guard, and QR matrix`() =
    runTest {
      var now = 1_000_000L
      val h = createHarness(this, clockMillis = { now })

      h.engine.pollQueue.addLast(TokenApiResult.Pending)
      h.engine.pollQueue.addLast(TokenApiResult.SlowDown)
      h.engine.pollQueue.addLast(
        TokenApiResult.Success(
          TokenResponse(
            accessToken = "ya29.access_live",
            expiresIn = 3600L,
            tokenType = "Bearer",
            scope = "https://www.googleapis.com/auth/youtube",
            refreshToken = "1//refresh_live",
          )
        )
      )

      h.presenter.startSignIn()
      runCurrent()

      // Reached READY, delivered code & URLs via SignInView
      assertEquals(SignInScreenState.READY, h.presenter.uiState.value.screenState)
      assertEquals("VELO-0001", h.presenter.uiState.value.userCode)
      assertEquals(1, h.view.shownCodes.size)
      assertEquals("https://www.google.com/device?user_code=VELO-0001", h.view.shownCodes[0].third)

      // QR matrix generated offline via ZXing from fullSignInUrl
      val qrMatrix = QrCodeGenerator.encodeToMatrix(h.view.shownCodes[0].third, 256)
      assertNotNull(qrMatrix)
      assertTrue(qrMatrix!!.width >= 256 && qrMatrix.height >= 256)
      assertTrue(qrMatrix.pixels.any { it == 0xFF111111.toInt() })
      assertTrue(qrMatrix.pixels.any { it == 0xFFFFFFFF.toInt() })

      // Duplicate startSignIn call while active does not spawn a second auth request
      h.presenter.startSignIn()
      assertEquals(1, h.engine.requestCodeCalls)

      // User opens browser -> READY transitions to WAITING, code stays visible, keepalive starts
      h.presenter.markBrowserOpened()
      assertEquals(SignInScreenState.WAITING, h.presenter.uiState.value.screenState)
      assertEquals("VELO-0001", h.presenter.uiState.value.userCode)
      assertEquals(1, h.keepaliveStarted)

      // Before 5s elapsed -> 0 polls
      now += 3_000L
      advanceTimeBy(3_000L)
      runCurrent()
      assertEquals(0, h.engine.pollCalls)

      // Poll 1 at 5s: Pending
      now += 2_001L
      advanceTimeBy(2_001L)
      runCurrent()
      assertEquals(1, h.engine.pollCalls)

      // Poll 2 at +5s: SlowDown (+5s backoff -> 10s interval)
      now += 5_001L
      advanceTimeBy(5_001L)
      runCurrent()
      assertEquals(2, h.engine.pollCalls)
      assertTrue(h.presenter.uiState.value.isSlowDownAdjusted)
      assertEquals(10, h.presenter.uiState.value.intervalSeconds)

      // Poll 3 at +10s: Success
      now += 10_001L
      advanceTimeBy(10_001L)
      runCurrent()
      assertEquals(3, h.engine.pollCalls)

      assertEquals(SignInScreenState.SUCCESS, h.presenter.uiState.value.screenState)
      assertEquals(1, h.view.successCount)
      assertTrue(h.keepaliveStopped >= 1)
      assertEquals(listOf("Test Channel"), h.notifications)
      assertFalse(h.accountManager.state.value.isGuestMode)
      assertEquals("Test Channel", h.accountManager.state.value.activeAccount?.title)

      // Encrypted storage does not expose raw tokens
      val cipherBlob = h.storage.rawCiphertext!!
      assertTrue(cipherBlob.startsWith("AESMOCK:"))
      assertFalse(cipherBlob.contains("ya29.access_live"))
      assertFalse(cipherBlob.contains("1//refresh_live"))
    }

  @Test
  fun `cancel disposes job, expiry generates fresh prompt on retry, and transient network interruption recovers`() =
    runTest {
      var now = 1_000_000L
      val h = createHarness(this, clockMillis = { now })

      // 1) Cancellation disposes polling & closes view
      h.presenter.startSignIn()
      runCurrent()
      h.presenter.markBrowserOpened()
      h.presenter.cancelSignIn()
      assertEquals(1, h.view.closeCount)
      assertTrue(h.keepaliveStopped >= 1)
      now += 15_000L
      advanceTimeBy(15_000L)
      runCurrent()
      assertEquals(0, h.engine.pollCalls)

      // 2) Expiry -> ERROR -> retry generates fresh device/user code -> transient network error recovers
      h.engine.pollQueue.addLast(TokenApiResult.Failure(AuthFailure.ExpiredDeviceCode()))
      h.presenter.startSignIn()
      runCurrent()
      now += 5_001L
      advanceTimeBy(5_001L)
      runCurrent()
      assertEquals(SignInScreenState.ERROR, h.presenter.uiState.value.screenState)
      assertTrue(h.presenter.uiState.value.error is AuthFailure.ExpiredDeviceCode)
      assertEquals(1, h.view.shownErrors.size)

      // Retry creates NEW code VELO-0003 (1=cancel test, 2=expired test, 3=retry)
      h.engine.pollQueue.addLast(TokenApiResult.NetworkError("Temporary socket drop"))
      h.engine.pollQueue.addLast(
        TokenApiResult.Success(
          TokenResponse("ya29.recovered", 3600L, "Bearer", "https://www.googleapis.com/auth/youtube", "1//ref_rec")
        )
      )
      h.presenter.retrySignIn()
      runCurrent()
      assertEquals(SignInScreenState.READY, h.presenter.uiState.value.screenState)
      assertEquals("VELO-0003", h.presenter.uiState.value.userCode)

      now += 5_001L
      advanceTimeBy(5_001L)
      runCurrent()
      assertTrue(h.presenter.uiState.value.isNetworkRecovering)

      now += 5_001L
      advanceTimeBy(5_001L)
      runCurrent()
      assertEquals(SignInScreenState.SUCCESS, h.presenter.uiState.value.screenState)
    }

  @Test
  fun `terminal OAuth error cases unconfigured client, invalid_client, unsupported_grant_type, access_denied`() =
    runTest {
      var now = 1_000_000L
      val unconf =
        createHarness(this, { now }, OAuthClientConfig("YOUR_CLIENT_ID.apps.googleusercontent.com", null))
      unconf.presenter.startSignIn()
      runCurrent()
      assertTrue(unconf.presenter.uiState.value.error is AuthFailure.DeveloperConfigurationRequired)

      val h = createHarness(this, { now })
      h.engine.promptQueue.addLast(DeviceCodeApiResult.Failure(AuthFailure.UnsupportedAuthorizationGrant()))
      h.presenter.startSignIn()
      runCurrent()
      assertTrue(h.presenter.uiState.value.error is AuthFailure.UnsupportedAuthorizationGrant)

      h.engine.promptQueue.addLast(DeviceCodeApiResult.Failure(AuthFailure.InvalidOAuthClient()))
      h.presenter.retrySignIn()
      runCurrent()
      assertTrue(h.presenter.uiState.value.error is AuthFailure.InvalidOAuthClient)

      h.engine.pollQueue.addLast(TokenApiResult.Failure(AuthFailure.UserDeniedPermission()))
      h.presenter.retrySignIn()
      runCurrent()
      now += 5_001L
      advanceTimeBy(5_001L)
      runCurrent()
      assertTrue(h.presenter.uiState.value.error is AuthFailure.UserDeniedPermission)
    }

  @Test
  fun `auth token cache expiry, refresh token change invalidation, and single-flight refresh`() =
    runTest {
      var now = 10_000_000L
      val h = createHarness(this, { now })

      val acct =
        StoredAccount(
          accountId = "yt_UC1",
          channelId = "UC1",
          title = "Creator One",
          handle = "@creator1",
          accessToken = "ya29.initial",
          refreshToken = "1//refresh_A",
          accessTokenExpiresAtMillis = now + 120 * 60_000L, // 2h raw expiry -> cache capped to 60m
        )
      h.accountManager.addOrSelectAccount(acct)

      // Within 60m -> cached header served with 0 refresh calls
      assertEquals("Bearer ya29.initial", h.tokenCache.getValidHeader("yt_UC1", "1//refresh_A"))
      // If refresh token fingerprint changes -> immediate cache invalidation
      assertNull(h.tokenCache.getValidHeader("yt_UC1", "1//refresh_B"))

      // Re-populate & advance past 60m cap -> triggers single-flight refresh even with concurrent callers
      h.tokenCache.put(acct, "Bearer", now + 120 * 60_000L)
      now += 61 * 60_000L
      h.engine.refreshDelayMs = 100L
      h.engine.refreshResult =
        TokenApiResult.Success(
          TokenResponse(
            accessToken = "ya29.single_flight_new",
            expiresIn = 3600L,
            tokenType = "Bearer",
            scope = "https://www.googleapis.com/auth/youtube",
            refreshToken = "1//refresh_A2",
          )
        )

      val results =
        listOf(
          async { h.accountManager.getValidAccessToken() },
          async { h.accountManager.getValidAccessToken() },
          async { h.accountManager.getValidAccessToken() },
        ).awaitAll()

      assertEquals(1, h.engine.refreshCalls)
      assertTrue(results.all { it.getOrNull() == "ya29.single_flight_new" })
      assertEquals(
        "Bearer ya29.single_flight_new",
        h.tokenCache.getValidHeader("yt_UC1", "1//refresh_A2"),
      )
      assertEquals("ya29.single_flight_new", h.storage.loadAccounts().accounts.first().accessToken)
    }

  @Test
  fun `multi-account switching, cold restart persistence, removal, and Guest Mode preservation`() =
    runTest {
      val now = 20_000_000L
      val h = createHarness(this, { now })

      // Starts cleanly in Guest Mode without login
      h.accountManager.restoreOnStartup()
      assertEquals(
        AccountManagerState(isInitialized = true, isGuestMode = true, accounts = emptyList(), activeAccount = null),
        h.accountManager.state.value,
      )

      val acct1 =
        StoredAccount(
          accountId = "yt_1",
          channelId = "UC_1",
          title = "Alpha Channel",
          handle = "@alpha",
          accessToken = "ya29.alpha",
          refreshToken = "1//alpha_ref",
          accessTokenExpiresAtMillis = now + 3_600_000L,
        )
      val acct2 =
        StoredAccount(
          accountId = "yt_2",
          channelId = "UC_2",
          title = "Beta Channel",
          handle = "@beta",
          accessToken = "ya29.beta",
          refreshToken = "1//beta_ref",
          accessTokenExpiresAtMillis = now + 3_600_000L,
        )

      h.accountManager.addOrSelectAccount(acct1)
      h.accountManager.addOrSelectAccount(acct2)
      assertEquals(2, h.accountManager.state.value.accounts.size)
      assertEquals("yt_2", h.accountManager.state.value.activeAccount?.accountId)

      // Switch to account 1
      assertTrue(h.accountManager.switchAccount("yt_1"))
      assertEquals("yt_1", h.accountManager.state.value.activeAccount?.accountId)

      // Cold restart using a new YouTubeAccountManager over same EncryptedAccountStore
      val managerAfterRestart =
        YouTubeAccountManager(
          storage = h.storage,
          tokenCache = AuthTokenCache { now },
          authService = h.engine,
          configProvider = OAuthClientConfigProvider { OAuthClientConfig("123-tv.apps.googleusercontent.com", "sec") },
          clockMillis = { now },
        )
      managerAfterRestart.restoreOnStartup()
      assertFalse(managerAfterRestart.state.value.isGuestMode)
      assertEquals(2, managerAfterRestart.state.value.accounts.size)
      assertEquals("yt_1", managerAfterRestart.state.value.activeAccount?.accountId)

      // Remove active account -> falls back to yt_2 and revokes yt_1
      managerAfterRestart.removeAccount("yt_1")
      assertEquals(listOf("1//alpha_ref"), h.engine.revokedTokens)
      assertEquals(1, managerAfterRestart.state.value.accounts.size)
      assertEquals("yt_2", managerAfterRestart.state.value.activeAccount?.accountId)

      // Sign out all -> revokes yt_2, wipes storage, enters Guest Mode cleanly
      managerAfterRestart.signOutAll()
      assertTrue(h.engine.revokedTokens.contains("1//beta_ref"))
      assertTrue(managerAfterRestart.state.value.isGuestMode)
      assertTrue(managerAfterRestart.state.value.accounts.isEmpty())
      assertNull(h.storage.rawCiphertext)
    }
}
