package com.example.data.api

import com.example.data.local.LocalSubscriptionEntity
import com.example.data.local.WatchHistoryEntity

/**
 * Custom VeloTube Recommendation Engine.
 * Blends local/account subscriptions, watch history signals, trending candidates,
 * and topic diversity without requiring sign-in.
 */
object RecommendationEngine {

  data class ScoredCandidate(
    val video: VideoItem,
    val score: Double,
  )

  fun rankRecommendations(
    candidates: List<VideoItem>,
    subscriptions: List<LocalSubscriptionEntity>,
    watchHistory: List<WatchHistoryEntity>,
    category: String = "All",
    maxResults: Int = 40,
  ): List<VideoItem> {
    if (candidates.isEmpty()) return emptyList()

    val subChannelIds = subscriptions.mapTo(HashSet()) { it.channelId }
    val historyVideoIds = watchHistory.mapTo(HashSet()) { it.videoId }
    val historyChannels =
      watchHistory
        .mapNotNull { it.channelName.trim().lowercase().takeIf { name -> name.isNotBlank() } }
        .toSet()
    val historyKeywords =
      watchHistory
        .take(12)
        .flatMap { it.title.lowercase().split(Regex("[^a-z0-9]+")) }
        .filter { it.length >= 4 }
        .groupingBy { it }
        .eachCount()

    val uniqueCandidates = candidates.filter { it.id.isNotBlank() }.distinctBy { it.id }

    val scored =
      uniqueCandidates.mapIndexed { index, item ->
        var score = 100.0 - (index * 0.5)

        // 1. Subscribed channel affinity
        if (item.channelId in subChannelIds) {
          score += 55.0
        }

        // 2. Watch history channel & topic affinity
        val chLower = item.channelTitle.trim().lowercase()
        if (chLower in historyChannels) {
          score += 28.0
        }
        val titleTokens = item.title.lowercase().split(Regex("[^a-z0-9]+"))
        var keywordBoost = 0.0
        titleTokens.forEach { tok ->
          val count = historyKeywords[tok] ?: 0
          if (count > 0) keywordBoost += minOf(count * 4.0, 14.0)
        }
        score += minOf(keywordBoost, 32.0)

        // 3. Category matching affinity
        if (category != "All" && category != "New to you") {
          if (item.title.contains(category, ignoreCase = true) ||
            (category == "Music" && item.isMusic)
          ) {
            score += 20.0
          }
        }

        // 4. Prefer fresh unwatched videos over already watched ones
        if (item.id in historyVideoIds) {
          score -= 45.0
        }

        // 5. Duration & richness preference (non-empty metadata)
        if (item.viewCountText.isNotBlank()) score += 4.0
        if (item.thumbnailUrl.isNotBlank()) score += 3.0

        ScoredCandidate(item, score)
      }

    // Channel-diversity pass so no single channel monopolizes top 6 slots
    val sorted = scored.sortedByDescending { it.score }
    val finalFeed = mutableListOf<VideoItem>()
    val perChannelCount = HashMap<String, Int>()
    val deferred = mutableListOf<VideoItem>()

    for (entry in sorted) {
      val key = entry.video.channelId.ifBlank { entry.video.channelTitle }
      val seenFromChannel = perChannelCount[key] ?: 0
      if (seenFromChannel < 2) {
        finalFeed += entry.video
        perChannelCount[key] = seenFromChannel + 1
      } else {
        deferred += entry.video
      }
      if (finalFeed.size >= maxResults) break
    }

    if (finalFeed.size < maxResults && deferred.isNotEmpty()) {
      for (extra in deferred) {
        finalFeed += extra
        if (finalFeed.size >= maxResults) break
      }
    }

    return finalFeed
  }
}
