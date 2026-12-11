package com.example

import com.example.data.api.RecommendationEngine
import com.example.data.api.VideoItem
import com.example.data.api.YouTubePublicFeedService
import com.example.data.local.BackupManager
import com.example.data.local.LocalSubscriptionDao
import com.example.data.local.LocalSubscriptionEntity
import com.example.data.local.WatchHistoryDao
import com.example.data.local.WatchHistoryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VeloTubeLocalFeaturesTest {

  private class FakeLocalSubscriptionDao : LocalSubscriptionDao {
    private val items = LinkedHashMap<String, LocalSubscriptionEntity>()
    private val flow = MutableStateFlow<List<LocalSubscriptionEntity>>(emptyList())

    override fun observeAll(): Flow<List<LocalSubscriptionEntity>> = flow

    override suspend fun getAll(): List<LocalSubscriptionEntity> =
      items.values.sortedByDescending { it.subscribedAtMillis }

    override suspend fun upsert(item: LocalSubscriptionEntity) {
      items[item.channelId] = item
      flow.value = getAll()
    }

    override suspend fun upsertAll(items: List<LocalSubscriptionEntity>) {
      items.forEach { this.items[it.channelId] = it }
      flow.value = getAll()
    }

    override suspend fun deleteByChannelId(channelId: String) {
      items.remove(channelId)
      flow.value = getAll()
    }

    override suspend fun deleteAll() {
      items.clear()
      flow.value = emptyList()
    }
  }

  private class FakeWatchHistoryDao : WatchHistoryDao {
    private val items = LinkedHashMap<String, WatchHistoryEntity>()
    private val flow = MutableStateFlow<List<WatchHistoryEntity>>(emptyList())

    override fun observeAll(): Flow<List<WatchHistoryEntity>> = flow

    override suspend fun getAll(): List<WatchHistoryEntity> =
      items.values.sortedByDescending { it.watchedAtMillis }

    override suspend fun upsert(item: WatchHistoryEntity) {
      items[item.videoId] = item
      flow.value = getAll()
    }

    override suspend fun upsertAll(items: List<WatchHistoryEntity>) {
      items.forEach { this.items[it.videoId] = it }
      flow.value = getAll()
    }

    override suspend fun deleteById(videoId: String) {
      items.remove(videoId)
      flow.value = getAll()
    }

    override suspend fun clearAll() {
      items.clear()
      flow.value = emptyList()
    }
  }

  @Test
  fun `backup export and import preserves subscriptions and watch history in merge and replace modes`() =
    runTest {
      val subDao1 = FakeLocalSubscriptionDao()
      val historyDao1 = FakeWatchHistoryDao()
      subDao1.upsert(LocalSubscriptionEntity("UC_TECH_1", "Tech Daily, Inc.", "https://example.com/a.jpg", 100L))
      subDao1.upsert(LocalSubscriptionEntity("UC_SCIENCE_2", "Science \"Lab\"", "", 200L))
      historyDao1.upsert(
        WatchHistoryEntity(
          videoId = "vid_abc123",
          title = "Android Performance Deep Dive",
          channelName = "Tech Daily, Inc.",
          thumbnailUrl = "https://i.ytimg.com/vi/vid_abc123/hqdefault.jpg",
          durationText = "12:34",
          positionMillis = 45_000L,
          watchedAtMillis = 500L,
        )
      )

      val exporter = BackupManager(subDao1, historyDao1)
      val (jsonText, exportSummary) = exporter.exportJson()
      assertEquals(2, exportSummary.importedSubscriptions)
      assertEquals(1, exportSummary.importedWatchHistory)

      // CSV export escapes commas & quotes cleanly
      val (csvText, csvSummary) = exporter.exportSubscriptionsCsv()
      assertEquals(2, csvSummary.importedSubscriptions)
      assertTrue(csvText.contains("\"Tech Daily, Inc.\""))
      assertTrue(csvText.contains("\"Science \"\"Lab\"\"\""))

      // Import CSV into clean DB
      val csvTargetSubDao = FakeLocalSubscriptionDao()
      val csvTargetHistoryDao = FakeWatchHistoryDao()
      val csvImporter = BackupManager(csvTargetSubDao, csvTargetHistoryDao)
      val csvImportRes = csvImporter.importAutoDetect(csvText, replaceExisting = false).getOrThrow()
      assertEquals(2, csvImportRes.importedSubscriptions)
      assertEquals("Tech Daily, Inc.", csvTargetSubDao.getAll().first { it.channelId == "UC_TECH_1" }.title)
      assertEquals("Science \"Lab\"", csvTargetSubDao.getAll().first { it.channelId == "UC_SCIENCE_2" }.title)

      // Import JSON into another DB that already has an existing channel
      val subDao2 = FakeLocalSubscriptionDao()
      val historyDao2 = FakeWatchHistoryDao()
      subDao2.upsert(LocalSubscriptionEntity("UC_EXISTING", "Existing Channel", "", 50L))
      val importer = BackupManager(subDao2, historyDao2)

      val mergeResult = importer.importJson(jsonText, replaceExisting = false).getOrThrow()
      assertEquals(2, mergeResult.importedSubscriptions)
      assertEquals(1, mergeResult.importedWatchHistory)
      assertEquals(3, subDao2.getAll().size)
      assertEquals(1, historyDao2.getAll().size)
      assertEquals("vid_abc123", historyDao2.getAll().first().videoId)

      val replaceResult = importer.importJson(jsonText, replaceExisting = true).getOrThrow()
      assertEquals(2, replaceResult.importedSubscriptions)
      assertEquals(2, subDao2.getAll().size)
      assertTrue(subDao2.getAll().none { it.channelId == "UC_EXISTING" })
    }

  @Test
  fun `backup import supports NewPipe JSON, Google Takeout subscriptions CSV, and Takeout watch-history JSON`() =
    runTest {
      val subDao = FakeLocalSubscriptionDao()
      val historyDao = FakeWatchHistoryDao()
      val manager = BackupManager(subDao, historyDao)

      val newPipeJson =
        """
        {
          "app_version": "0.27.0",
          "subscriptions": [
            {
              "service_id": 0,
              "url": "https://www.youtube.com/channel/UCsXVk37bltHxD1rDPwtNM8Q",
              "name": "Kurzgesagt"
            },
            {
              "url": "https://www.youtube.com/channel/UCBJycsmduvYEL83R_U4JriQ",
              "name": "Marques Brownlee"
            }
          ]
        }
        """.trimIndent()

      val summary = manager.importAutoDetect(newPipeJson, replaceExisting = false).getOrThrow()
      assertEquals(2, summary.importedSubscriptions)

      val takeoutHistoryJson =
        """
        [
          {
            "header": "YouTube",
            "title": "Watched Kotlin 2.2 Benchmarks",
            "titleUrl": "https://www.youtube.com/watch?v=kt_bench_99",
            "subtitles": [{"name": "Kotlin by JetBrains", "url": "https://www.youtube.com/channel/UC_KT"}],
            "time": "2026-10-05T12:30:00.000Z"
          }
        ]
        """.trimIndent()

      val takeoutHistSummary =
        manager.importAutoDetect(takeoutHistoryJson, replaceExisting = false).getOrThrow()
      assertEquals(1, takeoutHistSummary.importedWatchHistory)
      val importedVid = historyDao.getAll().first()
      assertEquals("kt_bench_99", importedVid.videoId)
      assertEquals("Kotlin 2.2 Benchmarks", importedVid.title)
      assertEquals("Kotlin by JetBrains", importedVid.channelName)

      val invalid = manager.importAutoDetect("{}", replaceExisting = false)
      assertTrue(invalid.isFailure)
    }

  private fun testVideo(id: String, title: String, channelId: String, channelTitle: String) =
    VideoItem(
      id = id,
      title = title,
      channelId = channelId,
      channelTitle = channelTitle,
      channelAvatarUrl = "",
      thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
      durationText = "5:00",
      durationSeconds = 300,
      viewCountText = "10K views",
      publishedAtText = "1 day ago",
      description = "",
      likeCountText = "100",
      commentCountText = "10",
    )

  @Test
  fun `recommendation engine prioritizes subscriptions, topic affinity, unwatched videos, and enforces channel diversity`() {
    val subs = listOf(LocalSubscriptionEntity("UC_SUB", "Sub Creator", "", 100L))
    val history =
      listOf(
        WatchHistoryEntity(
          videoId = "v_already_watched",
          title = "Jetpack Compose Animation Tutorial",
          channelName = "Kotlin Weekly",
          thumbnailUrl = "",
          durationText = "10:00",
          positionMillis = 0L,
        )
      )

    val candidates =
      listOf(
        testVideo(id = "v_generic_1", title = "Random Vlog 1", channelId = "UC_RND1", channelTitle = "Random"),
        testVideo(id = "v_already_watched", title = "Jetpack Compose Animation Tutorial", channelId = "UC_KW", channelTitle = "Kotlin Weekly"),
        testVideo(id = "v_sub_1", title = "New Upload 1", channelId = "UC_SUB", channelTitle = "Sub Creator"),
        testVideo(id = "v_sub_2", title = "New Upload 2", channelId = "UC_SUB", channelTitle = "Sub Creator"),
        testVideo(id = "v_sub_3", title = "New Upload 3", channelId = "UC_SUB", channelTitle = "Sub Creator"),
        testVideo(id = "v_topic", title = "Compose Animation Tricks", channelId = "UC_KW", channelTitle = "Kotlin Weekly"),
      )

    val ranked =
      RecommendationEngine.rankRecommendations(
        candidates = candidates,
        subscriptions = subs,
        watchHistory = history,
        category = "All",
        maxResults = 10,
      )

    // Subscribed videos appear first, but max 2 from UC_SUB before diverse channels appear
    assertEquals("UC_SUB", ranked[0].channelId)
    assertEquals("UC_SUB", ranked[1].channelId)
    assertTrue(ranked[2].channelId != "UC_SUB")
    // Topic-matched unwatched video beats already-watched video
    val topicIdx = ranked.indexOfFirst { it.id == "v_topic" }
    val watchedIdx = ranked.indexOfFirst { it.id == "v_already_watched" }
    assertTrue(topicIdx in 0 until watchedIdx)
  }

  @Test
  fun `public feed service parses YouTube Atom RSS XML and InnerTube JSON renderers`() {
    val atomXml =
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/">
        <author><name>Kurzgesagt</name></author>
        <entry>
          <yt:videoId>v_rss_1</yt:videoId>
          <yt:channelId>UCsXVk37bltHxD1rDPwtNM8Q</yt:channelId>
          <title>How Black Holes Work</title>
          <author><name>Kurzgesagt</name></author>
          <published>2025-11-01T14:00:00+00:00</published>
          <media:group>
            <media:thumbnail url="https://i.ytimg.com/vi/v_rss_1/hqdefault.jpg" />
            <media:description>Space science episode</media:description>
            <media:community><media:statistics views="1250000" /></media:community>
          </media:group>
        </entry>
      </feed>
      """.trimIndent().trim()

    val rssItems =
      YouTubePublicFeedService.parseAtomFeedXml(
        xml = atomXml,
        fallbackChannelId = "UCsXVk37bltHxD1rDPwtNM8Q",
        fallbackChannelTitle = "Kurzgesagt",
        channelAvatar = "https://example.com/k.jpg",
      )
    assertEquals(1, rssItems.size)
    val video = rssItems.first().second
    assertEquals("v_rss_1", video.id)
    assertEquals("How Black Holes Work", video.title)
    assertEquals("Kurzgesagt", video.channelTitle)
    assertEquals("UCsXVk37bltHxD1rDPwtNM8Q", video.channelId)
    assertTrue(video.viewCountText.contains("1.3M") || video.viewCountText.contains("1.2M"))

    val innerTubeJson =
      Json.parseToJsonElement(
        """
        {
          "contents": {
            "items": [
              {
                "videoRenderer": {
                  "videoId": "yt_home_1",
                  "title": {"runs": [{"text": "Kotlin Coroutines Explained"}]},
                  "ownerText": {"runs": [{"text": "Android Developers", "navigationEndpoint": {"browseEndpoint": {"browseId": "UCVHFbqXqoYvEWM1Ddxl0QDg"}}}]},
                  "lengthText": {"simpleText": "10:15"},
                  "shortViewCountText": {"simpleText": "250K views"},
                  "publishedTimeText": {"simpleText": "2 days ago"},
                  "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/yt_home_1/hqdefault.jpg"}]}
                }
              },
              {
                "shortsLockupViewModel": {
                  "onTap": {"innertubeCommand": {"reelWatchEndpoint": {"videoId": "yt_short_9"}}},
                  "overlayMetadata": {
                    "primaryText": {"content": "Quick Compose Tip"},
                    "secondaryText": {"content": "90K views"}
                  },
                  "thumbnail": {"sources": [{"url": "https://i.ytimg.com/vi/yt_short_9/hqdefault.jpg"}]}
                }
              }
            ]
          }
        }
        """.trimIndent()
      ).jsonObject

    val extracted = YouTubePublicFeedService.extractVideosFromJson(innerTubeJson)
    assertEquals(2, extracted.size)
    assertEquals("yt_home_1", extracted[0].id)
    assertEquals("UCVHFbqXqoYvEWM1Ddxl0QDg", extracted[0].channelId)
    assertEquals(615, extracted[0].durationSeconds)
    assertEquals("yt_short_9", extracted[1].id)
    assertTrue(extracted[1].isShort)
  }

  @Test
  fun `download quality options cover 360p through 4K and WatchLaterEntity preserves metadata`() =
    runTest {
      val qualities = com.example.data.preferences.VideoQuality.entries.map { it.heightPx }
      assertEquals(listOf(2160, 1440, 1080, 720, 480, 360), qualities)

      val option4k =
        com.example.data.newpipe.DownloadQualityOption(
          quality = com.example.data.preferences.VideoQuality.Q2160P,
          available = true,
          estimatedBitrateKbps = 16000,
          containerLabel = "WEBM",
        )
      assertTrue(option4k.available)
      assertEquals("WEBM", option4k.containerLabel)

      val wl =
        com.example.data.local.WatchLaterEntity(
          videoId = "wl_vid_1",
          title = "Watch Later Test Video",
          channelId = "UC_TEST",
          channelTitle = "Test Creator",
          channelAvatarUrl = "https://example.com/a.jpg",
          thumbnailUrl = "https://i.ytimg.com/vi/wl_vid_1/hqdefault.jpg",
          durationText = "12:00",
          durationSeconds = 720,
          viewCountText = "50K views",
          publishedAtText = "3 days ago",
        )
      assertEquals("wl_vid_1", wl.videoId)
      assertEquals(720, wl.durationSeconds)
    }
}
