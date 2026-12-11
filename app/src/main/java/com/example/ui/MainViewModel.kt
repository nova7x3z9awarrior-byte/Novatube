package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.example.VeloTubeApp
import com.example.auth.model.AccountManagerState
import com.example.auth.presenter.YTSignInPresenter
import com.example.data.api.CommentItem
import com.example.data.api.FeedLoadResult
import com.example.data.api.SubscriptionChannel
import com.example.data.api.VideoItem
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.LocalSubscriptionEntity
import com.example.data.local.NotificationEntity
import com.example.data.local.SearchHistoryEntity
import com.example.data.local.WatchHistoryEntity
import com.example.data.local.WatchLaterEntity
import com.example.data.newpipe.DownloadQualityOption
import com.example.data.newpipe.PlayableStreamSource
import com.example.data.preferences.UserPreferences
import com.example.data.preferences.VideoQuality
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Immutable
data class PlaybackProgress(
  val currentPositionMs: Long = 0L,
  val durationMs: Long = 0L,
)

@Immutable
data class PlayerUiState(
  val activeVideo: VideoItem? = null,
  val resolvedStreamUrl: String? = null,
  val isLocalOfflineFile: Boolean = false,
  val isStreamLoading: Boolean = false,
  val streamErrorMessage: String? = null,
  val activeQualityLabel: String = "Auto",
  val availableQualities: List<VideoQuality> = VideoQuality.entries,
  val isExpanded: Boolean = false,
  val isFullscreen: Boolean = false,
  val isPlaying: Boolean = false,
  val playbackSpeed: Float = 1.0f,
  val selectedQuality: VideoQuality = VideoQuality.Q720P,
  val captionsEnabled: Boolean = false,
  val comments: List<CommentItem> = emptyList(),
  val commentsSortOrder: String = "relevance",
  val isCommentsLoading: Boolean = false,
  val commentsMessage: String? = null,
  val likedVideoIds: Set<String> = emptySet(),
  val dislikedVideoIds: Set<String> = emptySet(),
  val subscribedChannelIds: Set<String> = emptySet(),
  val upNextQueue: List<VideoItem> = emptyList(),
)

@Immutable
data class FeedUiState(
  val videos: List<VideoItem> = emptyList(),
  val selectedCategory: String = "All",
  val isLoading: Boolean = false,
  val configMessage: String? = null,
  val errorMessage: String? = null,
)

@Immutable
data class SubscriptionsUiState(
  val channels: List<SubscriptionChannel> = emptyList(),
  val videos: List<VideoItem> = emptyList(),
  val selectedChannelId: String? = null,
  val isLoading: Boolean = false,
  val configMessage: String? = null,
  val errorMessage: String? = null,
)

