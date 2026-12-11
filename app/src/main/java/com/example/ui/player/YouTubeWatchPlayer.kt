package com.example.ui.player

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.auth.model.AccountManagerState
import com.example.data.api.CommentItem
import com.example.data.api.VideoItem
import com.example.data.preferences.VideoQuality
import com.example.ui.PlaybackProgress
import com.example.ui.PlayerUiState
import com.example.ui.components.YouTubeVideoCard
import com.example.ui.theme.YouTubeRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Composable
fun ExoPlayerSurfaceView(
  exoPlayer: ExoPlayer,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val playerView = remember {
    PlayerView(context).apply {
      useController = false
      layoutParams =
        ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }
  }

  DisposableEffect(exoPlayer) {
    playerView.player = exoPlayer
    onDispose { playerView.player = null }
  }

  AndroidView(factory = { playerView }, modifier = modifier)
}

@Composable
fun YouTubeMiniPlayerBar(
  playerState: PlayerUiState,
  onExpand: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val video = playerState.activeVideo ?: return
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    tonalElevation = 4.dp,
    modifier =
      modifier
        .fillMaxWidth()
        .height(60.dp)
        .clickable(onClick = onExpand)
        .testTag("mini_player_bar"),
  ) {
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      AsyncImage(
        model = video.thumbnailUrl,
        contentDescription = video.title,
        modifier =
          Modifier.size(width = 88.dp, height = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black),
        contentScale = ContentScale.Crop,
      )
      Spacer(modifier = Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = video.title,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = video.channelTitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = onTogglePlayPause, modifier = Modifier.testTag("mini_player_play_pause")) {
        Icon(
          imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
          contentDescription = if (playerState.isPlaying) "Pause" else "Play",
        )
      }
      IconButton(onClick = onClose, modifier = Modifier.testTag("mini_player_close")) {
        Icon(Icons.Filled.Close, contentDescription = "Close mini player")
      }
    }
  }
}

