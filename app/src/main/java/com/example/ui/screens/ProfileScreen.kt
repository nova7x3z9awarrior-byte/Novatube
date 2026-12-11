package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.example.auth.model.AccountManagerState
import com.example.data.api.VideoItem
import com.example.data.download.DownloadStatus
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.WatchHistoryEntity
import com.example.data.local.WatchLaterEntity
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.VideoQuality
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.YouTubeRed

private enum class ProfileFolder {
  OVERVIEW,
  DOWNLOADS,
  WATCH_LATER,
  HISTORY,
}

private enum class DownloadFilter(val label: String) {
  ALL("All"),
  VIDEOS("Videos"),
  AUDIO("FLAC Audio"),
}

@Composable
fun ProfileScreen(
  accountState: AccountManagerState,
  downloads: List<DownloadedMediaEntity>,
  watchLater: List<WatchLaterEntity>,
  watchHistory: List<WatchHistoryEntity>,
  preferences: UserPreferences,
  onOpenSignIn: () -> Unit,
  onOpenAccountSwitcher: () -> Unit,
  onOpenSettings: () -> Unit,
  onClearHistory: () -> Unit,
  onRemoveWatchLater: (String) -> Unit,
  onClearWatchLater: () -> Unit,
  onPlayDownloaded: (DownloadedMediaEntity) -> Unit,
  onPlayVideo: (VideoItem) -> Unit,
  onDownloadVideoClick: (VideoItem) -> Unit,
  onMoreOptionsClick: (VideoItem) -> Unit,
  onCancelDownload: (String) -> Unit,
  onDeleteDownload: (String) -> Unit,
  onStartDirectUrlDownload: (title: String, url: String, quality: VideoQuality, asFlac: Boolean) -> Unit,
  listState: LazyListState = rememberLazyListState(),
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var activeFolder by rememberSaveable { mutableStateOf(ProfileFolder.OVERVIEW) }
  var downloadFilter by rememberSaveable { mutableStateOf(DownloadFilter.ALL) }
  var showDirectDownloadDialog by remember { mutableStateOf(false) }

  BackHandler(enabled = activeFolder != ProfileFolder.OVERVIEW) {
    activeFolder = ProfileFolder.OVERVIEW
  }

  when (activeFolder) {
    ProfileFolder.DOWNLOADS -> {
      val filteredDownloads by
        remember(downloads, downloadFilter) {
          derivedStateOf {
            when (downloadFilter) {
              DownloadFilter.ALL -> downloads
              DownloadFilter.VIDEOS -> downloads.filter { !it.isAudioOnly }
              DownloadFilter.AUDIO -> downloads.filter { it.isAudioOnly }
            }
          }
        }
      Column(modifier = modifier.fillMaxSize().testTag("profile_downloads_folder_view")) {
        FolderTopBar(
          title = "Downloads",
          subtitle = "${downloads.size} files • Downloads/VeloTube",
          onBack = { activeFolder = ProfileFolder.OVERVIEW },
          trailingContent = {
            Button(
              onClick = { showDirectDownloadDialog = true },
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
              modifier = Modifier.testTag("add_direct_download_button"),
            ) {
              Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text("URL", color = MaterialTheme.colorScheme.onSurface)
            }
          },
        )
        LazyRow(
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(DownloadFilter.entries) { filter ->
            FilterChip(
              selected = downloadFilter == filter,
              onClick = { downloadFilter = filter },
              label = { Text(filter.label) },
            )
          }
        }
        if (filteredDownloads.isEmpty()) {
          EmptyFolderCard(
            icon = Icons.Filled.FolderOpen,
            title = "No offline files yet",
            subtitle =
              "Tap ⋮ on any video and choose Download to pick resolution (360p–4K) or FLAC Audio.",
          )
        } else {
          LazyColumn(
            contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
            modifier = Modifier.fillMaxSize(),
          ) {
            items(
              items = filteredDownloads,
              key = { it.id },
              contentType = { "download_row" },
            ) { item ->
              DownloadMediaRow(
                item = item,
                onPlay = { onPlayDownloaded(item) },
                onOpenInFileManager = { openDownloadedInFileManager(context, item) },
                onCancel = { onCancelDownload(item.id) },
                onDelete = { onDeleteDownload(item.id) },
              )
            }
          }
        }
      }
    }

    ProfileFolder.WATCH_LATER -> {
      Column(modifier = modifier.fillMaxSize().testTag("profile_watch_later_folder_view")) {
        FolderTopBar(
          title = "Watch Later",
          subtitle = "${watchLater.size} saved videos",
          onBack = { activeFolder = ProfileFolder.OVERVIEW },
          trailingContent = {
            if (watchLater.isNotEmpty()) {
              TextButton(
                onClick = onClearWatchLater,
                modifier = Modifier.testTag("clear_watch_later_button"),
              ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Clear")
              }
            }
          },
        )
        if (watchLater.isEmpty()) {
          EmptyFolderCard(
            icon = Icons.Filled.WatchLater,
            title = "Watch Later is empty",
            subtitle = "Tap ⋮ on any video and choose Save to Watch Later to keep it here.",
          )
        } else {
          LazyColumn(
            contentPadding = PaddingValues(vertical = 8.dp, horizontal = 0.dp).let {
              PaddingValues(top = 8.dp, bottom = 96.dp)
            },
            modifier = Modifier.fillMaxSize(),
          ) {
            items(
              items = watchLater,
              key = { it.videoId },
              contentType = { "watch_later_row" },
            ) { saved ->
              val video = remember(saved) { saved.toVideoItem() }
              LibraryVideoListRow(
                video = video,
                onPlay = { onPlayVideo(video) },
                onDownload = { onDownloadVideoClick(video) },
                onRemove = { onRemoveWatchLater(saved.videoId) },
                onMoreOptions = { onMoreOptionsClick(video) },
              )
            }
          }
        }
      }
    }

    ProfileFolder.HISTORY -> {
      Column(modifier = modifier.fillMaxSize().testTag("profile_history_folder_view")) {
        FolderTopBar(
          title = "History",
          subtitle = "${watchHistory.size} watched videos",
          onBack = { activeFolder = ProfileFolder.OVERVIEW },
          trailingContent = {
            if (watchHistory.isNotEmpty()) {
              TextButton(
                onClick = onClearHistory,
                modifier = Modifier.testTag("clear_history_button"),
              ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Clear")
              }
            }
          },
        )
        if (watchHistory.isEmpty()) {
          EmptyFolderCard(
            icon = Icons.Filled.History,
            title = "No watch history yet",
            subtitle = "Videos you play will appear here for quick replay.",
          )
        } else {
          LazyColumn(
            contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
            modifier = Modifier.fillMaxSize(),
          ) {
            items(
              items = watchHistory,
              key = { it.videoId },
              contentType = { "history_list_row" },
            ) { entry ->
              val video = remember(entry) { entry.toVideoItem() }
              LibraryVideoListRow(
                video = video,
                onPlay = { onPlayVideo(video) },
                onDownload = { onDownloadVideoClick(video) },
                onRemove = null,
                onMoreOptions = { onMoreOptionsClick(video) },
              )
            }
          }
        }
      }
    }

    ProfileFolder.OVERVIEW -> {
      val activeAccount = if (!accountState.isGuestMode) accountState.activeAccount else null
      val activeDownloadCount =
        remember(downloads) {
          downloads.count {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.MERGING
          }
        }
      val totalDownloadedMb =
        remember(downloads) {
          val bytes = downloads.filter { it.status == DownloadStatus.COMPLETED }.sumOf { it.fileSizeBytes }
          bytes / (1024.0 * 1024.0)
        }

      LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 96.dp),
        modifier = modifier.fillMaxSize().testTag("profile_screen_list"),
      ) {
        // 1. Account / Guest Card
        item(key = "profile_account_card", contentType = "profile_account_card") {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
          ) {
            Column(modifier = Modifier.padding(16.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (activeAccount != null) {
                  if (activeAccount.avatarUrl.isNotBlank()) {
                    val avatarReq =
                      remember(activeAccount.avatarUrl) {
                        ImageRequest.Builder(context)
                          .data(activeAccount.avatarUrl)
                          .size(120, 120)
                          .precision(Precision.INEXACT)
                          .crossfade(false)
                          .build()
                      }
                    AsyncImage(
                      model = avatarReq,
                      contentDescription = activeAccount.title,
                      modifier = Modifier.size(50.dp).clip(CircleShape),
                      contentScale = ContentScale.Crop,
                    )
                  } else {
                    Box(
                      modifier = Modifier.size(50.dp).clip(CircleShape).background(YouTubeRed),
                      contentAlignment = Alignment.Center,
                    ) {
                      Text(
                        activeAccount.title.take(1).uppercase(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                      )
                    }
                  }
                  Spacer(modifier = Modifier.width(12.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = activeAccount.title,
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.Bold,
                    )
                    val extraCount = (accountState.accounts.size - 1).coerceAtLeast(0)
                    val subtext =
                      if (extraCount > 0) "${activeAccount.handle} • +$extraCount more saved"
                      else "${activeAccount.handle} • YouTube account linked"
                    Text(
                      text = subtext,
                      style = MaterialTheme.typography.bodySmall,
                      color = EmeraldSuccess,
                    )
                  }
                  OutlinedButton(
                    onClick = onOpenAccountSwitcher,
                    modifier = Modifier.testTag("profile_manage_account_button"),
                  ) {
                    Text("Accounts")
                  }
                } else {
                  Box(
                    modifier =
                      Modifier.size(50.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(
                      imageVector = Icons.Filled.AccountCircle,
                      contentDescription = null,
                      modifier = Modifier.size(32.dp),
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Spacer(modifier = Modifier.width(12.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Guest Mode (Local Profile)",
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "Private device-only folders, Watch Later & History",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                  }
                }
              }

              if (activeAccount == null) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text(
                    text = "Optional: Link Google account for YouTube sync",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                  )
                  if (accountState.accounts.isNotEmpty()) {
                    OutlinedButton(onClick = onOpenAccountSwitcher) {
                      Text("Switch")
                    }
                  }
                  OutlinedButton(
                    onClick = onOpenSignIn,
                    modifier = Modifier.testTag("profile_optional_sign_in_button"),
                  ) {
                    Text("Sign in")
                  }
                }
              }
            }
          }
        }

        // 2. Profile Library Folders Section (Downloads Folder, Watch Later, History)
        item(key = "library_folders_header", contentType = "section_header") {
          Text(
            text = "Library & Folders",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
          )
        }

        item(key = "library_folders_card", contentType = "library_folders_card") {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
          ) {
            Column {
              val downloadsSubtitle =
                buildString {
                  append("${downloads.size} files")
                  if (totalDownloadedMb >= 0.1) {
                    append(String.format(" • %.1f MB", totalDownloadedMb))
                  }
                  if (activeDownloadCount > 0) {
                    append(" • $activeDownloadCount active")
                  }
                }
              ProfileFolderRow(
                icon = Icons.Filled.Folder,
                iconTint = YouTubeRed,
                title = "Downloads Folder",
                subtitle = downloadsSubtitle,
                badgeText = downloads.size.toString(),
                onClick = { activeFolder = ProfileFolder.DOWNLOADS },
                trailingAction = {
                  IconButton(
                    onClick = { showDirectDownloadDialog = true },
                    modifier = Modifier.testTag("add_direct_download_button"),
                  ) {
                    Icon(Icons.Filled.Add, contentDescription = "Download from URL")
                  }
                },
                modifier = Modifier.testTag("profile_folder_downloads"),
              )
              HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
              )
              ProfileFolderRow(
                icon = Icons.Filled.WatchLater,
                iconTint = MaterialTheme.colorScheme.primary,
                title = "Watch Later",
                subtitle =
                  if (watchLater.isEmpty()) "No saved videos yet"
                  else "${watchLater.size} saved videos",
                badgeText = watchLater.size.toString(),
                onClick = { activeFolder = ProfileFolder.WATCH_LATER },
                modifier = Modifier.testTag("profile_folder_watch_later"),
              )
              HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
              )
              ProfileFolderRow(
                icon = Icons.Filled.History,
                iconTint = MaterialTheme.colorScheme.tertiary,
                title = "History",
                subtitle =
                  if (watchHistory.isEmpty()) "No watched videos yet"
                  else "${watchHistory.size} watched videos",
                badgeText = watchHistory.size.toString(),
                onClick = { activeFolder = ProfileFolder.HISTORY },
                modifier = Modifier.testTag("profile_folder_history"),
              )
            }
          }
        }

        // 3. Watch Later Quick Strip
        if (watchLater.isNotEmpty()) {
          item(key = "watch_later_strip_header", contentType = "section_header") {
            SectionRowHeader(
              icon = Icons.Filled.WatchLater,
              title = "Watch Later",
              actionLabel = "View all",
              onAction = { activeFolder = ProfileFolder.WATCH_LATER },
            )
          }
          item(key = "watch_later_strip_row", contentType = "video_strip") {
            LazyRow(
              contentPadding = PaddingValues(horizontal = 16.dp),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              items(
                items = watchLater.take(12),
                key = { "wl_${it.videoId}" },
                contentType = { "strip_card" },
              ) { entry ->
                val video = remember(entry) { entry.toVideoItem() }
                HorizontalPreviewCard(
                  video = video,
                  onClick = { onPlayVideo(video) },
                  onMoreClick = { onMoreOptionsClick(video) },
                )
              }
            }
          }
        }

        // 4. Watch History Quick Strip
        if (watchHistory.isNotEmpty()) {
          item(key = "history_strip_header", contentType = "section_header") {
            SectionRowHeader(
              icon = Icons.Filled.History,
              title = "History",
              actionLabel = "View all",
              onAction = { activeFolder = ProfileFolder.HISTORY },
            )
          }
          item(key = "history_strip_row", contentType = "video_strip") {
            LazyRow(
              contentPadding = PaddingValues(horizontal = 16.dp),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              items(
                items = watchHistory.take(12),
                key = { "hist_${it.videoId}" },
                contentType = { "strip_card" },
              ) { entry ->
                val video = remember(entry) { entry.toVideoItem() }
                HorizontalPreviewCard(
                  video = video,
                  onClick = { onPlayVideo(video) },
                  onMoreClick = { onMoreOptionsClick(video) },
                )
              }
            }
          }
        }

        // 5. Recent Downloads Preview
        item(key = "recent_downloads_header", contentType = "section_header") {
          SectionRowHeader(
            icon = Icons.Filled.FolderOpen,
            title = "Downloads (${downloads.size})",
            actionLabel = "Open Folder",
            onAction = { activeFolder = ProfileFolder.DOWNLOADS },
          )
        }

        if (downloads.isEmpty()) {
          item(key = "downloads_empty_overview") {
            EmptyFolderCard(
              icon = Icons.Filled.FolderOpen,
              title = "No offline files yet",
              subtitle =
                "Tap ⋮ on any video and choose Download to pick quality (360p–4K) or FLAC Audio.",
            )
          }
        } else {
          items(
            items = downloads.take(5),
            key = { "dl_preview_${it.id}" },
            contentType = { "download_row" },
          ) { item ->
            DownloadMediaRow(
              item = item,
              onPlay = { onPlayDownloaded(item) },
              onOpenInFileManager = { openDownloadedInFileManager(context, item) },
              onCancel = { onCancelDownload(item.id) },
              onDelete = { onDeleteDownload(item.id) },
            )
          }
          if (downloads.size > 5) {
            item(key = "downloads_view_all_btn") {
              TextButton(
                onClick = { activeFolder = ProfileFolder.DOWNLOADS },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
              ) {
                Text("View all ${downloads.size} downloads")
              }
            }
          }
        }
      }
    }
  }

  if (showDirectDownloadDialog) {
    DirectMediaDownloadDialog(
      defaultQuality = preferences.defaultVideoQuality,
      onDismiss = { showDirectDownloadDialog = false },
      onConfirm = { title, url, quality, asFlac ->
        showDirectDownloadDialog = false
        onStartDirectUrlDownload(title, url, quality, asFlac)
      },
    )
  }
}

