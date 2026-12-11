package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.api.VideoItem
import com.example.data.local.NotificationEntity
import com.example.ui.theme.YouTubeRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsSheet(
  notifications: List<NotificationEntity>,
  onMarkAllRead: () -> Unit,
  onClearAll: () -> Unit,
  onSelectVideo: (VideoItem) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  LaunchedEffect(Unit) { onMarkAllRead() }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "Notifications",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
        if (notifications.isNotEmpty()) {
          TextButton(onClick = onClearAll) { Text("Clear all") }
        }
      }

      if (notifications.isEmpty()) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(36.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Icon(
            imageVector = Icons.Filled.NotificationsNone,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(44.dp),
          )
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = "Your notifications live here",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "Subscribe to your favorite channels to get alerts for new videos.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
          items(items = notifications, key = { it.id }) { item ->
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clickable {
                    onDismiss()
                    onSelectVideo(
                      VideoItem(
                        id = item.videoId,
                        title = item.title,
                        channelId = "",
                        channelTitle = item.channelName,
                        channelAvatarUrl = item.channelAvatarUrl,
                        thumbnailUrl = item.thumbnailUrl,
                        durationText = "",
                        durationSeconds = 0,
                        viewCountText = "",
                        publishedAtText = "New",
                        description = "",
                        likeCountText = "",
                        commentCountText = "",
                      )
                    )
                  }
                  .padding(horizontal = 16.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (!item.isRead) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(YouTubeRed))
                Spacer(modifier = Modifier.width(8.dp))
              }
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "${item.channelName} uploaded: ${item.title}",
                  style = MaterialTheme.typography.bodyMedium,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Spacer(modifier = Modifier.width(12.dp))
              AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = item.title,
                modifier =
                  Modifier.size(width = 80.dp, height = 46.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentScale = ContentScale.Crop,
              )
            }
          }
        }
      }
    }
  }
}
