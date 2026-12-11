package com.example.auth.presenter

import com.example.auth.account.YouTubeAccountManager
import com.example.auth.model.AuthFailure
import com.example.auth.model.DeviceAuthPrompt
import com.example.auth.model.SignInScreenState
import com.example.auth.model.SignInUiState
import com.example.auth.service.AuthFailureException
import com.example.auth.service.SignInPollEvent
import com.example.auth.service.SignInService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Layer 1 UI Callback Contract matching NewTube's SignInView interface.
 */
interface SignInView {
  fun showCode(userCode: String, signInUrl: String, fullSignInUrl: String)
  fun showSuccess()
  fun showError(message: String)
  fun close()
}

/**
 * Layer 2: Authentication Presenter (equivalent to NewTube's YTSignInPresenter).
 * Manages device-code login lifecycle independently of Composables/Activities:
 * - Prevents duplicate simultaneous sign-in jobs
 * - Disposes previous subscriptions cleanly
 * - Delivers code & URLs via SignInView + StateFlow<SignInUiState>
 * - Handles browser activation transition (READY -> WAITING)
 * - Notifies YouTubeAccountManager and keepalive hooks on completion/cancel/error
 */
class YTSignInPresenter(
  private val signInService: SignInService,
  private val accountManager: YouTubeAccountManager,
  private val onStartKeepalive: () -> Unit = {},
  private val onStopKeepalive: () -> Unit = {},
  private val onNotifySignInComplete: (accountTitle: String) -> Unit = {},
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
  private val _uiState = MutableStateFlow(SignInUiState())
  val uiState: StateFlow<SignInUiState> = _uiState.asStateFlow()

  private var attachedView: SignInView? = null
  private var activeAuthJob: Job? = null
  private var activePrompt: DeviceAuthPrompt? = null

  fun attachView(view: SignInView) {
    attachedView = view
    val state = _uiState.value
    when (state.screenState) {
      SignInScreenState.READY,
      SignInScreenState.WAITING -> {
        if (state.userCode.isNotBlank()) {
          view.showCode(state.userCode, state.signInUrl, state.fullSignInUrl)
        }
      }
      SignInScreenState.SUCCESS -> view.showSuccess()
      SignInScreenState.ERROR -> view.showError(state.errorMessage ?: "Authentication error")
      SignInScreenState.LOADING -> Unit
    }
  }

  fun detachView() {
    attachedView = null
  }

  /**
   * Starts a fresh sign-in flow unless an active READY/WAITING/LOADING session is already running.
   * Call [retrySignIn] to explicitly cancel any stale attempt and request a brand-new code.
   */
  fun startSignIn(forceRestart: Boolean = false) {
    val current = _uiState.value.screenState
    if (!forceRestart && activeAuthJob?.isActive == true &&
      (current == SignInScreenState.LOADING ||
        current == SignInScreenState.READY ||
        current == SignInScreenState.WAITING)
    ) {
      // Already in progress; re-emit current code if attached view just opened
      if (_uiState.value.userCode.isNotBlank()) {
        attachedView?.showCode(
          _uiState.value.userCode,
          _uiState.value.signInUrl,
          _uiState.value.fullSignInUrl,
        )
      }
      return
    }

    disposeActiveSubscription()
    activePrompt = null
    _uiState.value = SignInUiState(screenState = SignInScreenState.LOADING)

    activeAuthJob =
      scope.launch {
        val codeResult = signInService.startDeviceAuthorization()
        val prompt =
          codeResult.getOrElse { err ->
            val failure = (err as? AuthFailureException)?.failure ?: AuthFailure.TokenExchangeFailure(err.message ?: "")
            publishError(failure)
            return@launch
          }

        activePrompt = prompt
        _uiState.value =
          SignInUiState(
            screenState = SignInScreenState.READY,
            userCode = prompt.userCode,
            signInUrl = prompt.signInUrl,
            fullSignInUrl = prompt.fullSignInUrl,
            remainingSeconds = prompt.expiresInSeconds,
            intervalSeconds = prompt.intervalSeconds,
          )
        attachedView?.showCode(prompt.userCode, prompt.signInUrl, prompt.fullSignInUrl)

        signInService.observeAuthorizationProgress(prompt).collect { event ->
          when (event) {
            is SignInPollEvent.CountdownTick -> {
              _uiState.update { state ->
                if (state.screenState == SignInScreenState.READY ||
                  state.screenState == SignInScreenState.WAITING
                ) {
                  state.copy(
                    remainingSeconds = event.remainingSeconds,
                    intervalSeconds = event.intervalSeconds,
                    isSlowDownAdjusted = event.isSlowDownAdjusted,
                    isNetworkRecovering = event.isNetworkRecovering,
                  )
                } else state
              }
            }
            is SignInPollEvent.Failed -> {
              publishError(event.failure)
            }
            is SignInPollEvent.Authorized -> {
              onStopKeepalive()
              accountManager.addOrSelectAccount(event.account)
              _uiState.update { state ->
                state.copy(
                  screenState = SignInScreenState.SUCCESS,
                  signedInAccount = event.account,
                  error = null,
                  errorMessage = null,
                )
              }
              attachedView?.showSuccess()
              onNotifySignInComplete(event.account.title)
            }
          }
        }
      }
  }

  fun retrySignIn() {
    startSignIn(forceRestart = true)
  }

  /**
   * Called when user taps "Continue with Google" to open Chrome Custom Tabs / browser.
   * Transitions screen state from READY to WAITING while keeping code visible and starts keepalive.
   */
  fun markBrowserOpened() {
    val st = _uiState.value
    if (st.screenState == SignInScreenState.READY || st.screenState == SignInScreenState.WAITING) {
      _uiState.update { it.copy(screenState = SignInScreenState.WAITING) }
      onStartKeepalive()
    }
  }

  fun cancelSignIn() {
    disposeActiveSubscription()
    activePrompt = null
    _uiState.value = SignInUiState(screenState = SignInScreenState.LOADING)
    attachedView?.close()
  }

  fun closeAfterSuccessOrError() {
    onStopKeepalive()
    attachedView?.close()
  }

  private fun publishError(failure: AuthFailure) {
    onStopKeepalive()
    activePrompt = null
    _uiState.update { state ->
      state.copy(
        screenState = SignInScreenState.ERROR,
        error = failure,
        errorMessage = failure.message,
      )
    }
    attachedView?.showError(failure.message)
  }

  fun disposeActiveSubscription() {
    onStopKeepalive()
    activeAuthJob?.cancel()
    activeAuthJob = null
  }
}
