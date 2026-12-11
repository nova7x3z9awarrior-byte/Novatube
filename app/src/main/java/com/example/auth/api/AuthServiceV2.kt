package com.example.auth.api

import com.example.BuildConfig
import com.example.auth.model.AuthFailure
import com.example.auth.model.DeviceAuthPrompt
import com.example.auth.model.OAuthClientConfig
import com.example.auth.model.StoredAccount
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class DeviceCodeResponse(
  @SerialName("device_code") val deviceCode: String = "",
  @SerialName("user_code") val userCode: String = "",
  @SerialName("verification_url") val verificationUrl: String = "",
  @SerialName("verification_uri") val verificationUri: String = "",
  @SerialName("verification_url_complete") val verificationUrlComplete: String = "",
  @SerialName("verification_uri_complete") val verificationUriComplete: String = "",
  @SerialName("expires_in") val expiresIn: Int = 1800,
  @SerialName("interval") val interval: Int = 5,
)

@Serializable
data class TokenResponse(
  @SerialName("access_token") val accessToken: String = "",
  @SerialName("expires_in") val expiresIn: Long = 3600L,
  @SerialName("token_type") val tokenType: String = "Bearer",
  @SerialName("scope") val scope: String = "",
  @SerialName("refresh_token") val refreshToken: String? = null,
)

@Serializable
internal data class OAuthErrorBody(
  @SerialName("error") val error: String = "",
  @SerialName("error_description") val errorDescription: String = "",
)

sealed interface DeviceCodeApiResult {
  data class Success(val prompt: DeviceAuthPrompt) : DeviceCodeApiResult
  data class Failure(val failure: AuthFailure) : DeviceCodeApiResult
}

sealed interface TokenApiResult {
  data class Success(val token: TokenResponse) : TokenApiResult
  data object Pending : TokenApiResult
  data object SlowDown : TokenApiResult
  data class TransientServerError(val message: String) : TokenApiResult
  data class NetworkError(val message: String) : TokenApiResult
  data class Failure(val failure: AuthFailure) : TokenApiResult
}

fun interface OAuthClientConfigProvider {
  fun getConfig(): OAuthClientConfig
}

class BuildConfigOAuthConfigProvider : OAuthClientConfigProvider {
  override fun getConfig(): OAuthClientConfig {
    val clientId = BuildConfig.YOUTUBE_OAUTH_CLIENT_ID.trim()
    val rawSecret = BuildConfig.YOUTUBE_OAUTH_CLIENT_SECRET.trim()
    val secret =
      rawSecret.takeIf {
        it.isNotBlank() &&
          !it.startsWith("YOUR_", ignoreCase = true) &&
          !it.contains("PLACEHOLDER", ignoreCase = true)
      }
    return OAuthClientConfig(clientId = clientId, clientSecret = secret)
  }
}

/**
 * Layer 4: Authentication Engine (AuthServiceV2).
 * Implements Google OAuth 2.0 Device Authorization Grant + YouTube account identity resolution.
 * Never fabricates endpoints or embeds private client secrets in source code.
 */
interface AuthServiceV2Engine {
  suspend fun requestDeviceAuthorization(
    config: OAuthClientConfig,
    nowMillis: Long = System.currentTimeMillis(),
  ): DeviceCodeApiResult

  suspend fun pollAccessToken(
    config: OAuthClientConfig,
    deviceCode: String,
  ): TokenApiResult

  suspend fun refreshAccessToken(
    config: OAuthClientConfig,
    refreshToken: String,
  ): TokenApiResult

  suspend fun fetchAuthenticatedAccount(
    accessToken: String,
    refreshToken: String?,
    expiresAtMillis: Long,
    tokenType: String,
    grantedScopes: List<String>,
  ): Result<StoredAccount>

  suspend fun revokeToken(token: String): Boolean
}

