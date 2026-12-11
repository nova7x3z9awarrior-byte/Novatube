package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.api.VideoItem
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.YouTubeRed

@Composable
fun YouTubeTopBar(
  unreadNotifications: Int,
  onOpenSearch: () -> Unit,
  onOpenNotifications: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier =
            Modifier.size(width = 32.dp, height = 22.dp)
              .clip(RoundedCornerShape(6.dp))
              .background(YouTubeRed),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = "VeloTube emblem",
            tint = Color.White,
            modifier = Modifier.size(16.dp),
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "VeloTube",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.ExtraBold,
          color = MaterialTheme.colorScheme.onBackground,
        )
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          onClick = onOpenNotifications,
          modifier = Modifier.testTag("top_notifications_button"),
        ) {
          BadgedBox(
            badge = {
              if (unreadNotifications > 0) {
                Badge(containerColor = YouTubeRed) {
                  Text(
                    text = if (unreadNotifications > 9) "9+" else unreadNotifications.toString(),
                    color = Color.White,
                    fontSize = 10.sp,
                  )
                }
              }
            }
          ) {
            Icon(
              imageVector =
                if (unreadNotifications > 0) Icons.Filled.Notifications
                else Icons.Outlined.Notifications,
              contentDescription = "Notifications",
            )
          }
        }

        IconButton(
          onClick = onOpenSearch,
          modifier = Modifier.testTag("top_search_button"),
        ) {
          Icon(imageVector = Icons.Filled.Search, contentDescription = "Search")
        }

        IconButton(
          onClick = onOpenSettings,
          modifier = Modifier.testTag("top_settings_button"),
        ) {
          Icon(imageVector = Icons.Filled.Settings, contentDescription = "Settings")
        }
      }
    }
  }
}