@Composable
fun YouTubeWatchOverlay(
  playerState: PlayerUiState,
  playbackProgressFlow: StateFlow<PlaybackProgress>,
  accountState: AccountManagerState,
  exoPlayer: ExoPlayer,
  doubleTapSeekSeconds: Int,
  onCollapse: () -> Unit,
  onToggleFullscreen: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSeekBySeconds: (Int) -> Unit,
  onSetSpeed: (Float) -> Unit,
  onSetQuality: (VideoQuality) -> Unit,
  onRetryStream: () -> Unit,
  onToggleCaptions: () -> Unit,
  watchLaterVideoIds: Set<String>,
  onLike: (String) -> Unit,
  onDislike: (String) -> Unit,
  onSubscribe: (channelId: String, channelTitle: String, avatarUrl: String) -> Unit,
  onToggleWatchLater: (VideoItem) -> Unit,
  onDownloadClick: (VideoItem) -> Unit,
  onDownloadFlacClick: (VideoItem) -> Unit,
  onMoreOptionsClick: (VideoItem) -> Unit,
  onSortComments: (String, String) -> Unit,
  onPostComment: (String, String) -> Unit,
  onSelectUpNext: (VideoItem) -> Unit,
  modifier: Modifier = Modifier,
) {
  val video = playerState.activeVideo ?: return
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  BackHandler {
    if (playerState.isFullscreen) onToggleFullscreen() else onCollapse()
  }

  var showDescription by remember { mutableStateOf(false) }
  var showCommentsSheet by remember { mutableStateOf(false) }
  var showControlsOverlay by remember { mutableStateOf(true) }
  var seekFeedbackText by remember { mutableStateOf<String?>(null) }
  var speedMenuExpanded by remember { mutableStateOf(false) }
  var qualityMenuExpanded by remember { mutableStateOf(false) }

  val isSignedIn = !accountState.isGuestMode && accountState.activeAccount != null
  val isStreamReady = !playerState.resolvedStreamUrl.isNullOrBlank()
  val isLiked = video.id in playerState.likedVideoIds
  val isDisliked = video.id in playerState.dislikedVideoIds
  val isSubscribed = video.channelId in playerState.subscribedChannelIds
  val isInWatchLater = video.id in watchLaterVideoIds

  Surface(
    color = MaterialTheme.colorScheme.background,
    modifier =
      modifier
        .fillMaxSize()
        .then(if (!playerState.isFullscreen) Modifier.statusBarsPadding() else Modifier),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Native Media3 ExoPlayer Video Surface (16:9 or Fullscreen, zero Chromium WebView overhead)
      Box(
        modifier =
          if (playerState.isFullscreen) Modifier.fillMaxSize().background(Color.Black)
          else Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
      ) {
        if (isStreamReady) {
          ExoPlayerSurfaceView(exoPlayer = exoPlayer, modifier = Modifier.fillMaxSize())

          // Double-tap left/right gesture detector + single-tap controls toggle
          Box(
            modifier =
              Modifier.fillMaxSize().pointerInput(doubleTapSeekSeconds) {
                detectTapGestures(
                  onTap = { showControlsOverlay = !showControlsOverlay },
                  onDoubleTap = { offset ->
                    val isRight = offset.x > size.width / 2f
                    val delta = if (isRight) doubleTapSeekSeconds else -doubleTapSeekSeconds
                    onSeekBySeconds(delta)
                    seekFeedbackText =
                      if (isRight) "+${doubleTapSeekSeconds}s" else "-${doubleTapSeekSeconds}s"
                    scope.launch {
                      delay(700L)
                      seekFeedbackText = null
                    }
                  },
                )
              }
          )
        } else {
          AsyncImage(
            model = video.thumbnailUrl,
            contentDescription = video.title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
          )
          Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))

          if (playerState.isStreamLoading) {
            Column(
              modifier = Modifier.align(Alignment.Center),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              CircularProgressIndicator(color = YouTubeRed)
              Spacer(modifier = Modifier.height(8.dp))
              Text(
                text = "Loading native stream...",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
              )
            }
          } else if (playerState.streamErrorMessage != null) {
            Column(
              modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Text(
                text = playerState.streamErrorMessage,
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Spacer(modifier = Modifier.height(10.dp))
              Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                  onClick = onRetryStream,
                  colors = ButtonDefaults.buttonColors(containerColor = YouTubeRed),
                ) {
                  Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Retry", color = Color.White)
                }
                OutlinedButton(
                  onClick = {
                    runCatching {
                      context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${video.id}"))
                      )
                    }
                  }
                ) {
                  Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("YouTube", color = Color.White)
                }
              }
            }
          }
        }

        // Top bar inside player (collapse, speed, quality, captions, fullscreen)
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .align(Alignment.TopCenter)
              .background(Color.Black.copy(alpha = 0.45f))
              .padding(horizontal = 6.dp, vertical = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = onCollapse, modifier = Modifier.testTag("player_collapse_button")) {
            Icon(
              imageVector = Icons.Filled.KeyboardArrowDown,
              contentDescription = "Minimize player",
              tint = Color.White,
            )
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onToggleCaptions) {
              Icon(
                imageVector = Icons.Filled.ClosedCaption,
                contentDescription = "Captions",
                tint = if (playerState.captionsEnabled) YouTubeRed else Color.White,
              )
            }
            Box {
              IconButton(onClick = { speedMenuExpanded = true }) {
                Icon(Icons.Filled.Speed, contentDescription = "Playback speed", tint = Color.White)
              }
              DropdownMenu(
                expanded = speedMenuExpanded,
                onDismissRequest = { speedMenuExpanded = false },
              ) {
                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                  DropdownMenuItem(
                    text = { Text("${spd}x" + if (playerState.playbackSpeed == spd) " ✓" else "") },
                    onClick = {
                      speedMenuExpanded = false
                      onSetSpeed(spd)
                    },
                  )
                }
              }
            }
            Box {
              IconButton(onClick = { qualityMenuExpanded = true }) {
                Icon(Icons.Filled.Tune, contentDescription = "Quality", tint = Color.White)
              }
              DropdownMenu(
                expanded = qualityMenuExpanded,
                onDismissRequest = { qualityMenuExpanded = false },
              ) {
                playerState.availableQualities.forEach { q ->
                  DropdownMenuItem(
                    text = { Text(q.label + if (playerState.selectedQuality == q) " ✓" else "") },
                    onClick = {
                      qualityMenuExpanded = false
                      onSetQuality(q)
                    },
                  )
                }
              }
            }
            IconButton(
              onClick = onToggleFullscreen,
              modifier = Modifier.testTag("player_fullscreen_button"),
            ) {
              Icon(
                imageVector =
                  if (playerState.isFullscreen) Icons.Filled.FullscreenExit
                  else Icons.Filled.Fullscreen,
                contentDescription = "Fullscreen",
                tint = Color.White,
              )
            }
          }
        }

        // Native ExoPlayer center & scrubber controls
        if (isStreamReady) {
          androidx.compose.animation.AnimatedVisibility(
            visible = showControlsOverlay,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
          ) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(24.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(
                onClick = { onSeekBySeconds(-doubleTapSeekSeconds) },
                modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)),
              ) {
                Icon(Icons.Filled.FastRewind, contentDescription = "Rewind", tint = Color.White)
              }
              IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.size(60.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.65f)),
              ) {
                Icon(
                  imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                  contentDescription = "Play/Pause",
                  tint = Color.White,
                  modifier = Modifier.size(34.dp),
                )
              }
              IconButton(
                onClick = { onSeekBySeconds(doubleTapSeekSeconds) },
                modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)),
              ) {
                Icon(Icons.Filled.FastForward, contentDescription = "Forward", tint = Color.White)
              }
            }
          }

          seekFeedbackText?.let { fb ->
            Surface(
              color = Color.Black.copy(alpha = 0.72f),
              shape = RoundedCornerShape(20.dp),
              modifier = Modifier.align(Alignment.Center),
            ) {
              Text(
                text = fb,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
              )
            }
          }

          if (showControlsOverlay) {
            PlayerProgressBar(
              playbackProgressFlow = playbackProgressFlow,
              onSeekTo = onSeekTo,
              modifier = Modifier.align(Alignment.BottomCenter),
            )
          }
        }
      }

      if (!playerState.isFullscreen) {
        LazyColumn(
          contentPadding = PaddingValues(bottom = 32.dp),
          modifier = Modifier.fillMaxSize(),
        ) {
          item(key = "watch_meta") {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
              Text(
                text = video.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { showDescription = !showDescription },
              )
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text =
                  listOf(
                    video.viewCountText,
                    video.publishedAtText,
                    playerState.activeQualityLabel.takeIf { it.isNotBlank() && it != "Auto" }.orEmpty(),
                    "...more",
                  )
                    .filter { it.isNotBlank() }
                    .joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { showDescription = !showDescription },
              )
              if (showDescription && video.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                  shape = RoundedCornerShape(10.dp),
                  color = MaterialTheme.colorScheme.surfaceContainerLow,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = video.description,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                  )
                }
              }
            }
          }

          // Channel row
          item(key = "watch_channel") {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (video.channelAvatarUrl.isNotBlank()) {
                AsyncImage(
                  model = video.channelAvatarUrl,
                  contentDescription = video.channelTitle,
                  modifier = Modifier.size(38.dp).clip(CircleShape),
                  contentScale = ContentScale.Crop,
                )
              } else {
                Box(
                  modifier = Modifier.size(38.dp).clip(CircleShape).background(YouTubeRed),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = video.channelTitle.take(1).uppercase().ifEmpty { "C" },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                  )
                }
              }
              Spacer(modifier = Modifier.width(10.dp))
              Text(
                text = video.channelTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              if (video.channelId != "local" && video.channelId != "direct") {
                Button(
                  onClick = {
                    onSubscribe(video.channelId, video.channelTitle, video.channelAvatarUrl)
                  },
                  colors =
                    ButtonDefaults.buttonColors(
                      containerColor =
                        if (isSubscribed) MaterialTheme.colorScheme.surfaceVariant
                        else MaterialTheme.colorScheme.onBackground,
                      contentColor =
                        if (isSubscribed) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.background,
                    ),
                  shape = RoundedCornerShape(20.dp),
                ) {
                  Text(
                    text = if (isSubscribed) "Subscribed" else "Subscribe",
                    fontWeight = FontWeight.Bold,
                  )
                }
              }
            }
          }

          // YouTube action pills row
          item(key = "watch_actions") {
            LazyRow(
              contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              item {
                WatchActionPill(
                  icon = Icons.Filled.ThumbUp,
                  label = video.likeCountText.ifBlank { "Like" },
                  highlighted = isLiked,
                  onClick = { onLike(video.id) },
                )
              }
              item {
                WatchActionPill(
                  icon = Icons.Filled.ThumbDown,
                  label = "Dislike",
                  highlighted = isDisliked,
                  onClick = { onDislike(video.id) },
                )
              }
              item {
                WatchActionPill(
                  icon = Icons.Filled.Share,
                  label = "Share",
                  onClick = {
                    val shareIntent =
                      Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(
                          Intent.EXTRA_TEXT,
                          "${video.title}\nhttps://www.youtube.com/watch?v=${video.id}",
                        )
                      }
                    context.startActivity(Intent.createChooser(shareIntent, "Share Video"))
                  },
                )
              }
              item {
                WatchActionPill(
                  icon = if (isInWatchLater) Icons.Filled.WatchLater else Icons.Outlined.WatchLater,
                  label = if (isInWatchLater) "Saved" else "Watch later",
                  highlighted = isInWatchLater,
                  onClick = { onToggleWatchLater(video) },
                )
              }
              item {
                WatchActionPill(
                  icon = Icons.Filled.Download,
                  label = "Download",
                  onClick = { onDownloadClick(video) },
                )
              }
              item {
                WatchActionPill(
                  icon = Icons.Filled.AudioFile,
                  label = "FLAC Audio",
                  onClick = { onDownloadFlacClick(video) },
                )
              }
            }
          }

          // Comments preview card
          item(key = "watch_comments_preview") {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              modifier =
                Modifier.fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 6.dp)
                  .clickable { showCommentsSheet = true }
                  .testTag("watch_comments_card"),
            ) {
              Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Filled.Comment,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = "Comments ${video.commentCountText}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                  )
                }
                Spacer(modifier = Modifier.height(6.dp))
                val preview = playerState.comments.firstOrNull()
                Text(
                  text =
                    preview?.let { "${it.authorName}: ${it.text}" }
                      ?: playerState.commentsMessage
                      ?: "Tap to view comments",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }

          if (playerState.upNextQueue.isNotEmpty()) {
            item(key = "up_next_header") {
              Text(
                text = "Up next",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
              )
            }
            items(
              items = playerState.upNextQueue,
              key = { "upnext_${it.id}" },
              contentType = { "video_card" },
            ) { nextVideo ->
              YouTubeVideoCard(
                video = nextVideo,
                onClick = { onSelectUpNext(nextVideo) },
                onMoreOptionsClick = { onMoreOptionsClick(nextVideo) },
              )
            }
          }
        }
      }
    }
  }

  if (showCommentsSheet) {
    CommentsBottomSheet(
      videoId = video.id,
      comments = playerState.comments,
      sortOrder = playerState.commentsSortOrder,
      isLoading = playerState.isCommentsLoading,
      message = playerState.commentsMessage,
      isSignedIn = isSignedIn,
      onSortChange = { order -> onSortComments(video.id, order) },
      onPostComment = { text -> onPostComment(video.id, text) },
      onDismiss = { showCommentsSheet = false },
    )
  }
}

