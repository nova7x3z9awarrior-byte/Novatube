package com.example.ui.signin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.auth.model.AuthFailure
import com.example.auth.model.SignInScreenState
import com.example.auth.model.SignInUiState
import com.example.auth.presenter.SignInView
import com.example.auth.presenter.YTSignInPresenter
import com.example.auth.service.SignInBrowserHelper
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.YouTubeRed

/**
 * Layer 1: NewTube SignInView Compose Implementation.
 * Performs zero authentication networking directly; receives callbacks & state updates from YTSignInPresenter.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewTubeSignInSheet(
  presenter: YTSignInPresenter,
  onDismiss: () -> Unit,
  onShowToast: (String) -> Unit = {},
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val uiState by presenter.uiState.collectAsStateWithLifecycle()

  DisposableEffect(presenter) {
    val viewCallback =
      object : SignInView {
        override fun showCode(userCode: String, signInUrl: String, fullSignInUrl: String) = Unit
        override fun showSuccess() = Unit
        override fun showError(message: String) = Unit
        override fun close() = onDismiss()
      }
    presenter.attachView(viewCallback)
    onDispose { presenter.detachView() }
  }

  LaunchedEffect(presenter) {
    presenter.startSignIn(forceRestart = false)
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    NewTubeSignInContent(
      uiState = uiState,
      onContinueWithGoogle = { ctx ->
        val opened =
          SignInBrowserHelper.openVerificationPage(
            context = ctx,
            fullSignInUrl = uiState.fullSignInUrl,
            fallbackSignInUrl = uiState.signInUrl,
          )
        if (opened) {
          presenter.markBrowserOpened()
        } else {
          onShowToast("No browser found. Open ${uiState.signInUrl} on any device.")
        }
      },
      onTryAgain = { presenter.retrySignIn() },
      onCancel = { presenter.cancelSignIn() },
      onDone = { presenter.closeAfterSuccessOrError() },
    )
  }
}

@Composable
fun NewTubeSignInContent(
  uiState: SignInUiState,
  onContinueWithGoogle: (Context) -> Unit,
  onTryAgain: () -> Unit,
  onCancel: () -> Unit,
  onDone: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var showQrSection by remember { mutableStateOf(true) }
  var codeCopiedBanner by remember(uiState.userCode) { mutableStateOf(false) }

  fun copyCodeToClipboard() {
    if (uiState.userCode.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("YouTube Verification Code", uiState.userCode))
    codeCopiedBanner = true
    Toast.makeText(context, "Code copied", Toast.LENGTH_SHORT).show()
  }

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 10.dp)
        .padding(bottom = 26.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Banner Header
    Box(
      modifier = Modifier.fillMaxWidth().height(92.dp).clip(RoundedCornerShape(16.dp))
    ) {
      Image(
        painter = painterResource(id = R.drawable.img_velotube_banner_1796943407973),
        contentDescription = "VeloTube Header",
        modifier = Modifier.matchParentSize(),
        contentScale = ContentScale.Crop,
      )
      Row(
        modifier = Modifier.align(Alignment.CenterStart).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Filled.AccountCircle,
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(32.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column {
          Text(
            text = stringResource(R.string.sign_in_title),
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "Device Code Authorization",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.85f),
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    when (uiState.screenState) {
      SignInScreenState.LOADING -> {
        Spacer(modifier = Modifier.height(14.dp))
        CircularProgressIndicator(color = YouTubeRed, modifier = Modifier.testTag("auth_loading"))
        Spacer(modifier = Modifier.height(16.dp))
        Text(
          text = "Generating YouTube device code...",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = "Contacting Google Device Authorization endpoint",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(18.dp))
        OutlinedButton(
          onClick = onCancel,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("auth_cancel_button"),
        ) {
          Text("Cancel")
        }
      }

      SignInScreenState.READY,
      SignInScreenState.WAITING -> {
        val isWaiting = uiState.screenState == SignInScreenState.WAITING
        Text(
          text =
            if (isWaiting) {
              "Finish approving VeloTube in your browser. Your account will connect automatically."
            } else {
              "1. Tap the code card or Copy Code.\n2. Tap Continue with Google (or scan QR on another device).\n3. Pick your Google account and approve YouTube access."
            },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Verification Code Card (tap-to-copy)
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          modifier =
            Modifier.fillMaxWidth()
              .border(1.5.dp, YouTubeRed.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
              .clip(RoundedCornerShape(16.dp))
              .clickable { copyCodeToClipboard() }
              .testTag("auth_code_card"),
        ) {
          Column(
            modifier = Modifier.padding(vertical = 16.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text(
              text = if (codeCopiedBanner) "CODE COPIED TO CLIPBOARD" else "TAP CODE TO COPY",
              style = MaterialTheme.typography.labelMedium,
              color = if (codeCopiedBanner) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
              letterSpacing = 1.1.sp,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = uiState.userCode,
              style =
                MaterialTheme.typography.headlineLarge.copy(
                  fontFamily = FontFamily.Monospace,
                  fontWeight = FontWeight.ExtraBold,
                  letterSpacing = 4.sp,
                ),
              color = MaterialTheme.colorScheme.onBackground,
              modifier = Modifier.testTag("auth_user_code"),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text = uiState.signInUrl,
              style = MaterialTheme.typography.bodyMedium,
              color = YouTubeRed,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.testTag("auth_verification_url"),
            )
          }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = { copyCodeToClipboard() },
            modifier = Modifier.weight(0.42f).height(48.dp).testTag("auth_copy_code_button"),
          ) {
            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Copy")
          }

          Button(
            onClick = { onContinueWithGoogle(context) },
            colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
            modifier = Modifier.weight(0.58f).height(48.dp).testTag("auth_open_browser_button"),
          ) {
            Icon(
              Icons.AutoMirrored.Filled.OpenInNew,
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text =
                if (isWaiting) stringResource(R.string.signin_reopen_browser)
                else stringResource(R.string.signin_continue_google),
              color = Color.White,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
            )
          }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Live Polling Status + Timer
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = YouTubeRed,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
              imageVector = Icons.Filled.Timer,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            val min = uiState.remainingSeconds / 60
            val sec = uiState.remainingSeconds % 60
            val statusLabel =
              when {
                uiState.isNetworkRecovering -> "Reconnecting •"
                isWaiting -> "Waiting for browser approval •"
                else -> "Listening for approval •"
              }
            val slowNote = if (uiState.isSlowDownAdjusted) " • Slow-down" else ""
            Text(
              text = String.format("%s %d:%02d%s", statusLabel, min, sec, slowNote),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.testTag("auth_polling_status"),
            )
          }
        }

        // Optional local QR Code (generated offline with ZXing from verification URL)
        val qrTarget = uiState.fullSignInUrl.ifBlank { uiState.signInUrl }
        if (qrTarget.isNotBlank()) {
          Spacer(modifier = Modifier.height(10.dp))
          TextButton(onClick = { showQrSection = !showQrSection }) {
            Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (showQrSection) "Hide QR Code" else "Show QR Code for another device")
          }
          AnimatedVisibility(visible = showQrSection) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              LocalQrCodeImage(
                url = qrTarget,
                contentDescription = "Google device authorization QR code",
                size = 152.dp,
                modifier = Modifier.testTag("auth_qr_code"),
              )
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text = "Scan with another phone/tablet camera to open approval page",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
            }
          }
        }

        Spacer(modifier = Modifier.height(10.dp))
        TextButton(
          onClick = onCancel,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("auth_cancel_button"),
        ) {
          Text("Cancel")
        }
      }

      SignInScreenState.SUCCESS -> {
        val account = uiState.signedInAccount
        if (account != null) {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(16.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (account.avatarUrl.isNotBlank()) {
                AsyncImage(
                  model = account.avatarUrl,
                  contentDescription = account.title,
                  modifier = Modifier.size(54.dp).clip(CircleShape),
                  contentScale = ContentScale.Crop,
                )
              } else {
                Box(
                  modifier = Modifier.size(54.dp).clip(CircleShape).background(YouTubeRed),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = account.title.take(1).uppercase(),
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                  )
                }
              }
              Spacer(modifier = Modifier.width(14.dp))
              Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Text(
                    text = account.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("auth_account_name"),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Signed in",
                    tint = EmeraldSuccess,
                    modifier = Modifier.size(18.dp),
                  )
                }
                Text(
                  text = "${account.handle} • ${account.subscriberCountFormatted}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceVariant,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.Security,
              contentDescription = null,
              tint = EmeraldSuccess,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
              text = "Account saved & encrypted with Android Keystore AES-256-GCM. All YouTube feeds are now personalized.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Button(
          onClick = onDone,
          colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("auth_done_button"),
        ) {
          Text("Done", color = Color.White, fontWeight = FontWeight.Bold)
        }
      }

      SignInScreenState.ERROR -> {
        val err = uiState.error
        Icon(
          imageVector = Icons.Filled.ErrorOutline,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
          text = err?.title ?: "Sign-In Interrupted",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.testTag("auth_error_title"),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = uiState.errorMessage ?: err?.message ?: "Unable to complete sign-in.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.testTag("auth_error_message"),
        )
        if (err is AuthFailure.DeveloperConfigurationRequired ||
          err is AuthFailure.UnsupportedAuthorizationGrant
        ) {
          Spacer(modifier = Modifier.height(10.dp))
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text =
                "Setup Info: Create an OAuth 2.0 Client ID of type 'TVs and Limited Input devices' in Google Cloud Console with YouTube Data API v3 enabled, then set YOUTUBE_OAUTH_CLIENT_ID and YOUTUBE_OAUTH_CLIENT_SECRET in AI Studio Secrets.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(12.dp),
            )
          }
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(14.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = onCancel,
            modifier = Modifier.weight(1f).height(48.dp),
          ) {
            Text("Close")
          }
          Button(
            onClick = onTryAgain,
            colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
            modifier = Modifier.weight(1f).height(48.dp).testTag("auth_retry_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Refresh,
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.signin_try_again), color = Color.White, fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}
