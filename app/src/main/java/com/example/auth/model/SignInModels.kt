package com.example.auth.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class SignInScreenState {
  LOADING,
  READY,
  WAITING,
  SUCCESS,
  ERROR,
}

@Immutable
data class OAuthClientConfig(
  val clientId: String,
  val clientSecret: String?,
) {
  fun isConfigured(): Boolean =
    clientId.isNotBlank() &&
      !clientId.startsWith("YOUR_", ignoreCase = true) &&
      !clientId.contains("PLACEHOLDER", ignoreCase = true)
}

@Immutable
data class DeviceAuthPrompt(
  val deviceCode: String,
  val userCode: String,
  val signInUrl: String,
  val fullSignInUrl: String,
  val expiresInSeconds: Int,
  val expiresAtEpochMillis: Long,
  val intervalSeconds: Int,
)

@Immutable
@Serializable
data class StoredAccount(
  val accountId: String,
  val channelId: String,
  val title: String,
  val handle: String,
  val emailOrSubtitle: String = "",
  val avatarUrl: String = "",
  val subscriberCountFormatted: String = "",
  val grantedScopes: List<String> = emptyList(),
  val hasYouTubeChannel: Boolean = true,
  val accessToken: String = "",
  val refreshToken: String? = null,
  val accessTokenExpiresAtMillis: Long = 0L,
  val tokenType: String = "Bearer",
  val addedAtMillis: Long = System.currentTimeMillis(),
)

@Immutable
data class AuthTokenCacheEntry(
  val accountId: String,
  val refreshTokenFingerprint: String,
  val accessToken: String,
  val authorizationHeader: String,
  val expiresAtMillis: Long,
) {
  fun isValid(nowMillis: Long, skewMillis: Long = DEFAULT_SKEW_MILLIS): Boolean =
    accessToken.isNotBlank() && nowMillis + skewMillis < expiresAtMillis

  companion object {
    const val DEFAULT_SKEW_MILLIS = 60_000L
    const val CACHE_MAX_TTL_MILLIS = 60L * 60L * 1000L
  }
}

sealed class AuthFailure(
  val title: String,
  val message: String,
  val isRecoverable: Boolean = true,
) {
  class DeveloperConfigurationRequired(
    detail: String =
      "Google OAuth 2.0 Device Code credentials are not configured. Set a 'TVs and Limited Input devices' Client ID (YOUTUBE_OAUTH_CLIENT_ID and YOUTUBE_OAUTH_CLIENT_SECRET) in AI Studio Secrets. Upstream YouTube TV internal credentials are not bundled in this APK.",
  ) : AuthFailure("Developer OAuth Setup Required", detail, isRecoverable = false)

  class UnsupportedAuthorizationGrant(
    detail: String =
      "The configured Google OAuth client does not support the Device Authorization Grant. Use a 'TVs and Limited Input devices' client ID in Google Cloud Console.",
  ) : AuthFailure("Unsupported OAuth Client Type", detail, isRecoverable = false)

  class InvalidOAuthClient(
    detail: String =
      "Google rejected the configured OAuth client credentials (invalid_client). Check YOUTUBE_OAUTH_CLIENT_ID and YOUTUBE_OAUTH_CLIENT_SECRET.",
  ) : AuthFailure("Invalid OAuth Client", detail, isRecoverable = false)

  class NetworkFailure(
    detail: String =
      "Unable to reach Google authorization servers. Check your internet connection and try again.",
  ) : AuthFailure("Network Error", detail)

  class UserDeniedPermission(
    detail: String = "Authorization was declined on the Google consent screen.",
  ) : AuthFailure("Access Denied", detail)

  class ExpiredDeviceCode(
    detail: String = "This verification code expired. Tap Try Again to generate a fresh code.",
  ) : AuthFailure("Verification Code Expired", detail)

  class TokenExchangeFailure(
    detail: String = "Unable to complete Google OAuth token exchange.",
  ) : AuthFailure("Authorization Failed", detail)

  class RefreshTokenFailure(
    detail: String = "Unable to refresh your YouTube session. Please sign in again.",
  ) : AuthFailure("Session Refresh Failed", detail)

  class RevokedCredentials(
    detail: String = "Your YouTube authorization was revoked or expired. Please sign in again.",
  ) : AuthFailure("Credentials Revoked", detail)

  class ApiPermissionError(
    detail: String =
      "Authenticated token cannot access YouTube Data API v3. Verify the API and YouTube scopes are enabled.",
  ) : AuthFailure("YouTube API Permission Error", detail)
}

@Immutable
data class SignInUiState(
  val screenState: SignInScreenState = SignInScreenState.LOADING,
  val userCode: String = "",
  val signInUrl: String = "",
  val fullSignInUrl: String = "",
  val remainingSeconds: Int = 0,
  val intervalSeconds: Int = 5,
  val isSlowDownAdjusted: Boolean = false,
  val isNetworkRecovering: Boolean = false,
  val error: AuthFailure? = null,
  val errorMessage: String? = null,
  val signedInAccount: StoredAccount? = null,
)

@Immutable
data class AccountManagerState(
  val isInitialized: Boolean = false,
  val isGuestMode: Boolean = true,
  val accounts: List<StoredAccount> = emptyList(),
  val activeAccount: StoredAccount? = null,
  val sessionWarning: AuthFailure? = null,
)

sealed interface AccountChangeEvent {
  data class AccountAdded(val account: StoredAccount) : AccountChangeEvent
  data class AccountSwitched(val account: StoredAccount?) : AccountChangeEvent
  data class AccountRemoved(val accountId: String) : AccountChangeEvent
  data object SignedOutToGuest : AccountChangeEvent
}