class GoogleAuthServiceV2Engine(
  private val okHttpClient: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .build(),
  private val json: Json = Json { ignoreUnknownKeys = true },
) : AuthServiceV2Engine {

  override suspend fun requestDeviceAuthorization(
    config: OAuthClientConfig,
    nowMillis: Long,
  ): DeviceCodeApiResult =
    withContext(Dispatchers.IO) {
      if (!config.isConfigured()) {
        return@withContext DeviceCodeApiResult.Failure(AuthFailure.DeveloperConfigurationRequired())
      }
      val form =
        FormBody.Builder()
          .add("client_id", config.clientId)
          .add("scope", DEVICE_SCOPES)
          .build()
      val request = Request.Builder().url(DEVICE_CODE_ENDPOINT).post(form).build()

      try {
        okHttpClient.newCall(request).execute().use { response ->
          val body = response.body?.string().orEmpty()
          if (response.isSuccessful) {
            val parsed = runCatching { json.decodeFromString<DeviceCodeResponse>(body) }.getOrNull()
            val signInUrl =
              parsed?.verificationUrl?.takeIf { it.isNotBlank() }
                ?: parsed?.verificationUri?.takeIf { it.isNotBlank() }
                ?: ""
            val fullUrl =
              parsed?.verificationUrlComplete?.takeIf { it.isNotBlank() }
                ?: parsed?.verificationUriComplete?.takeIf { it.isNotBlank() }
                ?: signInUrl

            return@withContext if (
              parsed != null &&
                parsed.deviceCode.isNotBlank() &&
                parsed.userCode.isNotBlank() &&
                signInUrl.isNotBlank()
            ) {
              val expiresIn = parsed.expiresIn.coerceAtLeast(60)
              val interval = parsed.interval.coerceAtLeast(1)
              DeviceCodeApiResult.Success(
                DeviceAuthPrompt(
                  deviceCode = parsed.deviceCode,
                  userCode = parsed.userCode,
                  signInUrl = signInUrl,
                  fullSignInUrl = fullUrl,
                  expiresInSeconds = expiresIn,
                  expiresAtEpochMillis = nowMillis + expiresIn * 1000L,
                  intervalSeconds = interval,
                )
              )
            } else {
              DeviceCodeApiResult.Failure(
                AuthFailure.TokenExchangeFailure("Google returned an incomplete device code response.")
              )
            }
          }

          val err = runCatching { json.decodeFromString<OAuthErrorBody>(body) }.getOrNull()
          val code = err?.error.orEmpty()
          val desc = err?.errorDescription.orEmpty()
          val mapped =
            when (code) {
              "unauthorized_client",
              "unsupported_grant_type" ->
                AuthFailure.UnsupportedAuthorizationGrant(
                  desc.ifBlank { AuthFailure.UnsupportedAuthorizationGrant().message }
                )
              "invalid_client" ->
                AuthFailure.InvalidOAuthClient(
                  desc.ifBlank { AuthFailure.InvalidOAuthClient().message }
                )
              "invalid_scope" ->
                AuthFailure.ApiPermissionError(
                  "Google rejected requested scopes for device authorization: ${desc.ifBlank { DEVICE_SCOPES }}"
                )
              else ->
                AuthFailure.TokenExchangeFailure(
                  desc.ifBlank { "Device authorization request failed (HTTP ${response.code})." }
                )
            }
          DeviceCodeApiResult.Failure(mapped)
        }
      } catch (e: IOException) {
        DeviceCodeApiResult.Failure(
          AuthFailure.NetworkFailure(
            "Unable to reach Google authorization endpoint: ${e.localizedMessage ?: "Network offline"}"
          )
        )
      }
    }

  override suspend fun pollAccessToken(
    config: OAuthClientConfig,
    deviceCode: String,
  ): TokenApiResult =
    withContext(Dispatchers.IO) {
      val formBuilder =
        FormBody.Builder()
          .add("client_id", config.clientId)
          .add("device_code", deviceCode)
          .add("grant_type", GRANT_TYPE_DEVICE_CODE)
      config.clientSecret?.takeIf { it.isNotBlank() }?.let { secret ->
        formBuilder.add("client_secret", secret)
      }
      val request = Request.Builder().url(TOKEN_ENDPOINT).post(formBuilder.build()).build()
      executeTokenRequest(request, isRefresh = false)
    }

  override suspend fun refreshAccessToken(
    config: OAuthClientConfig,
    refreshToken: String,
  ): TokenApiResult =
    withContext(Dispatchers.IO) {
      if (!config.isConfigured()) {
        return@withContext TokenApiResult.Failure(AuthFailure.DeveloperConfigurationRequired())
      }
      val formBuilder =
        FormBody.Builder()
          .add("client_id", config.clientId)
          .add("refresh_token", refreshToken)
          .add("grant_type", GRANT_TYPE_REFRESH_TOKEN)
      config.clientSecret?.takeIf { it.isNotBlank() }?.let { secret ->
        formBuilder.add("client_secret", secret)
      }
      val request = Request.Builder().url(TOKEN_ENDPOINT).post(formBuilder.build()).build()
      executeTokenRequest(request, isRefresh = true)
    }

  private fun executeTokenRequest(request: Request, isRefresh: Boolean): TokenApiResult {
    return try {
      okHttpClient.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (response.isSuccessful) {
          val token = runCatching { json.decodeFromString<TokenResponse>(body) }.getOrNull()
          return if (
            token != null &&
              token.accessToken.isNotBlank() &&
              token.tokenType.equals("Bearer", ignoreCase = true)
          ) {
            TokenApiResult.Success(token)
          } else {
            TokenApiResult.Failure(
              AuthFailure.TokenExchangeFailure("Invalid or incomplete token payload received.")
            )
          }
        }

        if (response.code in 500..599) {
          return TokenApiResult.TransientServerError(
            "Google authorization server temporarily unavailable (HTTP ${response.code})."
          )
        }

        val err = runCatching { json.decodeFromString<OAuthErrorBody>(body) }.getOrNull()
        val errorCode = err?.error.orEmpty()
        val desc = err?.errorDescription.orEmpty()

        when (errorCode) {
          "authorization_pending" -> TokenApiResult.Pending
          "slow_down" -> TokenApiResult.SlowDown
          "access_denied" ->
            TokenApiResult.Failure(
              AuthFailure.UserDeniedPermission(desc.ifBlank { AuthFailure.UserDeniedPermission().message })
            )
          "expired_token" ->
            TokenApiResult.Failure(
              AuthFailure.ExpiredDeviceCode(desc.ifBlank { AuthFailure.ExpiredDeviceCode().message })
            )
          "invalid_grant" ->
            TokenApiResult.Failure(
              if (isRefresh) AuthFailure.RevokedCredentials(desc.ifBlank { AuthFailure.RevokedCredentials().message })
              else AuthFailure.ExpiredDeviceCode(desc.ifBlank { "Device authorization code expired." })
            )
          "unauthorized_client" ->
            TokenApiResult.Failure(
              AuthFailure.UnsupportedAuthorizationGrant(
                desc.ifBlank { AuthFailure.UnsupportedAuthorizationGrant().message }
              )
            )
          "invalid_client",
          "invalid_request" -> {
            if (desc.contains("client_secret", ignoreCase = true)) {
              TokenApiResult.Failure(
                AuthFailure.DeveloperConfigurationRequired(
                  "Google's /token endpoint requires client_secret for this TV/Limited-Input client ($desc). Configure YOUTUBE_OAUTH_CLIENT_SECRET in AI Studio Secrets."
                )
              )
            } else {
              TokenApiResult.Failure(
                AuthFailure.InvalidOAuthClient(desc.ifBlank { AuthFailure.InvalidOAuthClient().message })
              )
            }
          }
          else ->
            TokenApiResult.Failure(
              AuthFailure.TokenExchangeFailure(
                desc.ifBlank { "Authorization token request failed (HTTP ${response.code})." }
              )
            )
        }
      }
    } catch (e: IOException) {
      TokenApiResult.NetworkError(
        "Network interruption during authorization: ${e.localizedMessage ?: "Offline"}"
      )
    }
  }

  override suspend fun fetchAuthenticatedAccount(
    accessToken: String,
    refreshToken: String?,
    expiresAtMillis: Long,
    tokenType: String,
    grantedScopes: List<String>,
  ): Result<StoredAccount> =
    withContext(Dispatchers.IO) {
      try {
        val channelReq =
          Request.Builder()
            .url("https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics&mine=true")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        okHttpClient.newCall(channelReq).execute().use { resp ->
          val body = resp.body?.string().orEmpty()
          if (resp.isSuccessful) {
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            val items = root?.get("items")?.jsonArray
            val first = items?.firstOrNull()?.jsonObject
            if (first != null) {
              val chId = first["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
              val snippet = first["snippet"]?.jsonObject
              val title = snippet?.get("title")?.jsonPrimitive?.contentOrNull ?: "YouTube Account"
              val handle =
                snippet?.get("customUrl")?.jsonPrimitive?.contentOrNull
                  ?: "@${title.lowercase().replace(" ", "")}"
              val thumbs = snippet?.get("thumbnails")?.jsonObject
              val avatar =
                thumbs?.get("high")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                  ?: thumbs?.get("medium")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                  ?: thumbs?.get("default")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                  ?: ""
              val subsRaw =
                first["statistics"]?.jsonObject?.get("subscriberCount")?.jsonPrimitive?.contentOrNull
              val subsText =
                subsRaw?.toLongOrNull()?.let { count ->
                  when {
                    count >= 1_000_000 -> String.format("%.1fM subscribers", count / 1_000_000.0)
                    count >= 1_000 -> String.format("%.1fK subscribers", count / 1_000.0)
                    else -> "$count subscribers"
                  }
                } ?: "YouTube Account"

              return@withContext Result.success(
                StoredAccount(
                  accountId = "yt_$chId",
                  channelId = chId,
                  title = title,
                  handle = handle,
                  emailOrSubtitle = handle,
                  avatarUrl = avatar,
                  subscriberCountFormatted = subsText,
                  grantedScopes = grantedScopes,
                  hasYouTubeChannel = true,
                  accessToken = accessToken,
                  refreshToken = refreshToken,
                  accessTokenExpiresAtMillis = expiresAtMillis,
                  tokenType = tokenType,
                )
              )
            }
            // Signed in, no YouTube channel created on Google account -> fall through to Google UserInfo
          } else if (resp.code == 401 || resp.code == 403) {
            return@withContext Result.failure(
              IllegalStateException("YouTube Data API v3 permission check failed (HTTP ${resp.code}).")
            )
          }
        }

        val profileReq =
          Request.Builder()
            .url("https://www.googleapis.com/oauth2/v3/userinfo")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        okHttpClient.newCall(profileReq).execute().use { resp ->
          val body = resp.body?.string().orEmpty()
          if (resp.isSuccessful) {
            val userObj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            val sub = userObj?.get("sub")?.jsonPrimitive?.contentOrNull.orEmpty()
            val name = userObj?.get("name")?.jsonPrimitive?.contentOrNull ?: "Google User"
            val avatar = userObj?.get("picture")?.jsonPrimitive?.contentOrNull.orEmpty()
            val handle =
              userObj?.get("email")?.jsonPrimitive?.contentOrNull
                ?: "@${name.lowercase().replace(" ", "")}"
            val accountId = if (sub.isNotBlank()) "google_$sub" else "google_${name.hashCode()}"
            return@withContext Result.success(
              StoredAccount(
                accountId = accountId,
                channelId = sub.ifBlank { accountId },
                title = name,
                handle = handle,
                emailOrSubtitle = handle,
                avatarUrl = avatar,
                subscriberCountFormatted = "Google Account",
                grantedScopes = grantedScopes,
                hasYouTubeChannel = false,
                accessToken = accessToken,
                refreshToken = refreshToken,
                accessTokenExpiresAtMillis = expiresAtMillis,
                tokenType = tokenType,
              )
            )
          }
        }

        Result.success(
          StoredAccount(
            accountId = "google_${System.currentTimeMillis()}",
            channelId = "",
            title = "YouTube Account",
            handle = "@signedin",
            emailOrSubtitle = "Google OAuth",
            avatarUrl = "",
            subscriberCountFormatted = "Authenticated",
            grantedScopes = grantedScopes,
            hasYouTubeChannel = false,
            accessToken = accessToken,
            refreshToken = refreshToken,
            accessTokenExpiresAtMillis = expiresAtMillis,
            tokenType = tokenType,
          )
        )
      } catch (e: IOException) {
        Result.failure(e)
      }
    }

  override suspend fun revokeToken(token: String): Boolean =
    withContext(Dispatchers.IO) {
      if (token.isBlank()) return@withContext false
      val form = FormBody.Builder().add("token", token).build()
      val request = Request.Builder().url(REVOKE_ENDPOINT).post(form).build()
      runCatching { okHttpClient.newCall(request).execute().use { it.isSuccessful } }.getOrDefault(false)
    }

  companion object {
    const val DEVICE_CODE_ENDPOINT = "https://oauth2.googleapis.com/device/code"
    const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
    const val REVOKE_ENDPOINT = "https://oauth2.googleapis.com/revoke"

    const val GRANT_TYPE_DEVICE_CODE = "urn:ietf:params:oauth:grant-type:device_code"
    const val GRANT_TYPE_REFRESH_TOKEN = "refresh_token"

    const val SCOPE_YOUTUBE = "https://www.googleapis.com/auth/youtube"
    const val SCOPE_PROFILE = "https://www.googleapis.com/auth/userinfo.profile"
    const val DEVICE_SCOPES = "$SCOPE_YOUTUBE $SCOPE_PROFILE"
  }
}
