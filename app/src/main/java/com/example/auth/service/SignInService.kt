package com.example.auth.service

import com.example.auth.model.AuthFailure
import com.example.auth.model.DeviceAuthPrompt
import com.example.auth.model.StoredAccount
import kotlinx.coroutines.flow.Flow

sealed interface SignInPollEvent {
  data class CountdownTick(
    val remainingSeconds: Int,
    val intervalSeconds: Int,
    val isSlowDownAdjusted: Boolean,
    val isNetworkRecovering: Boolean = false,
  ) : SignInPollEvent

  data class Authorized(val account: StoredAccount) : SignInPollEvent
  data class Failed(val failure: AuthFailure) : SignInPollEvent
}

/**
 * Layer 3: Account / Sign-In Service interface.
 */
interface SignInService {
  suspend fun startDeviceAuthorization(): Result<DeviceAuthPrompt>
  fun observeAuthorizationProgress(prompt: DeviceAuthPrompt): Flow<SignInPollEvent>
}
