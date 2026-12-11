package com.example.data.newpipe

import androidx.compose.runtime.Immutable
import com.example.data.api.CommentItem
import com.example.data.api.VideoItem
import com.example.data.api.YouTubeRepository
import com.example.data.preferences.VideoQuality
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream

data class PlayableStreamSource(
  val videoId: String,
  val videoUrl: String,
  val audioUrl: String? = null,
  val isHls: Boolean = false,
  val selectedQualityLabel: String = "Auto",
  val availableQualities: List<VideoQuality> = emptyList(),
  val relatedVideos: List<VideoItem> = emptyList(),
  val resolvedTitle: String? = null,
  val resolvedDescription: String? = null,
  val resolvedChannelId: String? = null,
  val resolvedChannelName: String? = null,
  val resolvedChannelAvatar: String? = null,
)

@Immutable
data class DownloadQualityOption(
  val quality: VideoQuality,
  val available: Boolean,
  val estimatedBitrateKbps: Int = 0,
  val containerLabel: String = "MP4",
)

data class DownloadStreamBundle(
  val videoId: String,
  val primaryUrl: String,
  val secondaryAudioUrl: String? = null,
  val isAudioOnly: Boolean = false,
  val isWebM: Boolean = false,
  val fileExtension: String = "mp4",
  val mimeType: String = "video/mp4",
  val resolvedQualityLabel: String = "1080p",
  val resolvedTitle: String? = null,
)

/**
 * Strictly unauthenticated content & stream extraction layer built on NewPipeExtractor.
 * Completely separated from authenticated Google/YouTube OAuth requests.
 */
