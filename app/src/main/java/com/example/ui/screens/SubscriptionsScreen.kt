package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.api.SubscriptionChannel
import com.example.data.api.VideoItem
import com.example.ui.SubscriptionsUiState
import com.example.ui.components.ApiConfigurationEmptyState
import com.example.ui.components.YouTubeVideoCard
import com.example.ui.theme.YouTubeRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
  state: SubscriptionsUiState,
  onSelectChannel: (String?) -> Unit,
  onRefresh: () -> Unit,
  onVideoClick: (VideoItem) -> Unit,
  onMoreOptionsClick: (VideoItem) -> Unit,
  onUnsubscribeChannel: (SubscriptionChannel) -> Unit,
  onDiscoverHome: () -> Unit,
  listState: LazyListState = rememberLazyListState(),
  modifier: Modifier = Modifier,
) {
  val filteredVideos by
    remember(state.videos, state.selectedChannelId) {
      derivedStateOf {
        val chId = state.selectedChannelId
        if (chId == null) state.videos else state.videos.filter { it.channelId == chId }
      }
    }

  val selectedChannel =
    remember(state.channels, state.selectedChannelId) {
      state.channels.firstOrNull { it.channelId == state.selectedChannelId }
    }

  PullToRefreshBox(
    isRefreshing = state.isLoading && state.videos.isNotEmpty(),
    onRefresh = onRefresh,
    modifier = modifier.fillMaxSize(),
  ) {
    when {
      state.isLoading && state.channels.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = YouTubeRed)
        }
      }
      state.errorMessage != null && state.channels.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          ApiConfigurationEmptyState(
            title = "Subscriptions Unavailable",
            message = state.errorMessage,
            onRetryClick = onRefresh,
            onSignInClick = null,
          )
        }
      }
      state.channels.isEmpty() -> {
        Box(
          modifier = Modifier.fillMaxSize().padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(22.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Icon(
                imageVector = Icons.Filled.Subscriptions,
                contentDescription = null,
                tint = YouTubeRed,
                modifier = Modifier.size(44.dp),
              )
              Spacer(modifier = Modifier.height(12.dp))
              Text(
                text = "No Subscriptions Yet",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
              )
              Spacer(modifier = Modifier.height(8.dp))
              Text(
                text =
                  "Subscribe to any channel without signing in, or restore backups from Settings → Backup, Import & Export.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
              Spacer(modifier = Modifier.height(18.dp))
              Button(
                onClick = onDiscoverHome,
                colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
                modifier = Modifier.fillMaxWidth().height(48.dp),
              ) {
                Text("Discover Channels", color = Color.White, fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }
      else -> {
        Column(modifier = Modifier.fillMaxSize()) {
          SubscriptionsChannelStrip(
            channels = state.channels,
            selectedChannelId = state.selectedChannelId,
            onSelectChannel = onSelectChannel,
          )
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text =
                selectedChannel?.title ?: "${state.channels.size} subscribed channels",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            if (selectedChannel != null) {
              TextButton(
                onClick = { onUnsubscribeChannel(selectedChannel) },
                modifier = Modifier.testTag("subs_unsubscribe_selected"),
              ) {
                Icon(
                  imageVector = Icons.Filled.NotificationsOff,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Unsubscribe")
              }
            }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          if (filteredVideos.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              Text(
                text =
                  if (selectedChannel != null)
                    "No public uploads found for ${selectedChannel.title} right now. Pull to refresh."
                  else "No recent uploads found yet. Pull to refresh.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp),
              )
            }
          } else {
            LazyColumn(
              state = listState,
              contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
              modifier = Modifier.fillMaxSize().testTag("subscriptions_feed_list"),
            ) {
              items(items = filteredVideos, key = { it.id }, contentType = { "video_card" }) { video ->
                val clickVideo = remember(video.id, onVideoClick) { { onVideoClick(video) } }
                val clickMore =
                  remember(video.id, onMoreOptionsClick) { { onMoreOptionsClick(video) } }
                YouTubeVideoCard(
                  video = video,
                  onClick = clickVideo,
                  onMoreOptionsClick = clickMore,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SubscriptionsChannelStrip(
  channels: List<SubscriptionChannel>,
  selectedChannelId: String?,
  onSelectChannel: (String?) -> Unit,
) {
  val context = LocalContext.current
  LazyRow(
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    item(key = "all_channels", contentType = "channel_chip_all") {
      val selected = selectedChannelId == null
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
          Modifier.width(60.dp)
            .clickable { onSelectChannel(null) }
            .testTag("sub_channel_all"),
      ) {
        Box(
          modifier =
            Modifier.size(52.dp)
              .clip(CircleShape)
              .background(
                if (selected) YouTubeRed else MaterialTheme.colorScheme.surfaceVariant
              ),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "All",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color =
              if (selected) Color.White
              else MaterialTheme.colorScheme.onSurface,
          )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "All",
          style = MaterialTheme.typography.labelSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    items(items = channels, key = { it.channelId }, contentType = { "channel_chip" }) { channel ->
      val selected = selectedChannelId == channel.channelId
      val avatarReq =
        remember(channel.avatarUrl) {
          if (channel.avatarUrl.isNotBlank()) {
            ImageRequest.Builder(context)
              .data(channel.avatarUrl)
              .size(128, 128)
              .precision(Precision.INEXACT)
              .crossfade(false)
              .build()
          } else null
        }
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
          Modifier.width(64.dp)
            .clickable { onSelectChannel(if (selected) null else channel.channelId) }
            .testTag("sub_channel_${channel.channelId}"),
      ) {
        if (avatarReq != null) {
          AsyncImage(
            model = avatarReq,
            contentDescription = channel.title,
            modifier =
              Modifier.size(52.dp)
                .clip(CircleShape)
                .then(
                  if (selected) Modifier.border(2.dp, YouTubeRed, CircleShape)
                  else Modifier
                ),
            contentScale = ContentScale.Crop,
          )
        } else {
          Box(
            modifier =
              Modifier.size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .then(
                  if (selected) Modifier.border(2.dp, YouTubeRed, CircleShape)
                  else Modifier
                ),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = channel.title.take(1).uppercase().ifEmpty { "C" },
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = channel.title,
          style = MaterialTheme.typography.labelSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          color =
            if (selected) MaterialTheme.colorScheme.onBackground
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
