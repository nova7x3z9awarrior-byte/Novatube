package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.download.DownloadStatus
import com.example.data.local.DownloadedMediaEntity
import com.example.data.preferences.VideoQuality
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.YouTubeRed

@Composable
internal fun DownloadMediaRow(
  item: DownloadedMediaEntity,
  onPlay: () -> Unit,
  onOpenInFileManager: () -> Unit,
  onCancel: () -> Unit,
  onDelete: () -> Unit,
) {
  val context = LocalContext.current
  val thumbReq =
    remember(item.thumbnailUrl) {
      if (item.thumbnailUrl.isNotBlank()) {
        ImageRequest.Builder(context)
          .data(item.thumbnailUrl)
          .size(192, 128)
          .precision(Precision.INEXACT)
          .crossfade(false)
          .build()
      } else {
        null
      }
    }
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier =
      Modifier.fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 6.dp)
        .clickable(enabled = item.status == DownloadStatus.COMPLETED, onClick = onPlay),
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier =
            Modifier.size(width = 88.dp, height = 56.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(MaterialTheme.colorScheme.surfaceVariant),
          contentAlignment = Alignment.Center,
        ) {
          if (thumbReq != null) {
            AsyncImage(
              model = thumbReq,
              contentDescription = item.title,
              modifier = Modifier.fillMaxSize(),
              contentScale = ContentScale.Crop,
            )
          } else {
            Icon(
              imageVector =
                if (item.isAudioOnly) Icons.Filled.AudioFile else Icons.Filled.VideoFile,
              contentDescription = null,
              tint = YouTubeRed,
            )
          }
          if (item.status == DownloadStatus.COMPLETED) {
            Icon(
              imageVector = Icons.Filled.PlayArrow,
              contentDescription = "Play",
              tint = Color.White,
              modifier =
                Modifier.size(28.dp)
                  .clip(CircleShape)
                  .background(Color.Black.copy(alpha = 0.6f))
                  .padding(4.dp),
            )
          }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${item.formatLabel} • ${item.relativeFolder}/${item.fileName}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(2.dp))
          val statusLabel =
            when (item.status) {
              DownloadStatus.DOWNLOADING ->
                "${item.progressPercent}% • ${formatSpeed(item.speedBytesPerSec)}"
              DownloadStatus.MERGING ->
                if (item.isAudioOnly) "Encoding FLAC Lossless..." else "Fast MediaMuxer merging..."
              DownloadStatus.COMPLETED ->
                "Saved (${formatFileSize(item.fileSizeBytes)})"
              DownloadStatus.FAILED -> item.errorMessage ?: "Failed"
              DownloadStatus.CANCELLED -> "Cancelled"
              else -> "Queued..."
            }
          Text(
            text = statusLabel,
            style = MaterialTheme.typography.labelSmall,
            color =
              when (item.status) {
                DownloadStatus.COMPLETED -> EmeraldSuccess
                DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.tertiary
              },
            maxLines = 2,
          )
        }

        if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.MERGING) {
          IconButton(onClick = onCancel) {
            Icon(Icons.Filled.Close, contentDescription = "Cancel download")
          }
        } else {
          if (item.status == DownloadStatus.COMPLETED) {
            IconButton(onClick = onOpenInFileManager) {
              Icon(Icons.Filled.FolderOpen, contentDescription = "Open in File Manager")
            }
          }
          IconButton(onClick = onDelete) {
            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete download")
          }
        }
      }

      if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.MERGING) {
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
          progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
          color = YouTubeRed,
        )
      }
    }
  }
}

@Composable
internal fun DirectMediaDownloadDialog(
  defaultQuality: VideoQuality,
  onDismiss: () -> Unit,
  onConfirm: (title: String, url: String, quality: VideoQuality, asFlac: Boolean) -> Unit,
) {
  var title by remember { mutableStateOf("") }
  var url by remember { mutableStateOf("") }
  var selectedQuality by remember { mutableStateOf(defaultQuality) }
  var asFlac by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Save Media to File Manager") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("Title") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = url,
          onValueChange = { url = it },
          label = { Text("Direct MP4 / Audio Stream URL") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = !asFlac,
            onClick = { asFlac = false },
            label = { Text("Video (${selectedQuality.badge})") },
          )
          FilterChip(
            selected = asFlac,
            onClick = { asFlac = true },
            label = { Text("FLAC Lossless") },
          )
        }
        if (!asFlac) {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(VideoQuality.entries) { q ->
              FilterChip(
                selected = selectedQuality == q,
                onClick = { selectedQuality = q },
                label = { Text(q.badge) },
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(title, url, selectedQuality, asFlac) },
        colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
      ) {
        Text("Download", color = Color.White)
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

private fun formatSpeed(bytesPerSec: Long): String {
  if (bytesPerSec <= 0L) return "0 KB/s"
  val mb = bytesPerSec / (1024.0 * 1024.0)
  return if (mb >= 1.0) String.format("%.1f MB/s", mb)
  else "${bytesPerSec / 1024L} KB/s"
}

private fun formatFileSize(bytes: Long): String {
  if (bytes <= 0L) return "0 KB"
  val mb = bytes / (1024.0 * 1024.0)
  return if (mb >= 1.0) String.format("%.1f MB", mb)
  else "${bytes / 1024L} KB"
}
