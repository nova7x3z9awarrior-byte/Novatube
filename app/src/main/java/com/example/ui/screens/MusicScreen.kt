package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.api.VideoItem
import com.example.ui.FeedUiState
import com.example.ui.components.ApiConfigurationEmptyState
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.YouTubeRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicScreen(
  state: FeedUiState,
  onRefresh: () -> Unit,
  onPlayTrack: (VideoItem) -> Unit,
  onDownloadFlac: (VideoItem) -> Unit,
  listState: LazyListState = rememberLazyListState(),
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val quickPicks = remember(state.videos) { state.videos.take(8) }

  PullToRefreshBox(
    isRefreshing = state.isLoading && state.videos.isNotEmpty(),
    onRefresh = onRefresh,
    modifier = modifier.fillMaxSize(),
  ) {
    when {
      state.isLoading && state.videos.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = YouTubeRed)
        }
      }
      (state.errorMessage != null || state.configMessage != null) && state.videos.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          ApiConfigurationEmptyState(
            title = "Music Unavailable",
            message = state.errorMessage ?: state.configMessage ?: "Check connection and retry.",
            onRetryClick = onRefresh,
            onSignInClick = null,
          )
        }
      }
      else -> {
        LazyColumn(
          state = listState,
          contentPadding = PaddingValues(bottom = 96.dp),
          modifier = Modifier.fillMaxSize().testTag("music_feed_list"),
        ) {
          item(key = "music_header", contentType = "music_banner") {
            Surface(
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().padding(14.dp),
            ) {
              Box(
                modifier =
                  Modifier.background(
                      Brush.linearGradient(
                        colors = listOf(Color(0xFF3A0010), Color(0xFF181818))
                      )
                    )
                    .padding(16.dp)
              ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    imageVector = Icons.Filled.HighQuality,
                    contentDescription = null,
                    tint = EmeraldSuccess,
                    modifier = Modifier.size(32.dp),
                  )
                  Spacer(modifier = Modifier.width(12.dp))
                  Column {
                    Text(
                      text = "Music • FLAC Lossless Ready",
                      style = MaterialTheme.typography.titleMedium,
                      color = Color.White,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "Stream ad-free & save audio exclusively in lossless FLAC format",
                      style = MaterialTheme.typography.bodySmall,
                      color = Color.White.copy(alpha = 0.78f),
                    )
                  }
                }
              }
            }
          }

          if (state.videos.size >= 3) {
            item(key = "music_quick_picks_title", contentType = "section_title") {
              Text(
                text = "Quick picks",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              )
            }

            item(key = "music_carousel", contentType = "music_carousel") {
              LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                items(items = quickPicks, key = { "pick_${it.id}" }, contentType = { "pick_card" }) { track ->
                  val pickReq =
                    remember(track.thumbnailUrl) {
                      ImageRequest.Builder(context)
                        .data(track.thumbnailUrl)
                        .size(320, 320)
                        .precision(Precision.INEXACT)
                        .crossfade(false)
                        .build()
                    }
                  Column(
                    modifier = Modifier.width(150.dp).clickable { onPlayTrack(track) }
                  ) {
                    Box(
                      modifier =
                        Modifier.size(150.dp)
                          .clip(RoundedCornerShape(12.dp))
                          .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                      AsyncImage(
                        model = pickReq,
                        contentDescription = track.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                      )
                      Box(
                        modifier =
                          Modifier.align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black.copy(alpha = 0.68f))
                      ) {
                        Icon(
                          imageVector = Icons.Filled.PlayArrow,
                          contentDescription = "Play",
                          tint = Color.White,
                          modifier = Modifier.padding(6.dp).size(18.dp),
                        )
                      }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                      text = track.title,
                      style = MaterialTheme.typography.titleSmall,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = track.channelTitle,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            }
          }

          item(key = "music_all_tracks_title", contentType = "section_title") {
            Text(
              text = "Trending music videos",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp),
            )
          }

          items(
            items = state.videos,
            key = { "track_${it.id}" },
            contentType = { "music_track_row" },
          ) { track ->
            val trackReq =
              remember(track.thumbnailUrl) {
                ImageRequest.Builder(context)
                  .data(track.thumbnailUrl)
                  .size(144, 144)
                  .precision(Precision.INEXACT)
                  .crossfade(false)
                  .build()
              }
            val metaLine = remember(track.id) { "${track.channelTitle} • ${track.durationText}" }
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clickable { onPlayTrack(track) }
                  .padding(horizontal = 16.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier =
                  Modifier.size(58.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
              ) {
                AsyncImage(
                  model = trackReq,
                  contentDescription = track.title,
                  modifier = Modifier.fillMaxSize(),
                  contentScale = ContentScale.Crop,
                )
              }
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = track.title,
                  style = MaterialTheme.typography.titleSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    imageVector = Icons.Filled.Audiotrack,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              IconButton(
                onClick = { onDownloadFlac(track) },
                modifier = Modifier.testTag("music_download_flac_${track.id}"),
              ) {
                Icon(
                  imageVector = Icons.Filled.Download,
                  contentDescription = "Download FLAC",
                  tint = MaterialTheme.colorScheme.onBackground,
                )
              }
            }
          }
        }
      }
    }
  }
}
