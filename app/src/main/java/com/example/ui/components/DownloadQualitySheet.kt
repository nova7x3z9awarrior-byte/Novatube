package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.api.VideoItem
import com.example.data.newpipe.DownloadQualityOption
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.VideoQuality
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.YouTubeRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadQualitySheet(
  video: VideoItem,
  preferences: UserPreferences,
  onProbeOptions: suspend (String) -> List<DownloadQualityOption>,
  onDownloadVideo: (VideoQuality, setAsDefault: Boolean) -> Unit,
  onDownloadFlacAudio: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var selectedQuality by remember(video.id) { mutableStateOf(preferences.defaultVideoQuality) }
  var saveAsDefault by remember { mutableStateOf(false) }
  var probedOptions by remember(video.id) { mutableStateOf<List<DownloadQualityOption>>(emptyList()) }
  var isProbing by remember(video.id) { mutableStateOf(true) }

  LaunchedEffect(video.id) {
    isProbing = true
    val options = runCatching { onProbeOptions(video.id) }.getOrDefault(emptyList())
    probedOptions = options
    isProbing = false
    val selectedIsAvailable = options.firstOrNull { it.quality == selectedQuality }?.available == true
    if (!selectedIsAvailable) {
      val bestAvailable = options.firstOrNull { it.available }?.quality
      if (bestAvailable != null) {
        selectedQuality = bestAvailable
      }
    }
  }

  val optionsByQuality =
    remember(probedOptions) { probedOptions.associateBy { it.quality } }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 8.dp)
          .padding(bottom = 24.dp)
    ) {
      Text(
        text = "Select Download Quality",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = video.title,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      if (isProbing) {
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
          modifier = Modifier.fillMaxWidth(),
          color = YouTubeRed,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "Checking available 360p – 4K streams...",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Spacer(modifier = Modifier.height(10.dp))

      VideoQuality.entries.forEach { quality ->
        val probed = optionsByQuality[quality]
        val subDetail =
          when {
            probed == null -> null
            !probed.available -> "Auto-fallback to closest available"
            probed.estimatedBitrateKbps > 0 ->
              "${probed.containerLabel} • ~${probed.estimatedBitrateKbps} kbps"
            else -> "${probed.containerLabel} • High quality stream"
          }
        val dimmed = probed != null && !probed.available

        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clickable { selectedQuality = quality }
              .padding(vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          RadioButton(
            selected = selectedQuality == quality,
            onClick = { selectedQuality = quality },
          )
          Spacer(modifier = Modifier.width(8.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = quality.label,
              style = MaterialTheme.typography.bodyLarge,
              fontWeight = if (selectedQuality == quality) FontWeight.SemiBold else FontWeight.Normal,
              color =
                if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface,
            )
            if (subDetail != null) {
              Text(
                text = subDetail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Surface(
            shape = RoundedCornerShape(6.dp),
            color =
              if (selectedQuality == quality) YouTubeRed.copy(alpha = 0.16f)
              else MaterialTheme.colorScheme.surfaceVariant,
          ) {
            Text(
              text = quality.badge,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color =
                if (selectedQuality == quality) YouTubeRed
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }
      }

      HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .clickable { saveAsDefault = !saveAsDefault }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Checkbox(checked = saveAsDefault, onCheckedChange = { saveAsDefault = it })
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = "Set ${selectedQuality.label} as default resolution",
          style = MaterialTheme.typography.bodyMedium,
        )
      }

      Spacer(modifier = Modifier.height(12.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = {
            onDismiss()
            onDownloadFlacAudio()
          },
          modifier = Modifier.weight(1f).height(48.dp).testTag("sheet_download_flac"),
        ) {
          Icon(Icons.Filled.AudioFile, contentDescription = null, tint = EmeraldSuccess)
          Spacer(modifier = Modifier.width(6.dp))
          Text("FLAC Audio", maxLines = 1)
        }

        Button(
          onClick = {
            onDismiss()
            onDownloadVideo(selectedQuality, saveAsDefault)
          },
          colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
          modifier = Modifier.weight(1f).height(48.dp).testTag("sheet_download_video"),
        ) {
          Icon(Icons.Filled.Download, contentDescription = null, tint = Color.White)
          Spacer(modifier = Modifier.width(6.dp))
          Text("Download ${selectedQuality.badge}", color = Color.White, maxLines = 1)
        }
      }
    }
  }
}