@Composable
private fun FolderTopBar(
  title: String,
  subtitle: String,
  onBack: () -> Unit,
  trailingContent: @Composable () -> Unit = {},
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(onClick = onBack, modifier = Modifier.testTag("folder_back_button")) {
      Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Profile")
    }
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    trailingContent()
  }
}

@Composable
private fun ProfileFolderRow(
  icon: ImageVector,
  iconTint: Color,
  title: String,
  subtitle: String,
  badgeText: String,
  onClick: () -> Unit,
  trailingAction: (@Composable () -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier =
        Modifier.size(42.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(iconTint.copy(alpha = 0.14f)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(22.dp),
      )
    }
    Spacer(modifier = Modifier.width(14.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
      Text(
        text = badgeText,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      )
    }
    if (trailingAction != null) {
      Spacer(modifier = Modifier.width(4.dp))
      trailingAction()
    } else {
      Spacer(modifier = Modifier.width(4.dp))
      Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = "Open $title",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun SectionRowHeader(
  icon: ImageVector,
  title: String,
  actionLabel: String,
  onAction: () -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
    }
    TextButton(onClick = onAction) {
      Text(actionLabel)
    }
  }
}

@Composable
private fun HorizontalPreviewCard(
  video: VideoItem,
  onClick: () -> Unit,
  onMoreClick: () -> Unit,
) {
  val context = LocalContext.current
  val req =
    remember(video.thumbnailUrl) {
      ImageRequest.Builder(context)
        .data(video.thumbnailUrl)
        .size(320, 180)
        .precision(Precision.INEXACT)
        .crossfade(false)
        .build()
    }
  Column(modifier = Modifier.width(160.dp).clickable(onClick = onClick)) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(90.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
      AsyncImage(
        model = req,
        contentDescription = video.title,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
      )
      if (video.durationText.isNotBlank()) {
        Box(
          modifier =
            Modifier.align(Alignment.BottomEnd)
              .padding(4.dp)
              .clip(RoundedCornerShape(4.dp))
              .background(Color.Black.copy(alpha = 0.8f))
        ) {
          Text(
            text = video.durationText,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
          )
        }
      }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.Top) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = video.title,
          style = MaterialTheme.typography.labelLarge,
          maxLines = 2,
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
      IconButton(
        onClick = onMoreClick,
        modifier = Modifier.size(32.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.MoreVert,
          contentDescription = "More options",
          modifier = Modifier.size(18.dp),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun LibraryVideoListRow(
  video: VideoItem,
  onPlay: () -> Unit,
  onDownload: () -> Unit,
  onRemove: (() -> Unit)?,
  onMoreOptions: () -> Unit,
) {
  val context = LocalContext.current
  val thumbReq =
    remember(video.thumbnailUrl) {
      ImageRequest.Builder(context)
        .data(video.thumbnailUrl)
        .size(280, 158)
        .precision(Precision.INEXACT)
        .crossfade(false)
        .build()
    }
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onPlay)
        .padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier =
        Modifier.size(width = 124.dp, height = 70.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.surfaceVariant),
      contentAlignment = Alignment.Center,
    ) {
      AsyncImage(
        model = thumbReq,
        contentDescription = video.title,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop,
      )
      if (video.durationText.isNotBlank()) {
        Box(
          modifier =
            Modifier.align(Alignment.BottomEnd)
              .padding(4.dp)
              .clip(RoundedCornerShape(4.dp))
              .background(Color.Black.copy(alpha = 0.8f))
        ) {
          Text(
            text = video.durationText,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
          )
        }
      }
    }
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = video.title,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(3.dp))
      Text(
        text = video.channelTitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    IconButton(onClick = onDownload) {
      Icon(Icons.Filled.Download, contentDescription = "Download ${video.title}")
    }
    if (onRemove != null) {
      IconButton(onClick = onRemove) {
        Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove from folder")
      }
    }
    IconButton(onClick = onMoreOptions) {
      Icon(Icons.Filled.MoreVert, contentDescription = "More options")
    }
  }
}

@Composable
private fun EmptyFolderCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
  ) {
    Column(
      modifier = Modifier.padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(40.dp),
      )
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
  }
}

