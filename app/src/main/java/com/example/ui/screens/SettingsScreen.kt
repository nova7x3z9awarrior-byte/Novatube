package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.auth.model.AccountManagerState
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.VideoQuality
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.YouTubeRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  preferences: UserPreferences,
  accountState: AccountManagerState,
  subscriptionsCount: Int,
  watchHistoryCount: Int,
  onSetDarkTheme: (Boolean) -> Unit,
  onSetAutoplayNext: (Boolean) -> Unit,
  onSetDoubleTapSeek: (Int) -> Unit,
  onSetDefaultQuality: (VideoQuality) -> Unit,
  onSetWifiOnlyDownloads: (Boolean) -> Unit,
  onSetNotificationsEnabled: (Boolean) -> Unit,
  onCheckNewVideosNow: () -> Unit,
  onExportJson: () -> Unit,
  onExportCsv: () -> Unit,
  onImportBackup: (replaceExisting: Boolean) -> Unit,
  onOpenAccountSheet: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)
  var showImportModeDialog by remember { mutableStateOf(false) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Settings", fontWeight = FontWeight.Bold) },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
      )
    },
    modifier = modifier.fillMaxSize(),
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
    ) {
      item { SettingsSectionHeader("General & Playback") }
      item {
        SettingsSwitchRow(
          icon = Icons.Filled.DarkMode,
          title = "Dark theme",
          subtitle = "YouTube OLED dark appearance",
          checked = preferences.darkThemeEnabled,
          onCheckedChange = onSetDarkTheme,
        )
      }
      item {
        SettingsSwitchRow(
          icon = Icons.Filled.PlayCircle,
          title = "Autoplay next video",
          subtitle = "Automatically queue and play recommended video",
          checked = preferences.autoplayNext,
          onCheckedChange = onSetAutoplayNext,
        )
      }
      item {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
          Text(
            text = "Double-tap to seek",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          Spacer(modifier = Modifier.height(6.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 10, 15, 30).forEach { sec ->
              FilterChip(
                selected = preferences.doubleTapSeekSeconds == sec,
                onClick = { onSetDoubleTapSeek(sec) },
                label = { Text("${sec}s") },
              )
            }
          }
        }
      }

      item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
      item { SettingsSectionHeader("Downloads & Quality (360p – 4K)") }
      item {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
          Text(
            text = "Pre-selected Download Quality",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "Quality picker always opens when you tap Download",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(6.dp))
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(VideoQuality.entries) { q ->
              FilterChip(
                selected = preferences.defaultVideoQuality == q,
                onClick = { onSetDefaultQuality(q) },
                label = { Text(q.badge) },
              )
            }
          }
        }
      }
      item {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Filled.HighQuality,
            contentDescription = null,
            tint = EmeraldSuccess,
          )
          Spacer(modifier = Modifier.width(16.dp))
          Column {
            Text(
              text = "Audio Download Format: FLAC Lossless",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "High-fidelity audio saved to Downloads/VeloTube/Music",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      item {
        SettingsSwitchRow(
          icon = Icons.Filled.Wifi,
          title = "Download over Wi-Fi only",
          subtitle = "Restrict downloads to Wi-Fi connections",
          checked = preferences.wifiOnlyDownloads,
          onCheckedChange = onSetWifiOnlyDownloads,
        )
      }

      item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
      item { SettingsSectionHeader("Backup, Import & Export") }
      item {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
          Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.Backup,
                contentDescription = null,
                tint = YouTubeRed,
                modifier = Modifier.size(22.dp),
              )
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Subscriptions & History Backup",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text =
                    "$subscriptionsCount subscriptions • $watchHistoryCount history items\nSupports VeloTube JSON, CSV, NewPipe JSON & Google Takeout",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onExportJson,
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                  ),
                modifier = Modifier.weight(1f).height(48.dp).testTag("backup_export_button"),
              ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("JSON")
              }
              Button(
                onClick = onExportCsv,
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                  ),
                modifier = Modifier.weight(1f).height(48.dp).testTag("backup_export_csv_button"),
              ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("CSV")
              }
              Button(
                onClick = { showImportModeDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
                modifier = Modifier.weight(1f).height(48.dp).testTag("backup_import_button"),
              ) {
                Icon(
                  Icons.Filled.UploadFile,
                  contentDescription = null,
                  tint = Color.White,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Import", color = Color.White, fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }

      item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
      item { SettingsSectionHeader("Notifications") }
      item {
        SettingsSwitchRow(
          icon = Icons.Filled.NotificationsActive,
          title = "New video alerts",
          subtitle = "Notify when subscribed channels upload new videos",
          checked = preferences.newVideoNotificationsEnabled,
          onCheckedChange = onSetNotificationsEnabled,
        )
      }
      item {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
          Button(
            onClick = onCheckNewVideosNow,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          ) {
            Text("Check Subscriptions Now", color = MaterialTheme.colorScheme.onSurface)
          }
        }
      }

      item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
      item { SettingsSectionHeader("Optional Google Account & OAuth Security") }
      item {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 8.dp)
              .clickable(onClick = onOpenAccountSheet),
        ) {
          Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Filled.AccountCircle, contentDescription = null)
              Spacer(modifier = Modifier.width(10.dp))
              val active = if (!accountState.isGuestMode) accountState.activeAccount else null
              val label =
                if (active != null) {
                  "Signed in as ${active.title} (${active.handle})"
                } else {
                  "Guest Mode (Tap to manage YouTube accounts)"
                }
              Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
              )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Filled.Security,
                contentDescription = null,
                tint = EmeraldSuccess,
                modifier = Modifier.padding(end = 8.dp),
              )
              Text(
                text =
                  "Google OAuth 2.0 Device Code Flow • Android Keystore AES-256-GCM token encryption active",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        Spacer(modifier = Modifier.height(48.dp))
      }
    }
  }

  if (showImportModeDialog) {
    AlertDialog(
      onDismissRequest = { showImportModeDialog = false },
      title = { Text("Import Backup") },
      text = {
        Text(
          "Choose whether to merge imported subscriptions & watch history with your existing items, or replace them."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showImportModeDialog = false
            onImportBackup(false)
          },
          colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
        ) {
          Text("Merge", color = Color.White)
        }
      },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          TextButton(onClick = { showImportModeDialog = false }) { Text("Cancel") }
          OutlinedButton(
            onClick = {
              showImportModeDialog = false
              onImportBackup(true)
            }
          ) {
            Text("Replace")
          }
        }
      },
    )
  }
}

@Composable
private fun SettingsSectionHeader(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.labelLarge,
    color = YouTubeRed,
    fontWeight = FontWeight.Bold,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
  )
}

@Composable
private fun SettingsSwitchRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable { onCheckedChange(!checked) }
        .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(imageVector = icon, contentDescription = null)
    Spacer(modifier = Modifier.width(16.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}
