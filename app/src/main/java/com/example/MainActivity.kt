package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.api.VideoItem
import com.example.ui.MainViewModel
import com.example.ui.accounts.AccountSwitcherSheet
import com.example.ui.components.DownloadQualitySheet
import com.example.ui.components.VideoOptionsBottomSheet
import com.example.ui.components.YouTubeTopBar
import com.example.ui.player.YouTubeMiniPlayerBar
import com.example.ui.player.YouTubeWatchOverlay
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MusicScreen
import com.example.ui.screens.NotificationsSheet
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SubscriptionsScreen
import com.example.ui.signin.NewTubeSignInSheet
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.launch

private enum class MainTab(
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
) {
  Home("Home", Icons.Filled.Home, Icons.Outlined.Home),
  Music("Music", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
  Subscriptions("Subs", Icons.Filled.Subscriptions, Icons.Outlined.Subscriptions),
  Profile("Profile", Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle),
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    requestHighestRefreshRate()
    setContent {
      val viewModel: MainViewModel = viewModel(factory = MainViewModel.factory(application))
      val preferences by viewModel.preferences.collectAsStateWithLifecycle()
      val playerState by viewModel.playerState.collectAsStateWithLifecycle()

      LaunchedEffect(playerState.isFullscreen) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
          WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (playerState.isFullscreen) {
          controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
          controller.show(WindowInsetsCompat.Type.systemBars())
        }
      }

      MyApplicationTheme(darkTheme = preferences.darkThemeEnabled) {
        VeloTubeRoot(viewModel = viewModel)
      }
    }
  }

  private fun requestHighestRefreshRate() {
    runCatching {
      val supportedModes =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          display?.supportedModes
        } else {
          @Suppress("DEPRECATION")
          windowManager.defaultDisplay?.supportedModes
        }
      val bestMode = supportedModes?.maxByOrNull { it.refreshRate } ?: return
      window.attributes =
        window.attributes.apply {
          preferredDisplayModeId = bestMode.modeId
          preferredRefreshRate = bestMode.refreshRate
        }
    }
  }
}