@Composable
fun CategoryFilterChipsRow(
  categories: List<String>,
  selectedCategory: String,
  onSelectCategory: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyRow(
    modifier = modifier.fillMaxWidth(),
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    items(items = categories, key = { it }, contentType = { "category_chip" }) { category ->
      val selected = category == selectedCategory
      val bgColor =
        if (selected) MaterialTheme.colorScheme.onBackground
        else MaterialTheme.colorScheme.surfaceVariant
      val textColor =
        if (selected) MaterialTheme.colorScheme.background
        else MaterialTheme.colorScheme.onSurface
      Box(
        modifier =
          Modifier.clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .clickable { onSelectCategory(category) }
            .testTag("chip_$category")
      ) {
        Text(
          text = category,
          style = MaterialTheme.typography.labelLarge,
          color = textColor,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
      }
    }
  }
}

@Composable
fun YouTubeVideoCard(
  video: VideoItem,
  onClick: () -> Unit,
  onMoreOptionsClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current

  val thumbRequest =
    remember(video.thumbnailUrl) {
      ImageRequest.Builder(context)
        .data(video.thumbnailUrl)
        .size(720, 405)
        .precision(Precision.INEXACT)
        .crossfade(false)
        .build()
    }

  val avatarRequest =
    remember(video.channelAvatarUrl) {
      if (video.channelAvatarUrl.isNotBlank()) {
        ImageRequest.Builder(context)
          .data(video.channelAvatarUrl)
          .size(96, 96)
          .precision(Precision.INEXACT)
          .crossfade(false)
          .build()
      } else {
        null
      }
    }

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(bottom = 16.dp)
        .testTag("video_card_${video.id}")
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .aspectRatio(16f / 9f)
          .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
      AsyncImage(
        model = thumbRequest,
        contentDescription = video.title,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
      )
      if (video.durationText.isNotBlank()) {
        Box(
          modifier =
            Modifier.align(Alignment.BottomEnd)
              .padding(8.dp)
              .clip(RoundedCornerShape(4.dp))
              .background(Color.Black.copy(alpha = 0.82f))
        ) {
          Text(
            text = video.durationText,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 12.dp),
      verticalAlignment = Alignment.Top,
    ) {
      if (avatarRequest != null) {
        AsyncImage(
          model = avatarRequest,
          contentDescription = video.channelTitle,
          modifier = Modifier.size(36.dp).clip(CircleShape),
          contentScale = ContentScale.Crop,
        )
      } else {
        Box(
          modifier =
            Modifier.size(36.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.surfaceContainerHigh),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = video.channelTitle.take(1).uppercase().ifEmpty { "V" },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
        }
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = video.title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onBackground,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
          text = video.metadataSubtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      IconButton(
        onClick = onMoreOptionsClick,
        modifier = Modifier.testTag("video_more_${video.id}"),
      ) {
        Icon(
          imageVector = Icons.Filled.MoreVert,
          contentDescription = "More options for ${video.title}",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoOptionsBottomSheet(
  video: VideoItem,
  isSubscribed: Boolean,
  isInWatchLater: Boolean,
  onWatchVideo: () -> Unit,
  onToggleWatchLater: () -> Unit,
  onDownloadVideo: () -> Unit,
  onDownloadFlacAudio: () -> Unit,
  onToggleSubscribe: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val thumbReq =
    remember(video.thumbnailUrl) {
      ImageRequest.Builder(context)
        .data(video.thumbnailUrl)
        .size(240, 135)
        .precision(Precision.INEXACT)
        .crossfade(false)
        .build()
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
      // Video Header Preview (matches YouTube bottom sheet header)
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        AsyncImage(
          model = thumbReq,
          contentDescription = video.title,
          modifier =
            Modifier.size(width = 88.dp, height = 50.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(MaterialTheme.colorScheme.surfaceVariant),
          contentScale = ContentScale.Crop,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = video.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = video.metadataSubtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

      VideoSheetOptionRow(
        icon = Icons.Filled.PlayArrow,
        label = "Watch video",
        subtitle = "Play in native ad-free player",
        onClick = {
          onDismiss()
          onWatchVideo()
        },
        modifier = Modifier.testTag("sheet_option_watch"),
      )

      VideoSheetOptionRow(
        icon = if (isInWatchLater) Icons.Filled.WatchLater else Icons.Outlined.WatchLater,
        label = if (isInWatchLater) "Remove from Watch Later" else "Save to Watch Later",
        subtitle = if (isInWatchLater) "Currently in your Profile Watch Later folder" else "Keep in your Watch Later folder",
        iconTint = if (isInWatchLater) YouTubeRed else MaterialTheme.colorScheme.onSurface,
        onClick = {
          onDismiss()
          onToggleWatchLater()
        },
        modifier = Modifier.testTag("sheet_option_watch_later"),
      )

      VideoSheetOptionRow(
        icon = Icons.Filled.Download,
        label = "Download video",
        subtitle = "Select resolution (360p – 4K)",
        iconTint = YouTubeRed,
        onClick = {
          onDismiss()
          onDownloadVideo()
        },
        modifier = Modifier.testTag("sheet_option_download_video"),
      )

      VideoSheetOptionRow(
        icon = Icons.Filled.AudioFile,
        label = "Download Audio (FLAC Lossless)",
        subtitle = "Save high-fidelity audio to Downloads/VeloTube/Music",
        iconTint = EmeraldSuccess,
        onClick = {
          onDismiss()
          onDownloadFlacAudio()
        },
        modifier = Modifier.testTag("sheet_option_download_flac"),
      )

      if (video.channelId.isNotBlank() && video.channelId != "local" && video.channelId != "direct") {
        VideoSheetOptionRow(
          icon =
            if (isSubscribed) Icons.Filled.NotificationsOff
            else Icons.Filled.NotificationsActive,
          label =
            if (isSubscribed) "Unsubscribe from ${video.channelTitle}"
            else "Subscribe to ${video.channelTitle}",
          onClick = {
            onDismiss()
            onToggleSubscribe()
          },
          modifier = Modifier.testTag("sheet_option_subscribe"),
        )
      }

      VideoSheetOptionRow(
        icon = Icons.Filled.Share,
        label = "Share",
        subtitle = "Send YouTube link",
        onClick = {
          onDismiss()
          runCatching {
            val shareIntent =
              Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                  Intent.EXTRA_TEXT,
                  "${video.title}\nhttps://www.youtube.com/watch?v=${video.id}",
                )
              }
            context.startActivity(Intent.createChooser(shareIntent, "Share Video"))
          }
        },
        modifier = Modifier.testTag("sheet_option_share"),
      )
    }
  }
}

@Composable
private fun VideoSheetOptionRow(
  icon: ImageVector,
  label: String,
  subtitle: String? = null,
  iconTint: Color = MaterialTheme.colorScheme.onSurface,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 20.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = iconTint,
      modifier = Modifier.size(24.dp),
    )
    Spacer(modifier = Modifier.width(18.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
fun ApiConfigurationEmptyState(
  title: String,
  message: String,
  onRetryClick: () -> Unit,
  onSignInClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.fillMaxWidth().padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = message,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          if (onSignInClick != null) {
            Button(
              onClick = onSignInClick,
              colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
              modifier = Modifier.testTag("empty_state_sign_in_button"),
            ) {
              Text("Sign in with Google", color = Color.White)
            }
          }
          Button(
            onClick = onRetryClick,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface,
              ),
          ) {
            Text("Retry")
          }
        }
      }
    }
  }
}
