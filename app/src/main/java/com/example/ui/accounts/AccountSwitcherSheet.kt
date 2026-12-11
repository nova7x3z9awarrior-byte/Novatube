package com.example.ui.accounts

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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.auth.model.AccountManagerState
import com.example.auth.model.StoredAccount
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.YouTubeRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSwitcherSheet(
  accountState: AccountManagerState,
  onAddAccount: () -> Unit,
  onSwitchAccount: (String) -> Unit,
  onRemoveAccount: (String) -> Unit,
  onUseGuestMode: () -> Unit,
  onSignOutAll: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 10.dp)
          .padding(bottom = 26.dp),
    ) {
      Text(
        text = "YouTube Accounts",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Switch between Google accounts or browse in Guest Mode. Your local subscriptions and watch history stay safe on your device.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      accountState.sessionWarning?.let { warning ->
        Spacer(modifier = Modifier.height(10.dp))
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "${warning.title}: ${warning.message}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(12.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Guest Mode Row
      Surface(
        shape = RoundedCornerShape(14.dp),
        color =
          if (accountState.isGuestMode) MaterialTheme.colorScheme.surfaceContainerHighest
          else MaterialTheme.colorScheme.surfaceContainer,
        modifier =
          Modifier.fillMaxWidth()
            .then(
              if (accountState.isGuestMode) {
                Modifier.border(1.5.dp, YouTubeRed, RoundedCornerShape(14.dp))
              } else Modifier
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable {
              onUseGuestMode()
              onDismiss()
            }
            .testTag("account_guest_mode_row"),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
          ) {
            Icon(Icons.Filled.PersonOff, contentDescription = null)
          }
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Guest Mode (Local Profile)",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Anonymous browsing, local subscriptions & history only",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (accountState.isGuestMode) {
            Icon(
              imageVector = Icons.Filled.CheckCircle,
              contentDescription = "Active",
              tint = YouTubeRed,
            )
          }
        }
      }

      if (accountState.accounts.isNotEmpty()) {
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = "Saved Google Accounts (${accountState.accounts.size})",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          accountState.accounts.forEach { account ->
            val isActive =
              !accountState.isGuestMode && accountState.activeAccount?.accountId == account.accountId
            AccountRowCard(
              account = account,
              isActive = isActive,
              onSelect = {
                onSwitchAccount(account.accountId)
                onDismiss()
              },
              onRemove = { onRemoveAccount(account.accountId) },
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      Button(
        onClick = {
          onDismiss()
          onAddAccount()
        },
        colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("account_add_button"),
      ) {
        Icon(Icons.Filled.Add, contentDescription = null, tint = Color.White)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text =
            if (accountState.accounts.isEmpty()) "Sign in with YouTube"
            else "Add Another Account",
          color = Color.White,
          fontWeight = FontWeight.Bold,
        )
      }

      if (accountState.accounts.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
          onClick = {
            onSignOutAll()
            onDismiss()
          },
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("account_sign_out_all_button"),
        ) {
          Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Sign Out All Accounts")
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
      HorizontalDivider()
      Spacer(modifier = Modifier.height(10.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Filled.Security,
          contentDescription = null,
          tint = EmeraldSuccess,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "Tokens are encrypted with Android Keystore AES-256-GCM and cached per account.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun AccountRowCard(
  account: StoredAccount,
  isActive: Boolean,
  onSelect: () -> Unit,
  onRemove: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color =
      if (isActive) MaterialTheme.colorScheme.surfaceContainerHighest
      else MaterialTheme.colorScheme.surfaceContainer,
    modifier =
      Modifier.fillMaxWidth()
        .then(
          if (isActive) Modifier.border(1.5.dp, EmeraldSuccess, RoundedCornerShape(14.dp))
          else Modifier
        )
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onSelect)
        .testTag("account_row_${account.accountId}"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (account.avatarUrl.isNotBlank()) {
        AsyncImage(
          model = account.avatarUrl,
          contentDescription = account.title,
          modifier = Modifier.size(44.dp).clip(CircleShape),
          contentScale = ContentScale.Crop,
        )
      } else {
        Box(
          modifier = Modifier.size(44.dp).clip(CircleShape).background(YouTubeRed),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Filled.AccountCircle,
            contentDescription = null,
            tint = Color.White,
          )
        }
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = account.title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${account.handle} • ${account.subscriberCountFormatted}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (isActive) {
        Icon(
          imageVector = Icons.Filled.CheckCircle,
          contentDescription = "Active account",
          tint = EmeraldSuccess,
          modifier = Modifier.padding(end = 4.dp),
        )
      }
      IconButton(
        onClick = onRemove,
        modifier = Modifier.testTag("account_remove_${account.accountId}"),
      ) {
        Icon(
          imageVector = Icons.Filled.DeleteOutline,
          contentDescription = "Remove ${account.title}",
        )
      }
    }
  }
}