class YouTubeNewPipeService(
  private val okHttpClient: OkHttpClient,
) {
  private val streamCache = ConcurrentHashMap<String, CachedStreamInfo>()

  private data class CachedStreamInfo(
    val info: StreamInfo,
    val fetchedAtMillis: Long,
  )

  private fun initExtractor() {
    NewPipeDownloader.ensureInitialized(okHttpClient)
  }

  private fun getOrFetchStreamInfo(videoId: String): StreamInfo {
    initExtractor()
    val now = System.currentTimeMillis()
    val cached = streamCache[videoId]?.takeIf { now - it.fetchedAtMillis < STREAM_CACHE_TTL_MS }
    if (cached != null) return cached.info
    return StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
      .also { fresh -> streamCache[videoId] = CachedStreamInfo(fresh, now) }
  }

  suspend fun fetchTrendingVideos(maxItems: Int = 25): List<VideoItem> =
    withContext(Dispatchers.IO) {
      initExtractor()
      runCatching {
          val youtube = ServiceList.YouTube
          val kioskList = youtube.kioskList
          val defaultKioskId = kioskList.defaultKioskId
          val handler = kioskList.getListLinkHandlerFactoryByType(defaultKioskId).fromId(defaultKioskId)
          val kioskInfo = KioskInfo.getInfo(youtube, handler.url)
          kioskInfo.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .take(maxItems)
            .mapNotNull { it.toVideoItem() }
        }
        .getOrDefault(emptyList())
    }

  suspend fun searchVideos(
    query: String,
    forceMusic: Boolean = false,
    maxItems: Int = 25,
  ): List<VideoItem> =
    withContext(Dispatchers.IO) {
      initExtractor()
      runCatching {
          val youtube = ServiceList.YouTube
          val handler = youtube.searchQHFactory.fromQuery(query)
          val info = SearchInfo.getInfo(youtube, handler)
          info.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .take(maxItems)
            .mapNotNull { it.toVideoItem(forceMusic = forceMusic) }
        }
        .getOrDefault(emptyList())
    }

  suspend fun fetchChannelVideos(channelId: String, maxItems: Int = 12): List<VideoItem> =
    withContext(Dispatchers.IO) {
      initExtractor()
      runCatching {
          val youtube = ServiceList.YouTube
          val url = "https://www.youtube.com/channel/$channelId"
          val chInfo = ChannelInfo.getInfo(youtube, url)
          val avatarUrl = chInfo.avatars.maxByOrNull { it.width }?.url.orEmpty()
          val videosTab = chInfo.tabs.firstOrNull() ?: return@runCatching emptyList()
          val tabInfo = ChannelTabInfo.getInfo(youtube, videosTab)
          tabInfo.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .take(maxItems)
            .mapNotNull { item ->
              item.toVideoItem(fallbackChannelId = channelId, fallbackAvatar = avatarUrl)
            }
        }
        .getOrDefault(emptyList())
    }

  suspend fun probeDownloadOptions(videoId: String): List<DownloadQualityOption> =
    withContext(Dispatchers.IO) {
      runCatching {
          val info = getOrFetchStreamInfo(videoId)
          val allStreams = (info.videoStreams + info.videoOnlyStreams).filter { !it.content.isNullOrBlank() }
          VideoQuality.entries.map { q ->
            val target = qualityTargetHeight(q)
            val matched =
              allStreams.filter { h ->
                val height = parseHeight(h)
                height in (target - 60)..(target + 60)
              }
            val best = matched.firstOrNull { it.format?.mimeType?.contains("mp4", true) == true }
              ?: matched.firstOrNull()
            val isWebm = best?.format?.mimeType?.contains("webm", true) == true
            DownloadQualityOption(
              quality = q,
              available = best != null,
              estimatedBitrateKbps = best?.bitrate?.div(1000) ?: 0,
              containerLabel = if (isWebm) "WEBM" else "MP4",
            )
          }
        }
        .getOrElse {
          VideoQuality.entries.map { DownloadQualityOption(quality = it, available = true) }
        }
    }

  suspend fun extractPlayableStream(
    videoId: String,
    preferredQuality: VideoQuality = VideoQuality.Q720P,
    audioOnly: Boolean = false,
  ): Result<PlayableStreamSource> =
    withContext(Dispatchers.IO) {
      runCatching {
        val info = getOrFetchStreamInfo(videoId)
        val targetHeight = qualityTargetHeight(preferredQuality)
        val audioStream = selectBestAudioStream(info.audioStreams, preferM4a = true)

        if (audioOnly && audioStream != null) {
          return@runCatching buildPlayableSource(videoId, info, audioStream.content, null, false, "Audio")
        }

        val muxedStreams = info.videoStreams.filter { !it.content.isNullOrBlank() }
        val adaptiveStreams = info.videoOnlyStreams.filter { !it.content.isNullOrBlank() }

        val chosenAdaptive =
          if (audioStream != null && adaptiveStreams.isNotEmpty()) {
            pickStreamForHeight(adaptiveStreams, targetHeight, preferMp4 = true)
          } else null

        val chosenMuxed =
          if (muxedStreams.isNotEmpty()) {
            pickStreamForHeight(muxedStreams, targetHeight, preferMp4 = true)
          } else null

        val hlsUrl = info.hlsUrl.orEmpty().takeIf { it.isNotBlank() }

        when {
          chosenAdaptive != null && audioStream != null &&
            parseHeight(chosenAdaptive) > (chosenMuxed?.let(::parseHeight) ?: 0) -> {
            buildPlayableSource(
              videoId = videoId,
              info = info,
              videoUrl = chosenAdaptive.content,
              audioUrl = audioStream.content,
              isHls = false,
              label = chosenAdaptive.resolution.ifBlank { preferredQuality.badge },
            )
          }
          chosenMuxed != null -> {
            buildPlayableSource(
              videoId = videoId,
              info = info,
              videoUrl = chosenMuxed.content,
              audioUrl = null,
              isHls = false,
              label = chosenMuxed.resolution.ifBlank { preferredQuality.badge },
            )
          }
          chosenAdaptive != null && audioStream != null -> {
            buildPlayableSource(
              videoId = videoId,
              info = info,
              videoUrl = chosenAdaptive.content,
              audioUrl = audioStream.content,
              isHls = false,
              label = chosenAdaptive.resolution.ifBlank { preferredQuality.badge },
            )
          }
          hlsUrl != null -> {
            buildPlayableSource(
              videoId = videoId,
              info = info,
              videoUrl = hlsUrl,
              audioUrl = null,
              isHls = true,
              label = "HLS",
            )
          }
          else -> error("No playable stream URLs extracted for video $videoId")
        }
      }
    }

  suspend fun extractDownloadStreams(
    videoId: String,
    preferredQuality: VideoQuality,
    audioOnly: Boolean,
  ): Result<DownloadStreamBundle> =
    withContext(Dispatchers.IO) {
      runCatching {
        val info = getOrFetchStreamInfo(videoId)
        val m4aAudio = selectBestAudioStream(info.audioStreams, preferM4a = true)
        val webmAudio = selectBestAudioStream(info.audioStreams, preferM4a = false, requireWebM = true)

        if (audioOnly) {
          val chosenAudio = m4aAudio ?: info.audioStreams.firstOrNull { !it.content.isNullOrBlank() }
            ?: error("No audio streams available to extract for this video.")
          val ext = if (chosenAudio.format?.mimeType?.contains("webm", true) == true) "webm" else "m4a"
          val mime = chosenAudio.format?.mimeType ?: "audio/mp4"
          return@runCatching DownloadStreamBundle(
            videoId = videoId,
            primaryUrl = chosenAudio.content,
            secondaryAudioUrl = null,
            isAudioOnly = true,
            isWebM = ext == "webm",
            fileExtension = "flac",
            mimeType = "audio/flac",
            resolvedQualityLabel = "FLAC Lossless (${chosenAudio.averageBitrate} kbps src)",
            resolvedTitle = info.name.takeIf { it.isNotBlank() },
          )
        }

        val targetHeight = qualityTargetHeight(preferredQuality)
        val muxedStreams = info.videoStreams.filter { !it.content.isNullOrBlank() }
        val adaptiveStreams = info.videoOnlyStreams.filter { !it.content.isNullOrBlank() }

        // 1. Check MP4 muxed stream if it matches requested resolution cleanly (e.g., 360p/720p)
        val mp4Muxed = pickStreamForHeight(muxedStreams, targetHeight, preferMp4 = true)
        val mp4MuxedHeight = mp4Muxed?.let(::parseHeight) ?: 0

        // 2. Check MP4 adaptive video + M4A audio pair
        val mp4Adaptive =
          if (m4aAudio != null) pickStreamForHeight(adaptiveStreams, targetHeight, preferMp4 = true, requireMp4 = true)
          else null
        val mp4AdaptiveHeight = mp4Adaptive?.let(::parseHeight) ?: 0

        // 3. Check WebM (VP9) adaptive video + WebM (Opus) audio pair (often needed for 1440p / 4K)
        val webmAdaptive =
          if (webmAudio != null) pickStreamForHeight(adaptiveStreams, targetHeight, preferMp4 = false, requireWebM = true)
          else null
        val webmAdaptiveHeight = webmAdaptive?.let(::parseHeight) ?: 0

        when {
          // Prefer MP4 muxed directly if it hits >= targetHeight or beats adaptive
          mp4Muxed != null && (mp4MuxedHeight >= targetHeight || (mp4AdaptiveHeight <= mp4MuxedHeight && webmAdaptiveHeight <= mp4MuxedHeight)) -> {
            DownloadStreamBundle(
              videoId = videoId,
              primaryUrl = mp4Muxed.content,
              secondaryAudioUrl = null,
              isAudioOnly = false,
              isWebM = false,
              fileExtension = "mp4",
              mimeType = "video/mp4",
              resolvedQualityLabel = mp4Muxed.resolution.ifBlank { "${mp4MuxedHeight}p MP4" },
              resolvedTitle = info.name.takeIf { it.isNotBlank() },
            )
          }
          // Prefer MP4 adaptive + M4A audio when it reaches close to targetHeight or >= WebM height
          mp4Adaptive != null && m4aAudio != null && (mp4AdaptiveHeight >= webmAdaptiveHeight || mp4AdaptiveHeight >= targetHeight - 60) -> {
            DownloadStreamBundle(
              videoId = videoId,
              primaryUrl = mp4Adaptive.content,
              secondaryAudioUrl = m4aAudio.content,
              isAudioOnly = false,
              isWebM = false,
              fileExtension = "mp4",
              mimeType = "video/mp4",
              resolvedQualityLabel = mp4Adaptive.resolution.ifBlank { "${mp4AdaptiveHeight}p MP4" },
              resolvedTitle = info.name.takeIf { it.isNotBlank() },
            )
          }
          // Use WebM VP9 + Opus for 2K / 4K streams when MP4 isn't available at that height
          webmAdaptive != null && webmAudio != null -> {
            DownloadStreamBundle(
              videoId = videoId,
              primaryUrl = webmAdaptive.content,
              secondaryAudioUrl = webmAudio.content,
              isAudioOnly = false,
              isWebM = true,
              fileExtension = "webm",
              mimeType = "video/webm",
              resolvedQualityLabel = "${webmAdaptive.resolution.ifBlank { "${webmAdaptiveHeight}p" }} VP9",
              resolvedTitle = info.name.takeIf { it.isNotBlank() },
            )
          }
          // Any remaining muxed fallback
          muxedStreams.isNotEmpty() -> {
            val anyMuxed = muxedStreams.maxByOrNull { parseHeight(it) }!!
            val isWebm = anyMuxed.format?.mimeType?.contains("webm", true) == true
            DownloadStreamBundle(
              videoId = videoId,
              primaryUrl = anyMuxed.content,
              secondaryAudioUrl = null,
              isAudioOnly = false,
              isWebM = isWebm,
              fileExtension = if (isWebm) "webm" else "mp4",
              mimeType = if (isWebm) "video/webm" else "video/mp4",
              resolvedQualityLabel = anyMuxed.resolution.ifBlank { preferredQuality.badge },
              resolvedTitle = info.name.takeIf { it.isNotBlank() },
            )
          }
          else -> error("No downloadable MP4 or WebM stream found for this video.")
        }
      }
    }

  suspend fun fetchPublicComments(videoId: String, maxItems: Int = 30): List<CommentItem> =
    withContext(Dispatchers.IO) {
      initExtractor()
      runCatching {
          val info =
            CommentsInfo.getInfo(
              ServiceList.YouTube,
              "https://www.youtube.com/watch?v=$videoId",
            )
          info.relatedItems.take(maxItems).mapIndexed { idx, comment ->
            CommentItem(
              id = comment.commentId.ifBlank { "np_${videoId}_$idx" },
              authorName = comment.uploaderName.ifBlank { "Viewer" },
              authorAvatarUrl = comment.uploaderAvatars.maxByOrNull { it.width }?.url.orEmpty(),
              text = comment.commentText?.content.orEmpty(),
              likeCount = comment.likeCount.toLong().coerceAtLeast(0L),
              publishedAtText = comment.textualUploadDate.orEmpty(),
              replyCount = comment.replyCount.coerceAtLeast(0),
            )
          }
        }
        .getOrDefault(emptyList())
    }

  private fun buildPlayableSource(
    videoId: String,
    info: StreamInfo,
    videoUrl: String,
    audioUrl: String?,
    isHls: Boolean,
    label: String,
  ): PlayableStreamSource {
    val related =
      info.relatedItems
        .filterIsInstance<StreamInfoItem>()
        .take(15)
        .mapNotNull { it.toVideoItem() }

    val heights =
      (info.videoStreams + info.videoOnlyStreams)
        .map { parseHeight(it) }
        .filter { it > 0 }
        .toSet()

    val qualities =
      VideoQuality.entries.filter { q ->
        heights.any { h -> h >= qualityTargetHeight(q) - 60 }
      }.ifEmpty { listOf(VideoQuality.Q720P, VideoQuality.Q480P, VideoQuality.Q360P) }

    val chId = extractChannelIdFromUrl(info.uploaderUrl)
    val avatar = info.uploaderAvatars.maxByOrNull { it.width }?.url.orEmpty()

    return PlayableStreamSource(
      videoId = videoId,
      videoUrl = videoUrl,
      audioUrl = audioUrl,
      isHls = isHls,
      selectedQualityLabel = label,
      availableQualities = qualities,
      relatedVideos = related,
      resolvedTitle = info.name.takeIf { it.isNotBlank() },
      resolvedDescription = info.description?.content?.takeIf { it.isNotBlank() },
      resolvedChannelId = chId.takeIf { it.isNotBlank() },
      resolvedChannelName = info.uploaderName.takeIf { it.isNotBlank() },
      resolvedChannelAvatar = avatar.takeIf { it.isNotBlank() },
    )
  }

  private fun StreamInfoItem.toVideoItem(
    forceMusic: Boolean = false,
    fallbackChannelId: String = "",
    fallbackAvatar: String = "",
  ): VideoItem? {
    val videoId = extractVideoIdFromUrl(url) ?: return null
    val durationSecs = duration.toInt().coerceAtLeast(0)
    val chId = extractChannelIdFromUrl(uploaderUrl).ifBlank { fallbackChannelId }
    val thumb = thumbnails.maxByOrNull { it.width }?.url.orEmpty()
      .ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
    val avatar = uploaderAvatars.maxByOrNull { it.width }?.url.orEmpty().ifBlank { fallbackAvatar }
    val viewsText =
      if (viewCount >= 0) YouTubeRepository.formatCompactNumber(viewCount.toString(), " views")
      else ""

    return VideoItem(
      id = videoId,
      title = name.ifBlank { "YouTube Video" },
      channelId = chId.ifBlank { "ch_${uploaderName.lowercase().replace(Regex("[^a-z0-9]"), "").take(16)}" },
      channelTitle = uploaderName.ifBlank { "YouTube" },
      channelAvatarUrl = avatar,
      thumbnailUrl = thumb,
      durationText = YouTubeRepository.formatDuration(durationSecs),
      durationSeconds = durationSecs,
      viewCountText = viewsText,
      publishedAtText = textualUploadDate.orEmpty(),
      description = "",
      likeCountText = "",
      commentCountText = "",
      isShort = false,
      isMusic = forceMusic,
    )
  }

  private fun selectBestAudioStream(
    streams: List<AudioStream>,
    preferM4a: Boolean = true,
    requireWebM: Boolean = false,
  ): AudioStream? {
    val nonEmpty = streams.filter { !it.content.isNullOrBlank() }
    val filtered =
      if (requireWebM) {
        nonEmpty.filter { it.format?.mimeType?.contains("webm", true) == true }
      } else {
        nonEmpty
      }
    return filtered.maxWithOrNull(
      compareBy<AudioStream> {
        val mime = it.format?.mimeType.orEmpty()
        val isM4a = mime.contains("mp4", ignoreCase = true) || mime.contains("m4a", ignoreCase = true)
        if (preferM4a && isM4a) 1 else if (!preferM4a && !isM4a) 1 else 0
      }.thenBy { it.averageBitrate }
    )
  }

  private fun pickStreamForHeight(
    streams: List<VideoStream>,
    targetHeight: Int,
    preferMp4: Boolean = true,
    requireMp4: Boolean = false,
    requireWebM: Boolean = false,
  ): VideoStream? {
    val filtered =
      when {
        requireMp4 -> streams.filter { it.format?.mimeType?.contains("mp4", true) == true }
        requireWebM -> streams.filter { it.format?.mimeType?.contains("webm", true) == true }
        preferMp4 ->
          streams.filter { it.format?.mimeType?.contains("mp4", true) == true }.ifEmpty { streams }
        else -> streams
      }
    if (filtered.isEmpty()) return null
    val matchingOrBelow = filtered.filter { parseHeight(it) in 1..targetHeight }
    return matchingOrBelow.maxWithOrNull(compareBy<VideoStream> { parseHeight(it) }.thenBy { it.fps })
      ?: filtered.minByOrNull { parseHeight(it).let { h -> if (h <= 0) Int.MAX_VALUE else h } }
  }

  private fun parseHeight(stream: VideoStream): Int {
    val digits = stream.resolution.takeWhile { it.isDigit() }.toIntOrNull()
    return digits ?: stream.height.coerceAtLeast(0)
  }

  private fun qualityTargetHeight(quality: VideoQuality): Int =
    when (quality) {
      VideoQuality.Q360P -> 360
      VideoQuality.Q480P -> 480
      VideoQuality.Q720P -> 720
      VideoQuality.Q1080P -> 1080
      VideoQuality.Q1440P -> 1440
      VideoQuality.Q2160P -> 2160
    }

  companion object {
    private const val STREAM_CACHE_TTL_MS = 20L * 60L * 1000L

    fun extractVideoIdFromUrl(url: String?): String? {
      if (url.isNullOrBlank()) return null
      val vIdx = url.indexOf("v=")
      if (vIdx >= 0) {
        return url.substring(vIdx + 2).substringBefore('&').substringBefore('#').takeIf { it.isNotBlank() }
      }
      val shortsIdx = url.indexOf("/shorts/")
      if (shortsIdx >= 0) {
        return url.substring(shortsIdx + 8).substringBefore('?').substringBefore('/').takeIf { it.isNotBlank() }
      }
      val youtuIdx = url.indexOf("youtu.be/")
      if (youtuIdx >= 0) {
        return url.substring(youtuIdx + 9).substringBefore('?').substringBefore('/').takeIf { it.isNotBlank() }
      }
      return null
    }

    fun extractChannelIdFromUrl(url: String?): String {
      if (url.isNullOrBlank()) return ""
      val chIdx = url.indexOf("/channel/")
      if (chIdx >= 0) {
        return url.substring(chIdx + 9).substringBefore('/').substringBefore('?').trim()
      }
      return ""
    }
  }
}
