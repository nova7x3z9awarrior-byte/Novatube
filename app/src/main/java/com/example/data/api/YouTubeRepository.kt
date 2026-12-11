package com.example.data.api

import com.example.auth.account.YouTubeAccountManager
import com.example.data.local.LocalSubscriptionDao
import com.example.data.local.LocalSubscriptionEntity
import com.example.data.local.WatchHistoryDao
import com.example.data.newpipe.DownloadQualityOption
import com.example.data.newpipe.PlayableStreamSource
import com.example.data.newpipe.YouTubeNewPipeService
import com.example.data.preferences.VideoQuality
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import retrofit2.Response

sealed interface FeedLoadResult<out T> {
  data class Success<T>(val data: T) : FeedLoadResult<T>
  data class RequiresConfiguration(val message: String) : FeedLoadResult<Nothing>
  data class Error(val message: String) : FeedLoadResult<Nothing>
}

class YouTubeRepository(
  private val api: YouTubeDataApi,
  private val accountManager: YouTubeAccountManager,
  private val publicFeedService: YouTubePublicFeedService,
  private val newPipeService: YouTubeNewPipeService,
  private val localSubscriptionDao: LocalSubscriptionDao,
  private val watchHistoryDao: WatchHistoryDao,
) {

  private suspend fun <T> executeWithTokenRefresh(
    call: suspend (bearer: String) -> Response<T>
  ): Response<T>? {
    val header = accountManager.getValidAuthorizationHeader().getOrNull() ?: return null
    val first = call(header)
    if (first.code() == 401) {
      val refreshedToken = accountManager.invalidateAndRefreshAccessToken().getOrNull() ?: return first
      return call("Bearer $refreshedToken")
    }
    return first
  }

  private fun hasSignedInAccount(): Boolean =
    !accountManager.state.value.isGuestMode && accountManager.state.value.activeAccount != null

  suspend fun resolvePlayableStreams(
    videoId: String,
    preferredQuality: VideoQuality,
    audioOnly: Boolean = false,
  ): Result<PlayableStreamSource> =
    newPipeService.extractPlayableStream(videoId, preferredQuality, audioOnly)

  suspend fun probeDownloadOptions(videoId: String): List<DownloadQualityOption> =
    newPipeService.probeDownloadOptions(videoId)

  suspend fun loadHomeFeed(categoryFilter: String = "All"): FeedLoadResult<List<VideoItem>> {
    val history = runCatching { watchHistoryDao.getAll() }.getOrDefault(emptyList())
    val localSubs = runCatching { localSubscriptionDao.getAll() }.getOrDefault(emptyList())

    if (hasSignedInAccount()) {
      val bearer = accountManager.getValidAuthorizationHeader().getOrNull()
      if (bearer != null) {
        val authedResult =
          runCatching {
            loadAuthenticatedHomeFeed(bearer, categoryFilter, localSubs, history)
          }.getOrNull()
        if (authedResult is FeedLoadResult.Success && authedResult.data.isNotEmpty()) {
          return authedResult
        }
      }
    }

    return publicFeedService.fetchHomeRecommendations(
      category = categoryFilter,
      watchHistory = history,
      localSubscriptions = localSubs,
    )
  }

  private suspend fun loadAuthenticatedHomeFeed(
    bearer: String,
    categoryFilter: String,
    localSubs: List<LocalSubscriptionEntity>,
    watchHistory: List<com.example.data.local.WatchHistoryEntity>,
  ): FeedLoadResult<List<VideoItem>> {
    val collected = mutableListOf<VideoItem>()

    if (categoryFilter == "All" || categoryFilter == "New to you") {
      val subsResult = loadSubscriptionsInternal(bearer)
      val topChannels = subsResult.take(6).mapNotNull { it.uploadsPlaylistId }
      val subVideos = coroutineScope {
        topChannels
          .map { playlistId ->
            async {
              val resp =
                api.getPlaylistItems(authorization = bearer, playlistId = playlistId, maxResults = 3)
              if (resp.isSuccessful) {
                resp.body()?.items?.mapNotNull {
                  it.contentDetails?.videoId ?: it.snippet.resourceId?.videoId
                } ?: emptyList()
              } else {
                emptyList()
              }
            }
          }
          .awaitAll()
          .flatten()
          .distinct()
          .take(15)
      }

      if (subVideos.isNotEmpty()) {
        val detailsResp =
          executeWithTokenRefresh { auth ->
            api.getVideosByIds(authorization = auth, ids = subVideos.joinToString(","))
          }
        if (detailsResp?.isSuccessful == true) {
          collected += detailsResp.body()?.items.orEmpty().map { it.toVideoItem() }
        }
      }
    }

    val categoryId =
      when (categoryFilter) {
        "Music" -> "10"
        "Gaming" -> "20"
        "Sports" -> "17"
        "Tech" -> "28"
        "News" -> "25"
        else -> null
      }

    val popularResp =
      executeWithTokenRefresh { auth ->
        api.getPopularVideos(
          authorization = auth,
          apiKey = null,
          videoCategoryId = categoryId,
          maxResults = 25,
        )
      }

    if (popularResp?.isSuccessful == true) {
      val popularItems = popularResp.body()?.items.orEmpty().map { it.toVideoItem() }
      val seenIds = collected.mapTo(HashSet()) { it.id }
      popularItems.forEach { if (seenIds.add(it.id)) collected += it }
    }

    val ranked =
      RecommendationEngine.rankRecommendations(
        candidates = collected,
        subscriptions = localSubs,
        watchHistory = watchHistory,
        category = categoryFilter,
      )
    return if (ranked.isNotEmpty()) FeedLoadResult.Success(ranked)
    else FeedLoadResult.Error("No videos returned")
  }

  suspend fun loadSubscriptionsFeed():
    FeedLoadResult<Pair<List<SubscriptionChannel>, List<VideoItem>>> {
    return try {
      val localSubs = localSubscriptionDao.getAll()
      val (localChannels, localVideos) = publicFeedService.fetchChannelsRssFeed(localSubs)

      if (!hasSignedInAccount()) {
        return FeedLoadResult.Success(localChannels to localVideos)
      }

      val bearer = accountManager.getValidAuthorizationHeader().getOrNull()
        ?: return FeedLoadResult.Success(localChannels to localVideos)

      // Optional Google account enrichment keeping local vs server-side subscriptions separated
      val cloudChannels = runCatching { loadSubscriptionsInternal(bearer) }.getOrDefault(emptyList())
      val mergedChannels = (localChannels + cloudChannels).distinctBy { it.channelId }
      if (cloudChannels.isEmpty()) {
        return FeedLoadResult.Success(mergedChannels to localVideos)
      }

      val avatarMap = mergedChannels.associate { it.channelId to it.avatarUrl }
      val cloudVideoIds = coroutineScope {
        cloudChannels
          .take(15)
          .mapNotNull { it.uploadsPlaylistId }
          .map { playlistId ->
            async {
              val resp =
                api.getPlaylistItems(authorization = bearer, playlistId = playlistId, maxResults = 4)
              if (resp.isSuccessful) {
                resp.body()?.items?.mapNotNull {
                  it.contentDetails?.videoId ?: it.snippet.resourceId?.videoId
                } ?: emptyList()
              } else {
                emptyList()
              }
            }
          }
          .awaitAll()
          .flatten()
          .distinct()
          .take(35)
      }

      val cloudVideos =
        if (cloudVideoIds.isNotEmpty()) {
          val detailsResp =
            executeWithTokenRefresh { auth ->
              api.getVideosByIds(authorization = auth, ids = cloudVideoIds.joinToString(","))
            }
          if (detailsResp?.isSuccessful == true) {
            detailsResp.body()?.items.orEmpty().map {
              it.toVideoItem(channelAvatar = avatarMap[it.snippet.channelId].orEmpty())
            }
          } else {
            emptyList()
          }
        } else {
          emptyList()
        }

      val mergedVideos = (localVideos + cloudVideos).distinctBy { it.id }
      FeedLoadResult.Success(mergedChannels to mergedVideos)
    } catch (e: IOException) {
      FeedLoadResult.Error(
        "Network error while loading subscriptions: ${e.localizedMessage ?: "Offline"}"
      )
    }
  }

  private suspend fun loadSubscriptionsInternal(bearer: String): List<SubscriptionChannel> {
    val subResp = api.getMySubscriptions(authorization = bearer)
    if (!subResp.isSuccessful) return emptyList()
    val rawSubs = subResp.body()?.items.orEmpty()
    if (rawSubs.isEmpty()) return emptyList()

    val channelIds = rawSubs.mapNotNull { it.snippet.resourceId.channelId }.distinct()
    val uploadsByChannel = mutableMapOf<String, String?>()

    channelIds.chunked(40).forEach { chunk ->
      val chResp = api.getChannels(authorization = bearer, ids = chunk.joinToString(","))
      if (chResp.isSuccessful) {
        chResp.body()?.items.orEmpty().forEach { ch ->
          uploadsByChannel[ch.id] = ch.contentDetails?.relatedPlaylists?.uploads
        }
      }
    }

    return rawSubs.mapNotNull { item ->
      val chId = item.snippet.resourceId.channelId ?: return@mapNotNull null
      SubscriptionChannel(
        subscriptionId = item.id,
        channelId = chId,
        title = item.snippet.title,
        avatarUrl = item.snippet.thumbnails?.bestUrl().orEmpty(),
        uploadsPlaylistId = uploadsByChannel[chId],
      )
    }
  }

  suspend fun toggleSubscribeChannel(
    channelId: String,
    channelTitle: String,
    avatarUrl: String = "",
  ): Result<Boolean> {
    if (channelId.isBlank() || channelId == "local" || channelId == "direct") {
      return Result.failure(IllegalArgumentException("Cannot subscribe to this channel"))
    }
    val existing = localSubscriptionDao.getAll().any { it.channelId == channelId }
    return if (existing) {
      localSubscriptionDao.deleteByChannelId(channelId)
      Result.success(false)
    } else {
      localSubscriptionDao.upsert(
        LocalSubscriptionEntity(
          channelId = channelId,
          title = channelTitle.ifBlank { channelId },
          avatarUrl = avatarUrl,
          subscribedAtMillis = System.currentTimeMillis(),
        )
      )
      // Best-effort sync to Google YouTube if optionally signed in
      if (hasSignedInAccount() && channelId.startsWith("UC")) {
        runCatching {
          executeWithTokenRefresh { auth ->
            api.subscribe(
              authorization = auth,
              body =
                YtSubscriptionInsertBody(
                  YtSubscriptionInsertSnippet(YtChannelResourceId(channelId = channelId))
                ),
            )
          }
        }
      }
      Result.success(true)
    }
  }

  suspend fun loadMusicFeed(): FeedLoadResult<List<VideoItem>> {
    if (hasSignedInAccount()) {
      val authed = runCatching {
        val resp =
          executeWithTokenRefresh { auth ->
            api.getPopularVideos(
              authorization = auth,
              apiKey = null,
              videoCategoryId = "10",
              maxResults = 30,
            )
          }
        if (resp?.isSuccessful == true) {
          resp.body()?.items.orEmpty().map { it.toVideoItem(forceMusic = true) }
        } else null
      }.getOrNull()
      if (!authed.isNullOrEmpty()) return FeedLoadResult.Success(authed)
    }
    return publicFeedService.fetchMusicFeed()
  }

  suspend fun searchVideos(query: String, filter: String): FeedLoadResult<List<VideoItem>> {
    if (hasSignedInAccount()) {
      val authed = runCatching {
        val categoryId = if (filter == "Music") "10" else null
        val resp =
          executeWithTokenRefresh { auth ->
            api.search(
              authorization = auth,
              apiKey = null,
              query = query,
              type = "video",
              videoCategoryId = categoryId,
              videoDuration = null,
              maxResults = 25,
            )
          }
        val ids = resp?.body()?.items.orEmpty().mapNotNull { it.id.videoId }.distinct()
        if (resp?.isSuccessful == true && ids.isNotEmpty()) {
          val details =
            executeWithTokenRefresh { auth ->
              api.getVideosByIds(authorization = auth, apiKey = null, ids = ids.joinToString(","))
            }
          if (details?.isSuccessful == true) {
            details.body()?.items.orEmpty().map {
              it.toVideoItem(forceShort = false, forceMusic = filter == "Music")
            }
          } else null
        } else null
      }.getOrNull()
      if (!authed.isNullOrEmpty()) return FeedLoadResult.Success(authed)
    }
    return publicFeedService.searchVideos(query, filter)
  }

  suspend fun loadRelatedVideos(videoId: String): List<VideoItem> =
    publicFeedService.fetchRelatedVideos(videoId)

  suspend fun loadComments(
    videoId: String,
    sortOrder: String = "relevance",
  ): FeedLoadResult<List<CommentItem>> {
    if (hasSignedInAccount()) {
      val authedComments =
        runCatching {
          val resp =
            executeWithTokenRefresh { auth ->
              api.getCommentThreads(
                authorization = auth,
                apiKey = null,
                videoId = videoId,
                order = sortOrder,
              )
            }
          if (resp?.isSuccessful == true) {
            resp.body()?.items.orEmpty().map { thread ->
              val top = thread.snippet.topLevelComment.snippet
              CommentItem(
                id = thread.id,
                authorName = top.authorDisplayName,
                authorAvatarUrl = top.authorProfileImageUrl,
                text = top.textOriginal.ifBlank { top.textDisplay },
                likeCount = top.likeCount,
                publishedAtText = formatRelativeTime(top.publishedAt),
                replyCount = thread.snippet.totalReplyCount,
              )
            }
          } else null
        }.getOrNull()
      if (!authedComments.isNullOrEmpty()) {
        return FeedLoadResult.Success(authedComments)
      }
    }

    // Anonymous public comment extraction via NewPipeExtractor (works without sign-in)
    val publicComments = runCatching { publicFeedService.fetchPublicComments(videoId) }.getOrDefault(emptyList())
    return FeedLoadResult.Success(publicComments)
  }

  suspend fun postComment(videoId: String, text: String): Result<CommentItem> {
    if (!hasSignedInAccount()) {
      return Result.failure(IllegalStateException("Sign in from Profile to post comments."))
    }
    return try {
      val resp =
        executeWithTokenRefresh { auth ->
          api.postCommentThread(
            authorization = auth,
            body =
              YtCommentInsertBody(
                YtCommentInsertSnippet(
                  videoId = videoId,
                  topLevelComment = YtTopLevelCommentInput(YtTextOriginalInput(text)),
                )
              ),
          )
        } ?: return Result.failure(IllegalStateException("Sign in from Profile to post comments."))

      if (resp.isSuccessful) {
        val thread = resp.body()!!
        val top = thread.snippet.topLevelComment.snippet
        Result.success(
          CommentItem(
            id = thread.id,
            authorName = top.authorDisplayName,
            authorAvatarUrl = top.authorProfileImageUrl,
            text = top.textOriginal.ifBlank { text },
            likeCount = 0,
            publishedAtText = "Just now",
            replyCount = 0,
          )
        )
      } else {
        Result.failure(IllegalStateException("Could not post comment (HTTP ${resp.code()})."))
      }
    } catch (e: IOException) {
      Result.failure(e)
    }
  }

  suspend fun rateVideo(videoId: String, rating: String): Result<Unit> {
    if (!hasSignedInAccount()) {
      return Result.success(Unit)
    }
    return try {
      val resp =
        executeWithTokenRefresh { auth ->
          api.rateVideo(auth, videoId, rating)
        } ?: return Result.success(Unit)

      if (resp.isSuccessful) Result.success(Unit)
      else Result.failure(IllegalStateException("Rating failed (HTTP ${resp.code()})."))
    } catch (e: IOException) {
      Result.failure(e)
    }
  }

  private fun YtVideoItem.toVideoItem(
    channelAvatar: String = "",
    forceShort: Boolean = false,
    forceMusic: Boolean = false,
  ): VideoItem {
    val secs = parseIsoDurationSeconds(contentDetails?.duration)
    val isShortVideo = forceShort || (secs in 1..60 && snippet.categoryId != "10")
    val isMusicVideo = forceMusic || snippet.categoryId == "10"
    return VideoItem(
      id = id,
      title = snippet.title,
      channelId = snippet.channelId,
      channelTitle = snippet.channelTitle,
      channelAvatarUrl = channelAvatar,
      thumbnailUrl = snippet.thumbnails?.bestUrl().orEmpty(),
      durationText = formatDuration(secs),
      durationSeconds = secs,
      viewCountText = formatCompactNumber(statistics?.viewCount, suffix = " views"),
      publishedAtText = formatRelativeTime(snippet.publishedAt),
      description = snippet.description,
      likeCountText = formatCompactNumber(statistics?.likeCount, suffix = ""),
      commentCountText = formatCompactNumber(statistics?.commentCount, suffix = ""),
      isShort = isShortVideo,
      isMusic = isMusicVideo,
    )
  }

  companion object {
    fun parseIsoDurationSeconds(iso: String?): Int {
      if (iso.isNullOrBlank()) return 0
      return runCatching { Duration.parse(iso).seconds.toInt().coerceAtLeast(0) }.getOrDefault(0)
    }

    fun formatDuration(totalSeconds: Int): String {
      if (totalSeconds <= 0) return "LIVE"
      val h = totalSeconds / 3600
      val m = (totalSeconds % 3600) / 60
      val s = totalSeconds % 60
      return if (h > 0) {
        String.format("%d:%02d:%02d", h, m, s)
      } else {
        String.format("%d:%02d", m, s)
      }
    }

    fun formatCompactNumber(raw: String?, suffix: String): String {
      val count = raw?.toLongOrNull() ?: return if (suffix.isEmpty()) "0" else "0$suffix"
      val formatted =
        when {
          count >= 1_000_000_000 -> String.format("%.1fB", count / 1_000_000_000.0)
          count >= 1_000_000 -> String.format("%.1fM", count / 1_000_000.0)
          count >= 1_000 -> String.format("%.1fK", count / 1_000.0)
          else -> count.toString()
        }
      return "$formatted$suffix"
    }

    fun formatRelativeTime(isoTimestamp: String): String {
      if (isoTimestamp.isBlank()) return ""
      return runCatching {
          val then = Instant.parse(isoTimestamp)
          val now = Instant.now()
          val days = ChronoUnit.DAYS.between(then, now)
          when {
            days >= 365 -> "${days / 365}y ago"
            days >= 30 -> "${days / 30}mo ago"
            days >= 7 -> "${days / 7}w ago"
            days >= 1 -> "${days}d ago"
            else -> {
              val hours = ChronoUnit.HOURS.between(then, now).coerceAtLeast(1)
              "${hours}h ago"
            }
          }
        }
        .getOrDefault("")
    }
  }
}