@Composable
private fun VeloTubeRoot(viewModel: MainViewModel) {
  val accountState by viewModel.accountState.collectAsStateWithLifecycle()
  val preferences by viewModel.preferences.collectAsStateWithLifecycle()
  val homeState by viewModel.homeState.collectAsStateWithLifecycle()
  val subsState by viewModel.subsState.collectAsStateWithLifecycle()
  val musicState by viewModel.musicState.collectAsStateWithLifecycle()
  val searchState by viewModel.searchState.collectAsStateWithLifecycle()
  val playerState by viewModel.playerState.collectAsStateWithLifecycle()
  val downloads by viewModel.downloads.collectAsStateWithLifecycle()
  val watchLater by viewModel.watchLater.collectAsStateWithLifecycle()
  val watchLaterVideoIds by viewModel.watchLaterVideoIds.collectAsStateWithLifecycle()
  val notifications by viewModel.notifications.collectAsStateWithLifecycle()
  val unreadNotifications by viewModel.unreadNotificationsCount.collectAsStateWithLifecycle()
  val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
  val watchHistory by viewModel.watchHistory.collectAsStateWithLifecycle()
  val localSubscriptions by viewModel.localSubscriptions.collectAsStateWithLifecycle()
  val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val pagerState = rememberPagerState(initialPage = 0, pageCount = { MainTab.entries.size })

  // Hoisted scroll states preserve scroll offset cleanly at 120Hz
  val homeListState = rememberLazyListState()
  val subsListState = rememberLazyListState()
  val musicListState = rememberLazyListState()
  val profileListState = rememberLazyListState()

  var showSignInSheet by remember { mutableStateOf(false) }
  var showAccountSwitcherSheet by remember { mutableStateOf(false) }
  var showNotificationsSheet by remember { mutableStateOf(false) }
  var showSearchOverlay by remember { mutableStateOf(false) }
  var showSettingsOverlay by remember { mutableStateOf(false) }
  var pendingOptionsVideo by remember { mutableStateOf<VideoItem?>(null) }
  var pendingOptionsContextList by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
  var pendingDownloadVideo by remember { mutableStateOf<VideoItem?>(null) }
  var pendingImportReplace by remember { mutableStateOf(false) }

  val exportJsonLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
      uri?.let { viewModel.exportBackupToUri(it) }
    }

  val exportCsvLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
      uri?.let { viewModel.exportSubscriptionsCsvToUri(it) }
    }

  val importBackupLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      uri?.let { viewModel.importBackupFromUri(it, replaceExisting = pendingImportReplace) }
    }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (!granted) {
        viewModel.showStatus("Enable notification permission in system settings for alerts")
      }
    }

  LaunchedEffect(statusMessage) {
    statusMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatus()
    }
  }

  val onRequestVideoDownload =
    remember {
      { video: VideoItem -> pendingDownloadVideo = video }
    }

  val onOpenVideoOptions =
    remember {
      { video: VideoItem, contextList: List<VideoItem> ->
        pendingOptionsVideo = video
        pendingOptionsContextList = contextList
      }
    }

  val onOpenSignIn =
    remember(notificationPermissionLauncher) {
      {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        showSignInSheet = true
      }
    }
  val onOpenAccountSwitcher = remember { { showAccountSwitcherSheet = true } }
  val onOpenSearch = remember { { showSearchOverlay = true } }
  val onOpenSettings = remember { { showSettingsOverlay = true } }
  val onExportJson =
    remember(exportJsonLauncher) {
      { exportJsonLauncher.launch("velotube-backup.json") }
    }
  val onExportCsv =
    remember(exportCsvLauncher) {
      { exportCsvLauncher.launch("velotube-subscriptions.csv") }
    }
  val onImportBackup =
    remember(importBackupLauncher) {
      { replaceExisting: Boolean ->
        pendingImportReplace = replaceExisting
        importBackupLauncher.launch(
          arrayOf("application/json", "text/csv", "text/comma-separated-values", "text/plain", "*/*")
        )
      }
    }
  val onOpenNotifications =
    remember(notificationPermissionLauncher) {
      {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        showNotificationsSheet = true
      }
    }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isExpandedScreen = maxWidth >= 840.dp

    Scaffold(
      snackbarHost = { SnackbarHost(snackbarHostState) },
      containerColor = MaterialTheme.colorScheme.background,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      topBar = {
        if (!isExpandedScreen) {
          YouTubeTopBar(
            unreadNotifications = unreadNotifications,
            onOpenSearch = onOpenSearch,
            onOpenNotifications = onOpenNotifications,
            onOpenSettings = onOpenSettings,
            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
          )
        }
      },
      bottomBar = {
        if (!isExpandedScreen) {
          Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
            if (playerState.activeVideo != null && !playerState.isExpanded) {
              YouTubeMiniPlayerBar(
                playerState = playerState,
                onExpand = viewModel::expandPlayer,
                onTogglePlayPause = viewModel::togglePlayPause,
                onClose = viewModel::closePlayer,
              )
            }
            NavigationBar(
              containerColor = MaterialTheme.colorScheme.surface,
              tonalElevation = 0.dp,
            ) {
              MainTab.entries.forEachIndexed { index, tab ->
                val selected = pagerState.currentPage == index
                NavigationBarItem(
                  selected = selected,
                  onClick = { scope.launch { pagerState.scrollToPage(index) } },
                  icon = {
                    Icon(
                      imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                      contentDescription = tab.label,
                    )
                  },
                  label = {
                    Text(
                      text = tab.label,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  colors =
                    NavigationBarItemDefaults.colors(
                      selectedIconColor = MaterialTheme.colorScheme.onBackground,
                      selectedTextColor = MaterialTheme.colorScheme.onBackground,
                      indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                      unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                      unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                  modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                )
              }
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (isExpandedScreen) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
          ) {
            MainTab.entries.forEachIndexed { index, tab ->
              val selected = pagerState.currentPage == index
              NavigationRailItem(
                selected = selected,
                onClick = { scope.launch { pagerState.scrollToPage(index) } },
                icon = {
                  Icon(
                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                    contentDescription = tab.label,
                  )
                },
                label = { Text(tab.label) },
              )
            }
          }
        }

        Column(modifier = Modifier.weight(1f).fillMaxSize()) {
          if (isExpandedScreen) {
            YouTubeTopBar(
              unreadNotifications = unreadNotifications,
              onOpenSearch = onOpenSearch,
              onOpenNotifications = onOpenNotifications,
              onOpenSettings = onOpenSettings,
              modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
            )
          }

          Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            HorizontalPager(
              state = pagerState,
              userScrollEnabled = false,
              beyondViewportPageCount = 0,
              modifier = Modifier.fillMaxSize(),
            ) { page ->
              when (MainTab.entries[page]) {
                MainTab.Home ->
                  HomeScreen(
                    state = homeState,
                    onSelectCategory = viewModel::selectHomeCategory,
                    onRefresh = { viewModel.loadHomeFeed() },
                    onVideoClick = { viewModel.playVideo(it, homeState.videos) },
                    onMoreOptionsClick = { onOpenVideoOptions(it, homeState.videos) },
                    listState = homeListState,
                  )
                MainTab.Music ->
                  MusicScreen(
                    state = musicState,
                    onRefresh = viewModel::loadMusicFeed,
                    onPlayTrack = { viewModel.playVideo(it, musicState.videos) },
                    onDownloadFlac = viewModel::startFlacAudioDownload,
                    listState = musicListState,
                  )
                MainTab.Subscriptions ->
                  SubscriptionsScreen(
                    state = subsState,
                    onSelectChannel = viewModel::selectSubscriptionChannel,
                    onRefresh = viewModel::loadSubscriptionsFeed,
                    onVideoClick = { viewModel.playVideo(it, subsState.videos) },
                    onMoreOptionsClick = { onOpenVideoOptions(it, subsState.videos) },
                    onUnsubscribeChannel = { ch ->
                      viewModel.subscribeChannel(ch.channelId, ch.title, ch.avatarUrl)
                    },
                    onDiscoverHome = { scope.launch { pagerState.scrollToPage(MainTab.Home.ordinal) } },
                    listState = subsListState,
                  )
                MainTab.Profile ->
                  ProfileScreen(
                    accountState = accountState,
                    downloads = downloads,
                    watchLater = watchLater,
                    watchHistory = watchHistory,
                    preferences = preferences,
                    onOpenSignIn = onOpenSignIn,
                    onOpenAccountSwitcher = onOpenAccountSwitcher,
                    onOpenSettings = onOpenSettings,
                    onClearHistory = viewModel::clearWatchHistory,
                    onRemoveWatchLater = viewModel::removeFromWatchLater,
                    onClearWatchLater = viewModel::clearWatchLater,
                    onPlayDownloaded = viewModel::playDownloadedMedia,
                    onPlayVideo = { viewModel.playVideo(it) },
                    onDownloadVideoClick = onRequestVideoDownload,
                    onMoreOptionsClick = { onOpenVideoOptions(it, emptyList()) },
                    onCancelDownload = viewModel::cancelDownload,
                    onDeleteDownload = viewModel::deleteDownload,
                    onStartDirectUrlDownload = viewModel::startDirectUrlDownload,
                    listState = profileListState,
                  )
              }
            }

            if (isExpandedScreen && playerState.activeVideo != null && !playerState.isExpanded) {
              YouTubeMiniPlayerBar(
                playerState = playerState,
                onExpand = viewModel::expandPlayer,
                onTogglePlayPause = viewModel::togglePlayPause,
                onClose = viewModel::closePlayer,
                modifier = Modifier.align(Alignment.BottomCenter),
              )
            }
          }
        }
      }
    }

    // Search overlay
    AnimatedVisibility(
      visible = showSearchOverlay,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      SearchScreen(
        state = searchState,
        recentSearches = recentSearches,
        onQueryChange = viewModel::updateSearchQuery,
        onSearchSubmit = viewModel::executeSearch,
        onSelectFilter = viewModel::selectSearchFilter,
        onRemoveHistory = viewModel::removeSearchHistory,
        onVideoClick = {
          showSearchOverlay = false
          viewModel.playVideo(it, searchState.results)
        },
        onMoreOptionsClick = { onOpenVideoOptions(it, searchState.results) },
        onBack = { showSearchOverlay = false },
        modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
      )
    }

    // Settings overlay (includes Backup, Import & Export)
    AnimatedVisibility(
      visible = showSettingsOverlay,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      SettingsScreen(
        preferences = preferences,
        accountState = accountState,
        subscriptionsCount = localSubscriptions.size,
        watchHistoryCount = watchHistory.size,
        onSetDarkTheme = viewModel::setDarkThemeEnabled,
        onSetAutoplayNext = viewModel::setAutoplayNext,
        onSetDoubleTapSeek = viewModel::setDoubleTapSeekSeconds,
        onSetDefaultQuality = viewModel::setDefaultVideoQuality,
        onSetWifiOnlyDownloads = viewModel::setWifiOnlyDownloads,
        onSetNotificationsEnabled = { enabled ->
          if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
          }
          viewModel.setNewVideoNotificationsEnabled(enabled)
        },
        onCheckNewVideosNow = viewModel::triggerNotificationCheck,
        onExportJson = onExportJson,
        onExportCsv = onExportCsv,
        onImportBackup = onImportBackup,
        onOpenAccountSheet = onOpenAccountSwitcher,
        onBack = { showSettingsOverlay = false },
      )
    }

    // Full Watch Player Overlay
    AnimatedVisibility(
      visible = playerState.activeVideo != null && playerState.isExpanded,
      enter = slideInVertically { it / 3 } + fadeIn(),
      exit = slideOutVertically { it / 3 } + fadeOut(),
    ) {
      YouTubeWatchOverlay(
        playerState = playerState,
        playbackProgressFlow = viewModel.playbackProgress,
        accountState = accountState,
        exoPlayer = viewModel.exoPlayer,
        doubleTapSeekSeconds = preferences.doubleTapSeekSeconds,
        onCollapse = viewModel::collapsePlayer,
        onToggleFullscreen = viewModel::toggleFullscreen,
        onTogglePlayPause = viewModel::togglePlayPause,
        onSeekTo = viewModel::seekTo,
        onSeekBySeconds = viewModel::seekBySeconds,
        onSetSpeed = viewModel::setPlaybackSpeed,
        onSetQuality = viewModel::setPlayerQuality,
        onRetryStream = viewModel::retryActiveStream,
        onToggleCaptions = viewModel::toggleCaptions,
        watchLaterVideoIds = watchLaterVideoIds,
        onLike = viewModel::toggleLike,
        onDislike = viewModel::toggleDislike,
        onSubscribe = viewModel::subscribeChannel,
        onToggleWatchLater = viewModel::toggleWatchLater,
        onDownloadClick = onRequestVideoDownload,
        onDownloadFlacClick = viewModel::startFlacAudioDownload,
        onMoreOptionsClick = { onOpenVideoOptions(it, playerState.upNextQueue) },
        onSortComments = viewModel::loadComments,
        onPostComment = viewModel::postComment,
        onSelectUpNext = { viewModel.playVideo(it, playerState.upNextQueue) },
      )
    }
  }

  if (showSignInSheet) {
    NewTubeSignInSheet(
      presenter = viewModel.signInPresenter,
      onDismiss = { showSignInSheet = false },
      onShowToast = viewModel::showStatus,
    )
  }

  if (showAccountSwitcherSheet) {
    AccountSwitcherSheet(
      accountState = accountState,
      onAddAccount = onOpenSignIn,
      onSwitchAccount = viewModel::switchAccount,
      onRemoveAccount = viewModel::removeAccount,
      onUseGuestMode = viewModel::enterGuestMode,
      onSignOutAll = viewModel::signOutAllAccounts,
      onDismiss = { showAccountSwitcherSheet = false },
    )
  }

  if (showNotificationsSheet) {
    NotificationsSheet(
      notifications = notifications,
      onMarkAllRead = viewModel::markNotificationsRead,
      onClearAll = viewModel::clearNotifications,
      onSelectVideo = { viewModel.playVideo(it) },
      onDismiss = { showNotificationsSheet = false },
    )
  }

  // Hoisted YouTube-style 3-dot Video Options Sheet
  pendingOptionsVideo?.let { video ->
    VideoOptionsBottomSheet(
      video = video,
      isSubscribed = video.channelId in playerState.subscribedChannelIds,
      isInWatchLater = video.id in watchLaterVideoIds,
      onWatchVideo = {
        showSearchOverlay = false
        viewModel.playVideo(video, pendingOptionsContextList)
      },
      onToggleWatchLater = { viewModel.toggleWatchLater(video) },
      onDownloadVideo = { pendingDownloadVideo = video },
      onDownloadFlacAudio = { viewModel.startFlacAudioDownload(video) },
      onToggleSubscribe = {
        viewModel.subscribeChannel(
          channelId = video.channelId,
          channelTitle = video.channelTitle,
          avatarUrl = video.channelAvatarUrl,
        )
      },
      onDismiss = { pendingOptionsVideo = null },
    )
  }

  // Quality Picker Sheet (always shown when pressing Download)
  pendingDownloadVideo?.let { video ->
    DownloadQualitySheet(
      video = video,
      preferences = preferences,
      onProbeOptions = viewModel::probeDownloadOptions,
      onDownloadVideo = { quality, saveAsDefault ->
        viewModel.startVideoDownload(video, quality, saveAsDefault)
      },
      onDownloadFlacAudio = { viewModel.startFlacAudioDownload(video) },
      onDismiss = { pendingDownloadVideo = null },
    )
  }
}
