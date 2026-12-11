package com.example.auth.service

import com.example.auth.api.AuthServiceV2Engine
import com.example.auth.api.DeviceCodeApiResult
import com.example.auth.api.OAuthClientConfigProvider
import com.example.auth.api.TokenApiResult
import com.example.auth.model.AuthFailure
import com.example.auth.model.DeviceAuthPrompt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Layer 3 Implementation: YouTubeSignInService.
 * Coordinates AuthServiceV2Engine for fresh device code requests, server-paced polling,
 * slow_down backoff, expiry timeouts, transient network recovery, and account identity enrichment.
 */
class YouTubeSignInService(
  private val authService: AuthServiceV2Engine,
  private val configProvider: OAuthClientConfigProvider,
  private val clockMillis: () -> Long = { System.currentTimeMillis() },
) : SignInService {

  override suspend fun startDeviceAuthorization(): Result<DeviceAuthPrompt> {
    val config = configProvider.getConfig()
    return when (val result = authService.requestDeviceAuthorization(config, nowMillis = clockMillis())) {
      is DeviceCodeApiResult.Success -> Result.success(result.prompt)
      is DeviceCodeApiResult.Failure -> Result.failure(AuthFailureException(result.failure))
    }
  }

  override fun observeAuthorizationProgress(prompt: DeviceAuthPrompt): Flow<SignInPollEvent> =
    channelFlow {
      val config = configProvider.getConfig()
      var currentIntervalSeconds = prompt.intervalSeconds.coerceAtLeast(1)
      var slowDownActive = false
      var transientRecovering = false
      var consecutiveNetworkFailures = 0

      // 1-second UI countdown job synchronized with the server deadline
      val countdownJob = launch {
        while (isActive) {
          val remaining =
            ((prompt.expiresAtEpochMillis - clockMillis()) / 1000L).toInt().coerceAtLeast(0)
          send(
            SignInPollEvent.CountdownTick(
              remainingSeconds = remaining,
              intervalSeconds = currentIntervalSeconds,
              isSlowDownAdjusted = slowDownActive,
              isNetworkRecovering = transientRecovering,
            )
          )
          if (remaining <= 0) break
          delay(1000L)
        }
      }

      try {
        while (isActive) {
          val now = clockMillis()
          if (now >= prompt.expiresAtEpochMillis) {
            send(SignInPollEvent.Failed(AuthFailure.ExpiredDeviceCode()))
            break
          }

          val sleepMs = minOf(currentIntervalSeconds * 1000L, prompt.expiresAtEpochMillis - now)
          if (sleepMs > 0L) delay(sleepMs)
          if (!isActive) break

          if (clockMillis() >= prompt.expiresAtEpochMillis) {
            send(SignInPollEvent.Failed(AuthFailure.ExpiredDeviceCode()))
            break
          }

          when (val tokenResult = authService.pollAccessToken(config, prompt.deviceCode)) {
            is TokenApiResult.Pending -> {
              transientRecovering = false
              consecutiveNetworkFailures = 0
            }
            is TokenApiResult.SlowDown -> {
              transientRecovering = false
              consecutiveNetworkFailures = 0
              currentIntervalSeconds += 5
              slowDownActive = true
            }
            is TokenApiResult.TransientServerError -> {
              transientRecovering = true
            }
            is TokenApiResult.NetworkError -> {
              consecutiveNetworkFailures++
              transientRecovering = true
              if (consecutiveNetworkFailures >= MAX_CONSECUTIVE_NETWORK_FAILURES) {
                send(SignInPollEvent.Failed(AuthFailure.NetworkFailure(tokenResult.message)))
                break
              }
            }
            is TokenApiResult.Failure -> {
              send(SignInPollEvent.Failed(tokenResult.failure))
              break
            }
            is TokenApiResult.Success -> {
              val token = tokenResult.token
              val scopes =
                token.scope
                  .split(" ")
                  .map { it.trim() }
                  .filter { it.isNotBlank() }
              val expiresAt = clockMillis() + token.expiresIn.coerceAtLeast(60L) * 1000L

              val accountResult =
                authService.fetchAuthenticatedAccount(
                  accessToken = token.accessToken,
                  refreshToken = token.refreshToken,
                  expiresAtMillis = expiresAt,
                  tokenType = token.tokenType,
                  grantedScopes = scopes,
                )

              val account =
                accountResult.getOrElse { err ->
                  send(
                    SignInPollEvent.Failed(
                      AuthFailure.ApiPermissionError(
                        err.localizedMessage
                          ?: "Unable to load YouTube account details after authorization."
                      )
                    )
                  )
                  return@channelFlow
                }

              send(SignInPollEvent.Authorized(account))
              break
            }
          }
        }
      } finally {
        countdownJob.cancel()
      }
    }

  private companion object {
    const val MAX_CONSECUTIVE_NETWORK_FAILURES = 6
  }
}

class AuthFailureException(val failure: AuthFailure) : Exception(failure.message)
