package com.example.data.api

import com.example.data.local.LocalSubscriptionEntity
import com.example.data.local.WatchHistoryEntity
import java.io.IOException
import java.io.StringReader
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element
import org.xml.sax.InputSource

class YouTubePublicFeedService(
  private val okHttpClient: OkHttpClient,
  private val newPipeService: com.example.data.newpipe.YouTubeNewPipeService =
    com.example.data.newpipe.YouTubeNewPipeService(okHttpClient),
) {
  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
  private val json = Json { ignoreUnknownKeys = true }

  suspend fun fetchHomeRecommendations(
    category: String,
    watchHistory: List<WatchHistoryEntity>,
    localSubscriptions: List<LocalSubscriptionEntity>,
  ): FeedLoadResult<List<VideoItem>> =
    withContext(Dispatchers.IO) {
      try {
        val collected = mutableListOf<VideoItem>()
        val seenIds = HashSet<String>()

        fun addUnique(items: List<VideoItem>) {
          items.forEach { item ->
            if (item.id.isNotBlank() && seenIds.add(item.id)) {
              collected += item
            }
          }
        }

        when (category) {
          "All", "New to you" -> {
            coroutineScope {
              val newPipeTrendingTask = async { newPipeService.fetchTrendingVideos(maxItems = 25) }
              val homeBrowseTask = async { browseInnerTube(browseId = "FEwhat_to_watch") }
              val trendingTask = async { browseInnerTube(browseId = "FEtrending") }
              val relatedTask = async {
                val seedVideoId = watchHistory.firstOrNull()?.videoId
                if (!seedVideoId.isNullOrBlank()) fetchNextRelated(seedVideoId) else emptyList()
              }
              val subsTask = async {
                if (localSubscriptions.isNotEmpty()) {
                  fetchChannelsRssVideos(localSubscriptions.take(5)).take(12)
                } else {
                  emptyList()
                }
              }

              addUnique(subsTask.await())
              addUnique(relatedTask.await())
              addUnique(newPipeTrendingTask.await())
              addUnique(homeBrowseTask.await())
              addUnique(trendingTask.await())
            }

            if (collected.size < 8) {
              addUnique(newPipeService.searchVideos("trending videos today", maxItems = 20))
            }
            if (collected.size < 8) {
              addUnique(searchInnerTube("trending videos today", maxItems = 20))
            }
            if (collected.size < 6) {
              addUnique(fetchDiscoveryChannelsRss(DISCOVERY_CHANNEL_SEEDS["All"].orEmpty()))
            }
          }
          else -> {
            val query =
              when (category) {
                "Music" -> "official music video trending"
                "Gaming" -> "gaming gameplay highlights trending"
                "Tech" -> "technology gadget review 2025"
                "Sports" -> "sports highlights match today"
                "News" -> "world news headlines today"
                else -> category
              }
            val trendingParam =
              when (category) {
                "Music" -> "4gINGgt5dG1hX2NoYXJ0cw%3D%3D"
                "Gaming" -> "4gIcGhpnYW1pbmdfY29ycHVzX21vc3RfcG9wdWxhcg%3D%3D"
                else -> null
              }
            coroutineScope {
              val newPipeSearchJob = async {
                newPipeService.searchVideos(query, forceMusic = category == "Music", maxItems = 20)
              }
              val browseJob =
                if (trendingParam != null) {
                  async { browseInnerTube(browseId = "FEtrending", params = trendingParam) }
                } else {
                  null
                }
              val searchJob = async { searchInnerTube(query, forceMusic = category == "Music") }

              browseJob?.await()?.let { addUnique(it) }
              addUnique(newPipeSearchJob.await())
              addUnique(searchJob.await())
            }
            if (collected.size < 6) {
              val rssFallback =
                fetchDiscoveryChannelsRss(
                  DISCOVERY_CHANNEL_SEEDS[category] ?: DISCOVERY_CHANNEL_SEEDS["All"].orEmpty(),
                  forceMusic = category == "Music",
                )
              addUnique(rssFallback)
            }
          }
        }

        val ranked =
          RecommendationEngine.rankRecommendations(
            candidates = collected,
            subscriptions = localSubscriptions,
            watchHistory = watchHistory,
            category = category,
            maxResults = 40,
          )

        if (ranked.isNotEmpty()) {
          FeedLoadResult.Success(ranked)
        } else {
          FeedLoadResult.Error("Unable to load recommendations right now. Check connection and retry.")
        }
      } catch (e: IOException) {
        FeedLoadResult.Error("Offline or network error: ${e.localizedMessage ?: "No connection"}")
      }
    }

  suspend fun fetchMusicFeed(): FeedLoadResult<List<VideoItem>> =
    withContext(Dispatchers.IO) {
      try {
        val collected = mutableListOf<VideoItem>()
        val seen = HashSet<String>()
        fun addUnique(list: List<VideoItem>) {
          list.forEach { if (seen.add(it.id)) collected += it.copy(isMusic = true) }
        }
        coroutineScope {
          val trendingMusic = async {
            browseInnerTube(browseId = "FEtrending", params = "4gINGgt5dG1hX2NoYXJ0cw%3D%3D")
          }
          val npMusic = async {
            newPipeService.searchVideos(query = "official music video hits", forceMusic = true, maxItems = 25)
          }
          val searchMusic = async {
            searchInnerTube(query = "official music video hits", forceMusic = true, maxItems = 25)
          }
          addUnique(trendingMusic.await())
          addUnique(npMusic.await())
          addUnique(searchMusic.await())
        }
        if (collected.size < 6) {
          addUnique(fetchDiscoveryChannelsRss(DISCOVERY_CHANNEL_SEEDS["Music"].orEmpty(), forceMusic = true))
        }
        if (collected.isNotEmpty()) FeedLoadResult.Success(collected.take(35))
        else FeedLoadResult.Error("Unable to load Music right now.")
      } catch (e: IOException) {
        FeedLoadResult.Error("Network error loading Music: ${e.localizedMessage ?: "Offline"}")
      }
    }

  suspend fun searchVideos(query: String, filter: String): FeedLoadResult<List<VideoItem>> =
    withContext(Dispatchers.IO) {
      try {
        val effectiveQuery =
          when (filter) {
            "Music" -> "$query official audio music"
            else -> query
          }
        val npItems =
          newPipeService.searchVideos(
            query = effectiveQuery,
            forceMusic = filter == "Music",
            maxItems = 30,
          )
        val items =
          npItems.ifEmpty {
            searchInnerTube(
              query = effectiveQuery,
              forceMusic = filter == "Music",
              maxItems = 30,
            )
          }
        FeedLoadResult.Success(items)
      } catch (e: IOException) {
        FeedLoadResult.Error("Network error during search: ${e.localizedMessage ?: "Offline"}")
      }
    }

  suspend fun fetchRelatedVideos(videoId: String): List<VideoItem> =
    withContext(Dispatchers.IO) {
      runCatching { fetchNextRelated(videoId) }.getOrDefault(emptyList())
    }

  suspend fun fetchPublicComments(videoId: String): List<CommentItem> =
    newPipeService.fetchPublicComments(videoId)

  suspend fun fetchChannelsRssFeed(
    channels: List<LocalSubscriptionEntity>
  ): Pair<List<SubscriptionChannel>, List<VideoItem>> =
    withContext(Dispatchers.IO) {
      if (channels.isEmpty()) return@withContext emptyList<SubscriptionChannel>() to emptyList()
      val subChannels =
        channels.map {
          SubscriptionChannel(
            subscriptionId = "local_${it.channelId}",
            channelId = it.channelId,
            title = it.title,
            avatarUrl = it.avatarUrl,
            uploadsPlaylistId = null,
          )
        }
      val videos = fetchChannelsRssVideos(channels)
      subChannels to videos
    }

  private suspend fun fetchChannelsRssVideos(
    channels: List<LocalSubscriptionEntity>
  ): List<VideoItem> = coroutineScope {
    val avatarMap = channels.associate { it.channelId to it.avatarUrl }
    val titleMap = channels.associate { it.channelId to it.title }
    val results =
      channels
        .take(20)
        .map { ch ->
          async {
            runCatching {
              val xml = fetchUrlText("https://www.youtube.com/feeds/videos.xml?channel_id=${ch.channelId}")
              if (xml != null) {
                parseAtomFeedXml(
                  xml = xml,
                  fallbackChannelId = ch.channelId,
                  fallbackChannelTitle = titleMap[ch.channelId].orEmpty(),
                  channelAvatar = avatarMap[ch.channelId].orEmpty(),
                )
              } else {
                emptyList()
              }
            }.getOrDefault(emptyList())
          }
        }
        .awaitAll()
    results
      .flatMap { it }
      .sortedByDescending { it.first }
      .map { it.second }
      .distinctBy { it.id }
  }

  private suspend fun fetchDiscoveryChannelsRss(
    seeds: List<Pair<String, String>>,
    forceMusic: Boolean = false,
  ): List<VideoItem> {
    val fakeSubs =
      seeds.map { (id, title) -> LocalSubscriptionEntity(channelId = id, title = title) }
    return fetchChannelsRssVideos(fakeSubs).map {
      if (forceMusic) it.copy(isMusic = true) else it
    }
  }

  private fun browseInnerTube(browseId: String, params: String? = null): List<VideoItem> {
    val payload = buildJsonObject {
      put("context", buildWebContext())
      put("browseId", browseId)
      if (!params.isNullOrBlank()) put("params", params)
    }
    val responseJson = postInnerTube("browse", payload) ?: return emptyList()
    return extractVideosFromJson(responseJson, maxItems = 35)
  }

  private fun searchInnerTube(
    query: String,
    forceShort: Boolean = false,
    forceMusic: Boolean = false,
    maxItems: Int = 25,
  ): List<VideoItem> {
    val payload = buildJsonObject {
      put("context", buildWebContext())
      put("query", query)
    }
    val responseJson = postInnerTube("search", payload) ?: return emptyList()
    return extractVideosFromJson(
      root = responseJson,
      forceShort = forceShort,
      forceMusic = forceMusic,
      maxItems = maxItems,
    )
  }

  private fun fetchNextRelated(videoId: String): List<VideoItem> {
    val payload = buildJsonObject {
      put("context", buildWebContext())
      put("videoId", videoId)
    }
    val responseJson = postInnerTube("next", payload) ?: return emptyList()
    return extractVideosFromJson(responseJson, maxItems = 15)
  }

  private fun postInnerTube(endpoint: String, body: JsonObject): JsonObject? {
    val req =
      Request.Builder()
        .url("https://www.youtube.com/youtubei/v1/$endpoint?prettyPrint=false")
        .post(body.toString().toRequestBody(jsonMediaType))
        .header("User-Agent", WEB_USER_AGENT)
        .header("Accept-Language", "en-US,en;q=0.9")
        .header("Origin", "https://www.youtube.com")
        .header("Referer", "https://www.youtube.com/")
        .build()
    okHttpClient.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) return null
      val text = resp.body?.string() ?: return null
      return runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
    }
  }

  private fun fetchUrlText(url: String): String? {
    val req =
      Request.Builder()
        .url(url)
        .get()
        .header("User-Agent", WEB_USER_AGENT)
        .build()
    okHttpClient.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) return null
      return resp.body?.string()
    }
  }

  private fun buildWebContext(): JsonObject = buildJsonObject {
    put(
      "client",
      buildJsonObject {
        put("clientName", "WEB")
        put("clientVersion", "2.20250214.01.00")
        put("hl", "en")
        put("gl", "US")
      },
    )
  }

  companion object {
    private const val WEB_USER_AGENT =
      "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val DISCOVERY_CHANNEL_SEEDS =
      mapOf(
        "All" to
          listOf(
            "UCsXVk37bltHxD1rDPwtNM8Q" to "Kurzgesagt – In a Nutshell",
            "UCBJycsmduvYEL83R_U4JriQ" to "Marques Brownlee",
            "UCLA_DiR1FfKNvjuUpBHmylQ" to "NASA",
            "UCAuUUnT6oDeKwE6v1NGQxug" to "TED",
            "UCpVm7bg6pXKo1Pr6k5kxG9A" to "National Geographic",
          ),
        "Music" to
          listOf(
            "UCSJ4gkVC6NrvII8umztf0Ow" to "Lofi Girl",
            "UC-9-kyTW8ZkZNDHQJ6FgpwQ" to "YouTube Music",
          ),
        "Tech" to
          listOf(
            "UCBJycsmduvYEL83R_U4JriQ" to "Marques Brownlee",
            "UCXuqSBlHAE6Xw-yeJA0Tunw" to "Linus Tech Tips",
            "UCsXVk37bltHxD1rDPwtNM8Q" to "Kurzgesagt",
          ),
        "Gaming" to
          listOf(
            "UCKy1dAqELo0zrOtPkf0eTMw" to "IGN",
            "UC-lHJZR3Gqxm24_Vd_AJ5Yw" to "Gaming Spotlight",
          ),
        "Sports" to
          listOf(
            "UCWV3obpZVGgJ3j9FVhEjF2Q" to "Real Madrid",
            "UCqZQlzSHbVJrwrn5XvzrzcA" to "NBC Sports",
          ),
        "News" to
          listOf(
            "UC16niRr50-MSBwiO3YDb3RA" to "BBC News",
            "UCNye-wNBqNL5ZzHSJj3l8Bg" to "Al Jazeera English",
          ),
      )

    fun extractVideosFromJson(
      root: JsonObject,
      forceShort: Boolean = false,
      forceMusic: Boolean = false,
      maxItems: Int = 35,
    ): List<VideoItem> {
      val out = mutableListOf<VideoItem>()
      val seen = HashSet<String>()

      fun walk(node: JsonElement?) {
        if (node == null || out.size >= maxItems) return
        when (node) {
          is JsonObject -> {
            (node["videoRenderer"] as? JsonObject)?.let { obj ->
              parseStandardVideoRenderer(obj, forceShort, forceMusic)?.let { v ->
                if (seen.add(v.id)) out += v
              }
            }
            (node["compactVideoRenderer"] as? JsonObject)?.let { obj ->
              parseStandardVideoRenderer(obj, forceShort, forceMusic)?.let { v ->
                if (seen.add(v.id)) out += v
              }
            }
            (node["gridVideoRenderer"] as? JsonObject)?.let { obj ->
              parseStandardVideoRenderer(obj, forceShort, forceMusic)?.let { v ->
                if (seen.add(v.id)) out += v
              }
            }
            (node["reelItemRenderer"] as? JsonObject)?.let { obj ->
              parseReelItemRenderer(obj)?.let { v -> if (seen.add(v.id)) out += v }
            }
            (node["shortsLockupViewModel"] as? JsonObject)?.let { obj ->
              parseShortsLockupViewModel(obj)?.let { v -> if (seen.add(v.id)) out += v }
            }
            (node["lockupViewModel"] as? JsonObject)?.let { obj ->
              parseLockupViewModel(obj, forceShort, forceMusic)?.let { v ->
                if (seen.add(v.id)) out += v
              }
            }

            for ((k, child) in node) {
              if (out.size >= maxItems) break
              if (
                k != "videoRenderer" &&
                  k != "compactVideoRenderer" &&
                  k != "gridVideoRenderer" &&
                  k != "reelItemRenderer" &&
                  k != "shortsLockupViewModel" &&
                  k != "lockupViewModel"
              ) {
                walk(child)
              }
            }
          }
          is JsonArray -> {
            for (child in node) {
              if (out.size >= maxItems) break
              walk(child)
            }
          }
          is JsonPrimitive -> Unit
        }
      }

      walk(root)
      return out
    }

    private fun JsonObject.str(key: String): String =
      (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

    private fun lastThumbUrl(arr: JsonArray?): String? {
      if (arr == null || arr.isEmpty()) return null
      return (arr[arr.size - 1] as? JsonObject)?.str("url")?.takeIf { it.isNotBlank() }
    }

    private fun parseStandardVideoRenderer(
      obj: JsonObject,
      forceShort: Boolean,
      forceMusic: Boolean,
    ): VideoItem? {
      val videoId = obj.str("videoId").takeIf { it.isNotBlank() } ?: return null
      val title = extractText(obj.obj("title")).ifBlank { return null }

      val byline = obj.obj("ownerText") ?: obj.obj("longBylineText") ?: obj.obj("shortBylineText")
      val channelTitle = extractText(byline).ifBlank { "YouTube Channel" }
      val channelId =
        (byline?.arr("runs")?.firstOrNull() as? JsonObject)
          ?.obj("navigationEndpoint")
          ?.obj("browseEndpoint")
          ?.str("browseId")
          ?.takeIf { it.isNotBlank() }
          ?: "ch_${channelTitle.lowercase().replace(Regex("[^a-z0-9]"), "").take(16)}"

      val avatarUrl =
        lastThumbUrl(
          obj
            .obj("channelThumbnailSupportedRenderers")
            ?.obj("channelThumbnailWithLinkRenderer")
            ?.obj("thumbnail")
            ?.arr("thumbnails")
        )
          ?: lastThumbUrl(obj.obj("channelThumbnail")?.arr("thumbnails"))
          ?: ""

      val thumbUrl =
        lastThumbUrl(obj.obj("thumbnail")?.arr("thumbnails"))
          ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

      val durationText = extractText(obj.obj("lengthText"))
      val durationSeconds = parseColonDuration(durationText)
      val viewsText =
        extractText(obj.obj("shortViewCountText"))
          .ifBlank { extractText(obj.obj("viewCountText")) }
      val publishedText = extractText(obj.obj("publishedTimeText"))

      val isShortVideo =
        forceShort || (durationSeconds in 1..60 && title.contains("#short", ignoreCase = true))

      return VideoItem(
        id = videoId,
        title = title,
        channelId = channelId,
        channelTitle = channelTitle,
        channelAvatarUrl = normalizeUrl(avatarUrl),
        thumbnailUrl = normalizeUrl(thumbUrl),
        durationText = durationText.ifBlank { if (isShortVideo) "0:45" else "" },
        durationSeconds = durationSeconds,
        viewCountText = viewsText,
        publishedAtText = publishedText,
        description = "",
        likeCountText = "",
        commentCountText = "",
        isShort = isShortVideo,
        isMusic = forceMusic,
      )
    }

    private fun parseReelItemRenderer(obj: JsonObject): VideoItem? {
      val videoId = obj.str("videoId").takeIf { it.isNotBlank() } ?: return null
      val title = extractText(obj.obj("headline")).ifBlank { "YouTube Short" }
      val thumbUrl =
        lastThumbUrl(obj.obj("thumbnail")?.arr("thumbnails"))
          ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
      val viewsText = extractText(obj.obj("viewCountText"))
      return VideoItem(
        id = videoId,
        title = title,
        channelId = "shorts_$videoId",
        channelTitle = "Shorts",
        channelAvatarUrl = "",
        thumbnailUrl = normalizeUrl(thumbUrl),
        durationText = "0:45",
        durationSeconds = 45,
        viewCountText = viewsText,
        publishedAtText = "",
        description = "",
        likeCountText = "",
        commentCountText = "",
        isShort = true,
      )
    }

    private fun parseShortsLockupViewModel(obj: JsonObject): VideoItem? {
      val videoId =
        obj
          .obj("onTap")
          ?.obj("innertubeCommand")
          ?.obj("reelWatchEndpoint")
          ?.str("videoId")
          ?.takeIf { it.isNotBlank() } ?: return null
      val meta = obj.obj("overlayMetadata")
      val title = meta?.obj("primaryText")?.str("content").orEmpty().ifBlank { "YouTube Short" }
      val viewsText = meta?.obj("secondaryText")?.str("content").orEmpty()
      val thumbUrl =
        lastThumbUrl(obj.obj("thumbnail")?.arr("sources"))
          ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
      return VideoItem(
        id = videoId,
        title = title,
        channelId = "shorts_$videoId",
        channelTitle = "Shorts",
        channelAvatarUrl = "",
        thumbnailUrl = normalizeUrl(thumbUrl),
        durationText = "0:45",
        durationSeconds = 45,
        viewCountText = viewsText,
        publishedAtText = "",
        description = "",
        likeCountText = "",
        commentCountText = "",
        isShort = true,
      )
    }

    private fun parseLockupViewModel(
      obj: JsonObject,
      forceShort: Boolean,
      forceMusic: Boolean,
    ): VideoItem? {
      val contentType = obj.str("contentType")
      if (contentType.isNotBlank() && contentType != "LOCKUP_CONTENT_TYPE_VIDEO") return null
      val videoId = obj.str("contentId").takeIf { it.isNotBlank() } ?: return null
      val metaVm = obj.obj("metadata")?.obj("lockupMetadataViewModel") ?: return null
      val title = metaVm.obj("title")?.str("content").orEmpty().ifBlank { return null }

      val rows = metaVm.obj("metadata")?.obj("contentMetadataViewModel")?.arr("metadataRows")
      val row0Parts = (rows?.getOrNull(0) as? JsonObject)?.arr("metadataParts")
      val channelTitle =
        (row0Parts?.getOrNull(0) as? JsonObject)
          ?.obj("text")
          ?.str("content")
          .orEmpty()
          .ifBlank { "YouTube" }
      val row1Parts = (rows?.getOrNull(1) as? JsonObject)?.arr("metadataParts")
      val viewsText =
        (row1Parts?.getOrNull(0) as? JsonObject)?.obj("text")?.str("content").orEmpty()
      val publishedText =
        (row1Parts?.getOrNull(1) as? JsonObject)?.obj("text")?.str("content").orEmpty()

      val thumbUrl =
        lastThumbUrl(obj.obj("contentImage")?.obj("thumbnailViewModel")?.obj("image")?.arr("sources"))
          ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

      val avatarUrl =
        lastThumbUrl(
          metaVm
            .obj("image")
            ?.obj("decoratedAvatarViewModel")
            ?.obj("avatar")
            ?.obj("avatarViewModel")
            ?.obj("image")
            ?.arr("sources")
        )
          .orEmpty()

      return VideoItem(
        id = videoId,
        title = title,
        channelId = "ch_${channelTitle.lowercase().replace(Regex("[^a-z0-9]"), "").take(16)}",
        channelTitle = channelTitle,
        channelAvatarUrl = normalizeUrl(avatarUrl),
        thumbnailUrl = normalizeUrl(thumbUrl),
        durationText = "",
        durationSeconds = 0,
        viewCountText = viewsText,
        publishedAtText = publishedText,
        description = "",
        likeCountText = "",
        commentCountText = "",
        isShort = forceShort,
        isMusic = forceMusic,
      )
    }

    fun parseAtomFeedXml(
      xml: String,
      fallbackChannelId: String = "",
      fallbackChannelTitle: String = "",
      channelAvatar: String = "",
    ): List<Pair<Long, VideoItem>> {
      val docBuilder =
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }.newDocumentBuilder()
      val document = docBuilder.parse(InputSource(StringReader(xml)))
      val root = document.documentElement

      // Top-level feed author fallback
      var feedAuthor = fallbackChannelTitle
      val childNodes = root.childNodes
      for (i in 0 until childNodes.length) {
        val node = childNodes.item(i) as? Element ?: continue
        if (node.tagName == "author") {
          val name = firstTagText(node, "name")
          if (name.isNotBlank()) feedAuthor = name
          break
        }
      }

      val entries = root.getElementsByTagName("entry")
      val items = mutableListOf<Pair<Long, VideoItem>>()
      for (i in 0 until entries.length) {
        val entry = entries.item(i) as? Element ?: continue
        val cleanVid = firstTagText(entry, "yt:videoId").trim()
        if (cleanVid.isEmpty()) continue

        val chId = firstTagText(entry, "yt:channelId").trim().ifBlank { fallbackChannelId }
        val title = firstTagText(entry, "title").trim().ifBlank { "YouTube Video" }
        val published = firstTagText(entry, "published").trim()
        val description = firstTagText(entry, "media:description").trim()

        var authorName = ""
        val entryAuthors = entry.getElementsByTagName("author")
        if (entryAuthors.length > 0) {
          val authorEl = entryAuthors.item(0) as? Element
          if (authorEl != null) authorName = firstTagText(authorEl, "name").trim()
        }
        val finalChannelTitle = authorName.ifBlank { feedAuthor.ifBlank { "YouTube" } }

        val thumbs = entry.getElementsByTagName("media:thumbnail")
        val thumbUrl =
          if (thumbs.length > 0) (thumbs.item(0) as? Element)?.getAttribute("url").orEmpty() else ""

        val stats = entry.getElementsByTagName("media:statistics")
        val viewsCount =
          if (stats.length > 0) (stats.item(0) as? Element)?.getAttribute("views").orEmpty() else ""
        val formattedViews =
          viewsCount.trim().takeIf { it.isNotBlank() }?.let {
            YouTubeRepository.formatCompactNumber(it, " views")
          }.orEmpty()

        val epochMillis = runCatching { Instant.parse(published).toEpochMilli() }.getOrDefault(0L)
        val item =
          VideoItem(
            id = cleanVid,
            title = title,
            channelId = chId,
            channelTitle = finalChannelTitle,
            channelAvatarUrl = channelAvatar,
            thumbnailUrl = thumbUrl.ifBlank { "https://i.ytimg.com/vi/$cleanVid/hqdefault.jpg" },
            durationText = "",
            durationSeconds = 0,
            viewCountText = formattedViews,
            publishedAtText = formatRelativeTime(published),
            description = description,
            likeCountText = "",
            commentCountText = "",
          )
        items += epochMillis to item
      }
      return items
    }

    private fun firstTagText(parent: Element, tagName: String): String {
      val list = parent.getElementsByTagName(tagName)
      return if (list.length > 0) list.item(0)?.textContent.orEmpty() else ""
    }

    private fun extractText(obj: JsonObject?): String {
      if (obj == null) return ""
      val simple = obj.str("simpleText")
      if (simple.isNotBlank()) return simple
      val runs = obj.arr("runs") ?: return ""
      val sb = StringBuilder()
      for (item in runs) {
        sb.append((item as? JsonObject)?.str("text").orEmpty())
      }
      return sb.toString()
    }

    private fun parseColonDuration(raw: String): Int {
      if (raw.isBlank() || raw.equals("LIVE", ignoreCase = true)) return 0
      val parts = raw.trim().split(':').mapNotNull { it.toIntOrNull() }
      return when (parts.size) {
        2 -> parts[0] * 60 + parts[1]
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        else -> 0
      }
    }

    private fun normalizeUrl(url: String): String =
      if (url.startsWith("//")) "https:$url" else url

    private fun formatRelativeTime(isoTimestamp: String): String {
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