@Composable
private fun WatchActionPill(
  icon: ImageVector,
  label: String,
  highlighted: Boolean = false,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color =
      if (highlighted) YouTubeRed.copy(alpha = 0.18f)
      else MaterialTheme.colorScheme.surfaceVariant,
    modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (highlighted) YouTubeRed else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (highlighted) YouTubeRed else MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsBottomSheet(
  videoId: String,
  comments: List<CommentItem>,
  sortOrder: String,
  isLoading: Boolean,
  message: String?,
  isSignedIn: Boolean,
  onSortChange: (String) -> Unit,
  onPostComment: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var draftComment by remember { mutableStateOf("") }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Comments",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = sortOrder == "relevance",
            onClick = { onSortChange("relevance") },
            label = { Text("Top") },
          )
          FilterChip(
            selected = sortOrder == "time",
            onClick = { onSortChange("time") },
            label = { Text("Newest") },
          )
        }
      }

      if (isSignedIn) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = draftComment,
            onValueChange = { draftComment = it },
            placeholder = { Text("Add a comment...") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          IconButton(
            onClick = {
              onPostComment(draftComment)
              draftComment = ""
            },
            enabled = draftComment.isNotBlank(),
          ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Post comment", tint = YouTubeRed)
          }
        }
      }

      HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

      when {
        isLoading -> {
          Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = YouTubeRed)
          }
        }
        message != null && comments.isEmpty() -> {
          Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(24.dp),
          )
        }
        comments.isEmpty() -> {
          Text(
            text = "No comments yet.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(24.dp),
          )
        }
        else -> {
          LazyColumn(modifier = Modifier.fillMaxWidth().height(380.dp)) {
            items(
              items = comments,
              key = { it.id },
              contentType = { "comment_row" },
            ) { comment ->
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
              ) {
                if (comment.authorAvatarUrl.isNotBlank()) {
                  AsyncImage(
                    model = comment.authorAvatarUrl,
                    contentDescription = comment.authorName,
                    modifier = Modifier.size(32.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                  )
                } else {
                  Box(
                    modifier =
                      Modifier.size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                  ) {
                    Text(comment.authorName.take(1).uppercase(), fontWeight = FontWeight.Bold)
                  }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "${comment.authorName} • ${comment.publishedAtText}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Spacer(modifier = Modifier.height(3.dp))
                  Text(text = comment.text, style = MaterialTheme.typography.bodyMedium)
                  Spacer(modifier = Modifier.height(6.dp))
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                      imageVector = Icons.Filled.ThumbUp,
                      contentDescription = null,
                      modifier = Modifier.size(14.dp),
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                      text = comment.likeCount.toString(),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (comment.replyCount > 0) {
                      Spacer(modifier = Modifier.width(14.dp))
                      Text(
                        text = "${comment.replyCount} replies",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.SemiBold,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PlayerProgressBar(
  playbackProgressFlow: StateFlow<PlaybackProgress>,
  onSeekTo: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  val progress by playbackProgressFlow.collectAsStateWithLifecycle()
  if (progress.durationMs <= 0L) return
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .background(Color.Black.copy(alpha = 0.55f))
        .padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = formatMs(progress.currentPositionMs),
      color = Color.White,
      style = MaterialTheme.typography.labelSmall,
    )
    Slider(
      value = progress.currentPositionMs.toFloat(),
      onValueChange = { onSeekTo(it.toLong()) },
      valueRange = 0f..progress.durationMs.toFloat().coerceAtLeast(1f),
      colors =
        SliderDefaults.colors(
          thumbColor = YouTubeRed,
          activeTrackColor = YouTubeRed,
          inactiveTrackColor = Color.White.copy(alpha = 0.35f),
        ),
      modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
    )
    Text(
      text = formatMs(progress.durationMs),
      color = Color.White,
      style = MaterialTheme.typography.labelSmall,
    )
  }
}

private fun formatMs(ms: Long): String {
  val totalSec = (ms / 1000L).coerceAtLeast(0L)
  val m = totalSec / 60
  val s = totalSec % 60
  return String.format("%d:%02d", m, s)
}