@Immutable
data class SearchUiState(
  val query: String = "",
  val filter: String = "All",
  val results: List<VideoItem> = emptyList(),
  val isSearching: Boolean = false,
  val configMessage: String? = null,
  val errorMessage: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val container = (application as VeloTubeApp).container
  val accountManager = container.accountManager
  val signInPresenter: YTSignInPresenter = container.createSignInPresenter()

  private val youTubeRepository = container.youTubeRepository
  private val downloadManager = container.downloadManager
  private val preferencesRepository = container.preferencesRepository
  private val database = container.database
  private val backupManager = container.backupManager

  val accountState: StateFlow<AccountManagerState> = accountManager.state

  val preferences: StateFlow<UserPreferences> =
    preferencesRepository.preferencesFlow.stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(5000),
      UserPreferences(),
    )

  val downloads: StateFlow<List<DownloadedMediaEntity>> =
    database
      .downloadedMediaDao()
      .observeAll()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val watchLater: StateFlow<List<WatchLaterEntity>> =
    database
      .watchLaterDao()
      .observeAll()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val watchLaterVideoIds: StateFlow<Set<String>> =
    watchLater
      .map { list -> list.mapTo(HashSet()) { it.videoId } }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

  val notifications: StateFlow<List<NotificationEntity>> =
    database
      .notificationDao()
      .observeAll()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val unreadNotificationsCount: StateFlow<Int> =
    database
      .notificationDao()
      .observeUnreadCount()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

  val recentSearches: StateFlow<List<SearchHistoryEntity>> =
    database
      .searchHistoryDao()
      .observeRecent()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val watchHistory: StateFlow<List<WatchHistoryEntity>> =
    database
      .watchHistoryDao()
      .observeAll()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val localSubscriptions: StateFlow<List<LocalSubscriptionEntity>> =
    database
      .localSubscriptionDao()
      .observeAll()
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  private val _homeState = MutableStateFlow(FeedUiState(isLoading = true))
  val homeState: StateFlow<FeedUiState> = _homeState.asStateFlow()

  private val _subsState = MutableStateFlow(SubscriptionsUiState())
  val subsState: StateFlow<SubscriptionsUiState> = _subsState.asStateFlow()

  private val _musicState = MutableStateFlow(FeedUiState())
  val musicState: StateFlow<FeedUiState> = _musicState.asStateFlow()

  private val _searchState = MutableStateFlow(SearchUiState())
  val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

  private val _playerState = MutableStateFlow(PlayerUiState())
  val playerState: StateFlow<PlayerUiState> = _playerState.asStateFlow()

  // Isolated playback progress flow so 4x/sec ticks never recompose home/feed lists
  private val _playbackProgress = MutableStateFlow(PlaybackProgress())
  val playbackProgress: StateFlow<PlaybackProgress> = _playbackProgress.asStateFlow()

  private val _statusMessage = MutableStateFlow<String?>(null)
  val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

  private var watchExtractionJob: Job? = null
  private var homeFeedJob: Job? = null
  private var subsFeedJob: Job? = null
  private var musicFeedJob: Job? = null
  private var searchJob: Job? = null

  @OptIn(UnstableApi::class)
  private val httpDataSourceFactory =
    DefaultHttpDataSource.Factory()
      .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0")
      .setAllowCrossProtocolRedirects(true)
      .setConnectTimeoutMs(12_000)
      .setReadTimeoutMs(18_000)

  @OptIn(UnstableApi::class)
  private val defaultDataSourceFactory = DefaultDataSource.Factory(application, httpDataSourceFactory)

  @OptIn(UnstableApi::class)
  val exoPlayer: ExoPlayer =
    ExoPlayer.Builder(application)
      .setLoadControl(
        DefaultLoadControl.Builder()
          .setBufferDurationsMs(15_000, 50_000, 500, 1_500)
          .setPrioritizeTimeOverSizeThresholds(true)
          .build()
      )
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(C.USAGE_MEDIA)
          .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
          .build(),
        true,
      )
      .setHandleAudioBecomingNoisy(true)
      .build()
      .apply {
        addListener(
          object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
              _playerState.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
              if (playbackState == Player.STATE_READY) {
                _playbackProgress.update { it.copy(durationMs = duration.coerceAtLeast(0L)) }
              } else if (playbackState == Player.STATE_ENDED && preferences.value.autoplayNext) {
                val next = _playerState.value.upNextQueue.firstOrNull()
                if (next != null) {
                  playVideo(next, _playerState.value.upNextQueue.drop(1))
                }
              }
            }
          }
        )
      }

  init {
    viewModelScope.launch {
      accountManager.restoreOnStartup()
      loadAllInitialFeeds()
    }

    viewModelScope.launch {
      localSubscriptions.collectLatest { subs ->
        val localIds = subs.mapTo(HashSet()) { it.channelId }
        _playerState.update { state ->
          val cloudIds =
            _subsState.value.channels
              .filter { !it.subscriptionId.startsWith("local_") }
              .map { it.channelId }
          state.copy(subscribedChannelIds = localIds + cloudIds)
        }
      }
    }

    viewModelScope.launch {
      accountManager.events.collect {
        loadHomeFeed(_homeState.value.selectedCategory)
        loadSubscriptionsFeed()
        loadMusicFeed()
      }
    }

    viewModelScope.launch {
      while (isActive) {
        val st = _playerState.value
        if (st.isExpanded && st.resolvedStreamUrl != null && exoPlayer.isPlaying) {
          val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
          val dur = exoPlayer.duration.coerceAtLeast(0L)
          val prev = _playbackProgress.value
          if (pos != prev.currentPositionMs || dur != prev.durationMs) {
            _playbackProgress.value = PlaybackProgress(currentPositionMs = pos, durationMs = dur)
          }
        }
        delay(250L)
      }
    }
  }

  private fun loadAllInitialFeeds() {
    loadHomeFeed("All")
    loadSubscriptionsFeed()
    loadMusicFeed()
  }

  // --- Multi-Account actions ---
  fun switchAccount(accountId: String) {
    viewModelScope.launch {
      if (accountManager.switchAccount(accountId)) {
        showStatus("Switched active Google account")
      }
    }
  }

  fun removeAccount(accountId: String) {
    viewModelScope.launch {
      accountManager.removeAccount(accountId)
      showStatus("Account removed")
    }
  }

  fun enterGuestMode() {
    viewModelScope.launch {
      accountManager.enterGuestMode()
      showStatus("Switched to Guest Mode (local profile)")
    }
  }

  fun signOutAllAccounts() {
    viewModelScope.launch {
      accountManager.signOutAll()
      showStatus("Signed out of all Google accounts")
    }
  }

  // --- Feed actions ---
  fun selectHomeCategory(category: String) {
    _homeState.update { it.copy(selectedCategory = category) }
    loadHomeFeed(category)
  }

  fun loadHomeFeed(category: String = _homeState.value.selectedCategory) {
    homeFeedJob?.cancel()
    homeFeedJob =
      viewModelScope.launch {
        _homeState.update { it.copy(isLoading = true, errorMessage = null, configMessage = null) }
        when (val res = youTubeRepository.loadHomeFeed(category)) {
          is FeedLoadResult.Success ->
            _homeState.update { it.copy(videos = res.data, isLoading = false) }
          is FeedLoadResult.RequiresConfiguration ->
            _homeState.update { it.copy(isLoading = false, configMessage = res.message) }
          is FeedLoadResult.Error ->
            _homeState.update { it.copy(isLoading = false, errorMessage = res.message) }
        }
      }
  }

  fun loadSubscriptionsFeed() {
    subsFeedJob?.cancel()
    subsFeedJob =
      viewModelScope.launch {
        _subsState.update { it.copy(isLoading = true, errorMessage = null, configMessage = null) }
        when (val res = youTubeRepository.loadSubscriptionsFeed()) {
          is FeedLoadResult.Success -> {
            val (channels, videos) = res.data
            val localIds = localSubscriptions.value.mapTo(HashSet()) { it.channelId }
            val allSubIds = channels.mapTo(localIds) { it.channelId }
            _subsState.update {
              it.copy(channels = channels, videos = videos, isLoading = false)
            }
            _playerState.update { it.copy(subscribedChannelIds = allSubIds) }
            if (videos.isNotEmpty() && preferences.value.newVideoNotificationsEnabled) {
              val latest = videos.first()
              database.notificationDao().insertAllIgnore(
                videos.take(4).map { v ->
                  NotificationEntity(
                    id = "sub_${v.id}",
                    videoId = v.id,
                    channelName = v.channelTitle,
                    channelAvatarUrl = v.channelAvatarUrl,
                    title = v.title,
                    thumbnailUrl = v.thumbnailUrl,
                    type = "NEW_VIDEO",
                  )
                }
              )
              container.notificationHelper.showNewVideoNotification(
                latest.channelTitle,
                latest.title,
                latest.id,
              )
            }
          }
          is FeedLoadResult.RequiresConfiguration ->
            _subsState.update { it.copy(isLoading = false, configMessage = res.message) }
          is FeedLoadResult.Error ->
            _subsState.update { it.copy(isLoading = false, errorMessage = res.message) }
        }
      }
  }

  fun selectSubscriptionChannel(channelId: String?) {
    _subsState.update { it.copy(selectedChannelId = channelId) }
  }

  fun loadMusicFeed() {
    musicFeedJob?.cancel()
    musicFeedJob =
      viewModelScope.launch {
        _musicState.update { it.copy(isLoading = true, errorMessage = null, configMessage = null) }
        when (val res = youTubeRepository.loadMusicFeed()) {
          is FeedLoadResult.Success ->
            _musicState.update { it.copy(videos = res.data, isLoading = false) }
          is FeedLoadResult.RequiresConfiguration ->
            _musicState.update { it.copy(isLoading = false, configMessage = res.message) }
          is FeedLoadResult.Error ->
            _musicState.update { it.copy(isLoading = false, errorMessage = res.message) }
        }
      }
  }

  // --- Search actions ---
  fun updateSearchQuery(q: String) {
    _searchState.update { it.copy(query = q) }
  }

  fun selectSearchFilter(filter: String) {
    _searchState.update { it.copy(filter = filter) }
    val q = _searchState.value.query.trim()
    if (q.isNotEmpty()) executeSearch(q)
  }

  fun executeSearch(query: String = _searchState.value.query) {
    val clean = query.trim()
    if (clean.isEmpty()) return
    searchJob?.cancel()
    _searchState.update {
      it.copy(query = clean, isSearching = true, errorMessage = null, configMessage = null)
    }
    searchJob =
      viewModelScope.launch {
        database.searchHistoryDao().upsert(SearchHistoryEntity(query = clean))
        when (val res = youTubeRepository.searchVideos(clean, _searchState.value.filter)) {
          is FeedLoadResult.Success ->
            _searchState.update { it.copy(results = res.data, isSearching = false) }
          is FeedLoadResult.RequiresConfiguration ->
            _searchState.update { it.copy(isSearching = false, configMessage = res.message) }
          is FeedLoadResult.Error ->
            _searchState.update { it.copy(isSearching = false, errorMessage = res.message) }
        }
      }
  }

  fun removeSearchHistory(query: String) {
    viewModelScope.launch { database.searchHistoryDao().delete(query) }
  }

  // --- Watch Later Actions ---
  fun toggleWatchLater(video: VideoItem) {
    if (video.id.isBlank()) return
    viewModelScope.launch {
      val exists = video.id in watchLaterVideoIds.value
      if (exists) {
        database.watchLaterDao().deleteById(video.id)
        showStatus("Removed from Watch Later")
      } else {
        database.watchLaterDao().upsert(
          WatchLaterEntity(
            videoId = video.id,
            title = video.title,
            channelId = video.channelId,
            channelTitle = video.channelTitle,
            channelAvatarUrl = video.channelAvatarUrl,
            thumbnailUrl = video.thumbnailUrl,
            durationText = video.durationText,
            durationSeconds = video.durationSeconds,
            viewCountText = video.viewCountText,
            publishedAtText = video.publishedAtText,
          )
        )
        showStatus("Saved to Watch Later")
      }
    }
  }

  fun removeFromWatchLater(videoId: String) {
    viewModelScope.launch {
      database.watchLaterDao().deleteById(videoId)
      showStatus("Removed from Watch Later")
    }
  }

  fun clearWatchLater() {
    viewModelScope.launch {
      database.watchLaterDao().clearAll()
      showStatus("Watch Later cleared")
    }
  }

  // --- Native ExoPlayer Stream Playback Actions ---
  @OptIn(UnstableApi::class)
  private fun prepareExoPlayerFromSource(player: ExoPlayer, source: PlayableStreamSource, resumePositionMs: Long = 0L) {
    val mediaSource =
      when {
        source.isHls ->
          HlsMediaSource.Factory(defaultDataSourceFactory)
            .createMediaSource(MediaItem.fromUri(Uri.parse(source.videoUrl)))
        !source.audioUrl.isNullOrBlank() -> {
          val videoSrc =
            ProgressiveMediaSource.Factory(defaultDataSourceFactory)
              .createMediaSource(MediaItem.fromUri(Uri.parse(source.videoUrl)))
          val audioSrc =
            ProgressiveMediaSource.Factory(defaultDataSourceFactory)
              .createMediaSource(MediaItem.fromUri(Uri.parse(source.audioUrl)))
          MergingMediaSource(true, true, videoSrc, audioSrc)
        }
        else ->
          ProgressiveMediaSource.Factory(defaultDataSourceFactory)
            .createMediaSource(MediaItem.fromUri(Uri.parse(source.videoUrl)))
      }

    player.setMediaSource(mediaSource)
    if (resumePositionMs > 0L) {
      player.seekTo(resumePositionMs)
    }
    player.prepare()
    player.playWhenReady = true
  }

  fun playVideo(video: VideoItem, upNext: List<VideoItem> = _homeState.value.videos) {
    watchExtractionJob?.cancel()
    val localUri = video.streamUrl

    _playbackProgress.value = PlaybackProgress()

    if (!localUri.isNullOrBlank()) {
      exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(localUri)))
      exoPlayer.prepare()
      exoPlayer.playWhenReady = true
      _playerState.update {
        it.copy(
          activeVideo = video,
          resolvedStreamUrl = localUri,
          isLocalOfflineFile = true,
          isStreamLoading = false,
          streamErrorMessage = null,
          activeQualityLabel = "Offline",
          isExpanded = true,
          isFullscreen = false,
          isPlaying = true,
          upNextQueue = upNext.filter { item -> item.id != video.id }.take(12),
        )
      }
    } else {
      exoPlayer.stop()
      exoPlayer.clearMediaItems()
      val quality = _playerState.value.selectedQuality
      _playerState.update {
        it.copy(
          activeVideo = video,
          resolvedStreamUrl = null,
          isLocalOfflineFile = false,
          isStreamLoading = true,
          streamErrorMessage = null,
          isExpanded = true,
          isFullscreen = false,
          isPlaying = false,
          upNextQueue = upNext.filter { item -> item.id != video.id }.take(12),
        )
      }
      extractAndPlayStream(video, quality, resumeMs = 0L)
    }

    viewModelScope.launch {
      database.watchHistoryDao().upsert(
        WatchHistoryEntity(
          videoId = video.id,
          title = video.title,
          channelName = video.channelTitle,
          thumbnailUrl = video.thumbnailUrl,
          durationText = video.durationText,
          positionMillis = 0L,
        )
      )
      if (_playerState.value.upNextQueue.size < 4 && video.streamUrl.isNullOrBlank()) {
        val related = youTubeRepository.loadRelatedVideos(video.id)
        if (related.isNotEmpty()) {
          _playerState.update { st ->
            if (st.activeVideo?.id == video.id) {
              val merged =
                (st.upNextQueue + related).distinctBy { it.id }.filter { it.id != video.id }.take(12)
              st.copy(upNextQueue = merged)
            } else st
          }
        }
      }
      loadComments(video.id)
    }
  }

  private fun extractAndPlayStream(video: VideoItem, quality: VideoQuality, resumeMs: Long) {
    watchExtractionJob?.cancel()
    watchExtractionJob =
      viewModelScope.launch {
        val result =
          youTubeRepository.resolvePlayableStreams(
            videoId = video.id,
            preferredQuality = quality,
            audioOnly = false,
          )
        if (_playerState.value.activeVideo?.id != video.id) return@launch

        result
          .onSuccess { source ->
            prepareExoPlayerFromSource(exoPlayer, source, resumeMs)
            _playerState.update { st ->
              val updatedVideo =
                st.activeVideo?.let { active ->
                  active.copy(
                    title = source.resolvedTitle ?: active.title,
                    description = source.resolvedDescription ?: active.description,
                    channelId = source.resolvedChannelId ?: active.channelId,
                    channelTitle = source.resolvedChannelName ?: active.channelTitle,
                    channelAvatarUrl = source.resolvedChannelAvatar ?: active.channelAvatarUrl,
                  )
                }
              val nextQueue =
                if (st.upNextQueue.isEmpty() && source.relatedVideos.isNotEmpty()) {
                  source.relatedVideos.filter { it.id != video.id }.take(12)
                } else {
                  st.upNextQueue
                }
              st.copy(
                activeVideo = updatedVideo,
                resolvedStreamUrl = source.videoUrl,
                isStreamLoading = false,
                streamErrorMessage = null,
                activeQualityLabel = source.selectedQualityLabel,
                availableQualities = source.availableQualities,
                upNextQueue = nextQueue,
              )
            }
          }
          .onFailure { err ->
            _playerState.update {
              it.copy(
                isStreamLoading = false,
                streamErrorMessage = err.localizedMessage ?: "Unable to extract stream for playback",
              )
            }
          }
      }
  }

  fun retryActiveStream() {
    val active = _playerState.value.activeVideo ?: return
    if (_playerState.value.isLocalOfflineFile) return
    _playerState.update { it.copy(isStreamLoading = true, streamErrorMessage = null) }
    extractAndPlayStream(active, _playerState.value.selectedQuality, _playbackProgress.value.currentPositionMs)
  }

  fun playDownloadedMedia(item: DownloadedMediaEntity) {
    if (item.mediaUri.isBlank()) {
      showStatus("This item has no local media file yet.")
      return
    }
    val video =
      VideoItem(
        id = item.videoId,
        title = item.title,
        channelId = "local",
        channelTitle = item.channelName,
        channelAvatarUrl = "",
        thumbnailUrl = item.thumbnailUrl,
        durationText = item.durationText,
        durationSeconds = 0,
        viewCountText = "Offline • ${item.formatLabel}",
        publishedAtText = "Saved in File Manager",
        description = "Location: ${item.relativeFolder}/${item.fileName}",
        likeCountText = "",
        commentCountText = "",
        isShort = false,
        isMusic = item.isAudioOnly,
        streamUrl = item.mediaUri,
      )
    playVideo(video, emptyList())
  }

  fun collapsePlayer() {
    _playerState.update { it.copy(isExpanded = false, isFullscreen = false) }
  }

  fun expandPlayer() {
    _playerState.update { it.copy(isExpanded = true) }
  }

  fun toggleFullscreen() {
    _playerState.update { it.copy(isFullscreen = !it.isFullscreen) }
  }

  fun closePlayer() {
    watchExtractionJob?.cancel()
    exoPlayer.stop()
    exoPlayer.clearMediaItems()
    _playbackProgress.value = PlaybackProgress()
    _playerState.update {
      it.copy(
        activeVideo = null,
        resolvedStreamUrl = null,
        isLocalOfflineFile = false,
        isStreamLoading = false,
        streamErrorMessage = null,
        isExpanded = false,
        isFullscreen = false,
      )
    }
  }

  fun togglePlayPause() {
    if (_playerState.value.resolvedStreamUrl != null) {
      if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    } else {
      _playerState.update { it.copy(isPlaying = !it.isPlaying) }
    }
  }

  fun seekTo(positionMs: Long) {
    val clamped = positionMs.coerceAtLeast(0L)
    if (_playerState.value.resolvedStreamUrl != null) {
      exoPlayer.seekTo(clamped)
    }
    _playbackProgress.update { it.copy(currentPositionMs = clamped) }
  }

  fun seekBySeconds(deltaSeconds: Int) {
    if (_playerState.value.resolvedStreamUrl != null) {
      val target = (exoPlayer.currentPosition + deltaSeconds * 1000L).coerceAtLeast(0L)
      exoPlayer.seekTo(target)
      _playbackProgress.update { it.copy(currentPositionMs = target) }
    }
  }

  fun setPlaybackSpeed(speed: Float) {
    exoPlayer.setPlaybackSpeed(speed)
    _playerState.update { it.copy(playbackSpeed = speed) }
  }

  fun setPlayerQuality(quality: VideoQuality) {
    val active = _playerState.value.activeVideo
    val isOffline = _playerState.value.isLocalOfflineFile
    _playerState.update { it.copy(selectedQuality = quality) }
    if (active != null && !isOffline) {
      val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
      _playerState.update { it.copy(isStreamLoading = true, streamErrorMessage = null) }
      extractAndPlayStream(active, quality, pos)
    }
  }

  fun toggleCaptions() {
    _playerState.update { it.copy(captionsEnabled = !it.captionsEnabled) }
  }

  // --- Comments & Social ---
  fun loadComments(videoId: String, order: String = _playerState.value.commentsSortOrder) {
    viewModelScope.launch {
      _playerState.update {
        it.copy(isCommentsLoading = true, commentsSortOrder = order, commentsMessage = null)
      }
      when (val res = youTubeRepository.loadComments(videoId, order)) {
        is FeedLoadResult.Success ->
          _playerState.update { it.copy(comments = res.data, isCommentsLoading = false) }
        is FeedLoadResult.RequiresConfiguration ->
          _playerState.update { it.copy(isCommentsLoading = false, commentsMessage = res.message) }
        is FeedLoadResult.Error ->
          _playerState.update { it.copy(isCommentsLoading = false, commentsMessage = res.message) }
      }
    }
  }

  fun postComment(videoId: String, text: String) {
    val clean = text.trim()
    if (clean.isEmpty()) return
    viewModelScope.launch {
      youTubeRepository
        .postComment(videoId, clean)
        .onSuccess { posted ->
          _playerState.update { it.copy(comments = listOf(posted) + it.comments) }
          showStatus("Comment posted")
        }
        .onFailure { err -> showStatus(err.message ?: "Unable to post comment") }
    }
  }

  fun toggleLike(videoId: String) {
    val currentlyLiked = videoId in _playerState.value.likedVideoIds
    val nextRating = if (currentlyLiked) "none" else "like"
    _playerState.update { state ->
      val liked =
        if (currentlyLiked) state.likedVideoIds - videoId
        else state.likedVideoIds + videoId
      state.copy(likedVideoIds = liked, dislikedVideoIds = state.dislikedVideoIds - videoId)
    }
    viewModelScope.launch {
      youTubeRepository.rateVideo(videoId, nextRating)
    }
  }

  fun toggleDislike(videoId: String) {
    val currentlyDisliked = videoId in _playerState.value.dislikedVideoIds
    val nextRating = if (currentlyDisliked) "none" else "dislike"
    _playerState.update { state ->
      val disliked =
        if (currentlyDisliked) state.dislikedVideoIds - videoId
        else state.dislikedVideoIds + videoId
      state.copy(dislikedVideoIds = disliked, likedVideoIds = state.likedVideoIds - videoId)
    }
    viewModelScope.launch {
      youTubeRepository.rateVideo(videoId, nextRating)
    }
  }

  fun subscribeChannel(
    channelId: String,
    channelTitle: String = "",
    avatarUrl: String = "",
  ) {
    viewModelScope.launch {
      youTubeRepository
        .toggleSubscribeChannel(channelId, channelTitle, avatarUrl)
        .onSuccess { subscribedNow ->
          _playerState.update { state ->
            val nextSet =
              if (subscribedNow) state.subscribedChannelIds + channelId
              else state.subscribedChannelIds - channelId
            state.copy(subscribedChannelIds = nextSet)
          }
          val label = channelTitle.ifBlank { "channel" }
          showStatus(if (subscribedNow) "Subscribed to $label" else "Unsubscribed from $label")
          loadSubscriptionsFeed()
        }
        .onFailure { err -> showStatus(err.message ?: "Unable to update subscription") }
    }
  }

  fun clearWatchHistory() {
    viewModelScope.launch {
      database.watchHistoryDao().clearAll()
      showStatus("Watch history cleared")
    }
  }

  fun exportBackupToUri(uri: Uri) {
    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
      runCatching {
        val (jsonText, summary) = backupManager.exportJson()
        val app = getApplication<Application>()
        app.contentResolver.openOutputStream(uri)?.use { out ->
          out.write(jsonText.toByteArray(Charsets.UTF_8))
          out.flush()
        } ?: error("Unable to open output file")
        summary
      }.onSuccess { summary ->
        showStatus(
          "Exported ${summary.importedSubscriptions} subscriptions & ${summary.importedWatchHistory} history items (JSON)"
        )
      }.onFailure { err ->
        showStatus("Export failed: ${err.localizedMessage ?: "File error"}")
      }
    }
  }

  fun exportSubscriptionsCsvToUri(uri: Uri) {
    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
      runCatching {
        val (csvText, summary) = backupManager.exportSubscriptionsCsv()
        val app = getApplication<Application>()
        app.contentResolver.openOutputStream(uri)?.use { out ->
          out.write(csvText.toByteArray(Charsets.UTF_8))
          out.flush()
        } ?: error("Unable to open output file")
        summary
      }.onSuccess { summary ->
        showStatus("Exported ${summary.importedSubscriptions} subscriptions (CSV)")
      }.onFailure { err ->
        showStatus("CSV export failed: ${err.localizedMessage ?: "File error"}")
      }
    }
  }

  fun importBackupFromUri(uri: Uri, replaceExisting: Boolean = false) {
    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
      val readResult = runCatching {
        val app = getApplication<Application>()
        app.contentResolver.openInputStream(uri)?.use { input ->
          input.bufferedReader(Charsets.UTF_8).readText()
        } ?: error("Unable to read selected file")
      }
      val rawContent =
        readResult.getOrElse { err ->
          showStatus("Import failed: ${err.localizedMessage ?: "File read error"}")
          return@launch
        }
      backupManager
        .importAutoDetect(rawContent, replaceExisting)
        .onSuccess { summary ->
          showStatus(
            "Imported (${summary.detectedFormat}): ${summary.importedSubscriptions} subs & ${summary.importedWatchHistory} history"
          )
          loadSubscriptionsFeed()
          loadHomeFeed(_homeState.value.selectedCategory)
        }
        .onFailure { err ->
          showStatus("Invalid backup/Takeout file: ${err.localizedMessage ?: "Parse error"}")
        }
    }
  }

  // --- Downloads ---
  suspend fun probeDownloadOptions(videoId: String): List<DownloadQualityOption> =
    youTubeRepository.probeDownloadOptions(videoId)

  fun startVideoDownload(video: VideoItem, quality: VideoQuality, setAsDefault: Boolean) {
    viewModelScope.launch {
      if (setAsDefault) {
        preferencesRepository.setDefaultVideoQuality(quality)
      }
      downloadManager.enqueueVideoDownload(video, quality)
      showStatus("Downloading ${quality.badge} to Downloads/VeloTube...")
    }
  }

  fun startFlacAudioDownload(video: VideoItem) {
    downloadManager.enqueueFlacAudioDownload(video)
    showStatus("Downloading FLAC Lossless audio to Downloads/VeloTube/Music...")
  }

  fun startDirectUrlDownload(
    title: String,
    url: String,
    quality: VideoQuality,
    asFlacAudio: Boolean,
  ) {
    if (url.isBlank()) {
      showStatus("Enter a valid stream URL")
      return
    }
    downloadManager.enqueueDirectMediaDownload(title, url.trim(), quality, asFlacAudio)
    showStatus(
      if (asFlacAudio) "Downloading FLAC audio to File Manager..."
      else "Downloading ${quality.badge} video to File Manager..."
    )
  }

  fun cancelDownload(id: String) = downloadManager.cancelDownload(id)
  fun deleteDownload(id: String) = downloadManager.deleteDownload(id)

  // --- Notifications & Settings ---
  fun markNotificationsRead() {
    viewModelScope.launch { database.notificationDao().markAllRead() }
  }

  fun clearNotifications() {
    viewModelScope.launch { database.notificationDao().clearAll() }
  }

  fun triggerNotificationCheck() {
    loadSubscriptionsFeed()
    showStatus("Checking subscribed channels for new videos...")
  }

  fun setRememberDownloadQuality(enabled: Boolean) {
    viewModelScope.launch { preferencesRepository.setRememberDownloadQuality(enabled) }
  }

  fun setDefaultVideoQuality(quality: VideoQuality) {
    viewModelScope.launch { preferencesRepository.setDefaultVideoQuality(quality) }
  }

  fun setWifiOnlyDownloads(enabled: Boolean) {
    viewModelScope.launch { preferencesRepository.setWifiOnlyDownloads(enabled) }
  }

  fun setAutoplayNext(enabled: Boolean) {
    viewModelScope.launch { preferencesRepository.setAutoplayNext(enabled) }
  }

  fun setDoubleTapSeekSeconds(seconds: Int) {
    viewModelScope.launch { preferencesRepository.setDoubleTapSeekSeconds(seconds) }
  }

  fun setNewVideoNotificationsEnabled(enabled: Boolean) {
    viewModelScope.launch { preferencesRepository.setNewVideoNotificationsEnabled(enabled) }
  }

  fun setDarkThemeEnabled(enabled: Boolean) {
    viewModelScope.launch { preferencesRepository.setDarkThemeEnabled(enabled) }
  }

  fun showStatus(msg: String) {
    _statusMessage.value = msg
  }

  fun clearStatus() {
    _statusMessage.value = null
  }

  override fun onCleared() {
    signInPresenter.disposeActiveSubscription()
    watchExtractionJob?.cancel()
    homeFeedJob?.cancel()
    subsFeedJob?.cancel()
    musicFeedJob?.cancel()
    searchJob?.cancel()
    exoPlayer.release()
    super.onCleared()
  }

  companion object {
    fun factory(application: Application): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
          MainViewModel(application) as T
      }
  }
}