private fun WatchHistoryEntity.toVideoItem(): VideoItem =
  VideoItem(
    id = videoId,
    title = title,
    channelId = "",
    channelTitle = channelName,
    channelAvatarUrl = "",
    thumbnailUrl = thumbnailUrl,
    durationText = durationText,
    durationSeconds = 0,
    viewCountText = "",
    publishedAtText = "",
    description = "",
    likeCountText = "",
    commentCountText = "",
  )

private fun WatchLaterEntity.toVideoItem(): VideoItem =
  VideoItem(
    id = videoId,
    title = title,
    channelId = channelId,
    channelTitle = channelTitle,
    channelAvatarUrl = channelAvatarUrl,
    thumbnailUrl = thumbnailUrl,
    durationText = durationText,
    durationSeconds = durationSeconds,
    viewCountText = viewCountText,
    publishedAtText = publishedAtText,
    description = "",
    likeCountText = "",
    commentCountText = "",
  )

private fun openDownloadedInFileManager(context: android.content.Context, item: DownloadedMediaEntity) {
  if (item.mediaUri.isNotBlank()) {
    runCatching {
      val mimeType =
        when {
          item.fileName.endsWith(".flac", ignoreCase = true) -> "audio/flac"
          item.fileName.endsWith(".m4a", ignoreCase = true) -> "audio/mp4"
          item.fileName.endsWith(".webm", ignoreCase = true) && item.isAudioOnly -> "audio/webm"
          item.fileName.endsWith(".webm", ignoreCase = true) -> "video/webm"
          item.isAudioOnly -> "audio/*"
          else -> "video/mp4"
        }
      val intent =
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(Uri.parse(item.mediaUri), mimeType)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      context.startActivity(Intent.createChooser(intent, "Open from File Manager"))
    }
  }
}
