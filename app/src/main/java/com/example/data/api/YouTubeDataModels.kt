package com.example.data.api

import androidx.compose.runtime.Immutable
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@Immutable
data class VideoItem(
  val id: String,
  val title: String,
  val channelId: String,
  val channelTitle: String,
  val channelAvatarUrl: String,
  val thumbnailUrl: String,
  val durationText: String,
  val durationSeconds: Int,
  val viewCountText: String,
  val publishedAtText: String,
  val description: String,
  val likeCountText: String,
  val commentCountText: String,
  val isShort: Boolean = false,
  val isMusic: Boolean = false,
  val streamUrl: String? = null,
  val audioStreamUrl: String? = null,
) {
  val metadataSubtitle: String =
    listOf(channelTitle, viewCountText, publishedAtText)
      .filter { it.isNotBlank() }
      .joinToString(" • ")
}

@Immutable
data class SubscriptionChannel(
  val subscriptionId: String,
  val channelId: String,
  val title: String,
  val avatarUrl: String,
  val uploadsPlaylistId: String? = null,
  val hasNewVideos: Boolean = false,
)

@Immutable
data class CommentItem(
  val id: String,
  val authorName: String,
  val authorAvatarUrl: String,
  val text: String,
  val likeCount: Long,
  val publishedAtText: String,
  val replyCount: Int,
  val isPinned: Boolean = false,
  val isCreatorHearted: Boolean = false,
)

// --- Moshi DTOs for YouTube Data API v3 ---

@JsonClass(generateAdapter = true)
data class YtSubscriptionsResponse(
  @Json(name = "items") val items: List<YtSubscriptionItem> = emptyList(),
  @Json(name = "nextPageToken") val nextPageToken: String? = null,
)

@JsonClass(generateAdapter = true)
data class YtSubscriptionItem(
  @Json(name = "id") val id: String,
  @Json(name = "snippet") val snippet: YtSubscriptionSnippet,
)

@JsonClass(generateAdapter = true)
data class YtSubscriptionSnippet(
  @Json(name = "title") val title: String,
  @Json(name = "resourceId") val resourceId: YtResourceId,
  @Json(name = "thumbnails") val thumbnails: YtThumbnails? = null,
)

@JsonClass(generateAdapter = true)
data class YtResourceId(
  @Json(name = "channelId") val channelId: String? = null,
  @Json(name = "videoId") val videoId: String? = null,
)

@JsonClass(generateAdapter = true)
data class YtChannelsResponse(
  @Json(name = "items") val items: List<YtChannelItem> = emptyList()
)

@JsonClass(generateAdapter = true)
data class YtChannelItem(
  @Json(name = "id") val id: String,
  @Json(name = "snippet") val snippet: YtChannelSnippet,
  @Json(name = "contentDetails") val contentDetails: YtChannelContentDetails? = null,
  @Json(name = "statistics") val statistics: YtChannelStatistics? = null,
)

@JsonClass(generateAdapter = true)
data class YtChannelSnippet(
  @Json(name = "title") val title: String,
  @Json(name = "thumbnails") val thumbnails: YtThumbnails? = null,
)

@JsonClass(generateAdapter = true)
data class YtChannelContentDetails(
  @Json(name = "relatedPlaylists") val relatedPlaylists: YtRelatedPlaylists? = null
)

@JsonClass(generateAdapter = true)
data class YtRelatedPlaylists(@Json(name = "uploads") val uploads: String? = null)

@JsonClass(generateAdapter = true)
data class YtChannelStatistics(
  @Json(name = "subscriberCount") val subscriberCount: String? = null
)

@JsonClass(generateAdapter = true)
data class YtVideosResponse(
  @Json(name = "items") val items: List<YtVideoItem> = emptyList(),
  @Json(name = "nextPageToken") val nextPageToken: String? = null,
)

@JsonClass(generateAdapter = true)
data class YtVideoItem(
  @Json(name = "id") val id: String,
  @Json(name = "snippet") val snippet: YtVideoSnippet,
  @Json(name = "contentDetails") val contentDetails: YtVideoContentDetails? = null,
  @Json(name = "statistics") val statistics: YtVideoStatistics? = null,
)

@JsonClass(generateAdapter = true)
data class YtVideoSnippet(
  @Json(name = "title") val title: String,
  @Json(name = "description") val description: String = "",
  @Json(name = "channelId") val channelId: String = "",
  @Json(name = "channelTitle") val channelTitle: String = "",
  @Json(name = "publishedAt") val publishedAt: String = "",
  @Json(name = "categoryId") val categoryId: String? = null,
  @Json(name = "thumbnails") val thumbnails: YtThumbnails? = null,
)

@JsonClass(generateAdapter = true)
data class YtVideoContentDetails(@Json(name = "duration") val duration: String? = null)

@JsonClass(generateAdapter = true)
data class YtVideoStatistics(
  @Json(name = "viewCount") val viewCount: String? = null,
  @Json(name = "likeCount") val likeCount: String? = null,
  @Json(name = "commentCount") val commentCount: String? = null,
)

@JsonClass(generateAdapter = true)
data class YtSearchResponse(
  @Json(name = "items") val items: List<YtSearchItem> = emptyList(),
  @Json(name = "nextPageToken") val nextPageToken: String? = null,
)

@JsonClass(generateAdapter = true)
data class YtSearchItem(
  @Json(name = "id") val id: YtSearchId,
  @Json(name = "snippet") val snippet: YtVideoSnippet,
)

@JsonClass(generateAdapter = true)
data class YtSearchId(
  @Json(name = "kind") val kind: String? = null,
  @Json(name = "videoId") val videoId: String? = null,
  @Json(name = "channelId") val channelId: String? = null,
)

@JsonClass(generateAdapter = true)
data class YtPlaylistItemsResponse(
  @Json(name = "items") val items: List<YtPlaylistItem> = emptyList()
)

@JsonClass(generateAdapter = true)
data class YtPlaylistItem(
  @Json(name = "id") val id: String,
  @Json(name = "snippet") val snippet: YtPlaylistSnippet,
  @Json(name = "contentDetails") val contentDetails: YtPlaylistContentDetails? = null,
)

@JsonClass(generateAdapter = true)
data class YtPlaylistSnippet(
  @Json(name = "title") val title: String,
  @Json(name = "description") val description: String = "",
  @Json(name = "channelId") val channelId: String = "",
  @Json(name = "channelTitle") val channelTitle: String = "",
  @Json(name = "publishedAt") val publishedAt: String = "",
  @Json(name = "thumbnails") val thumbnails: YtThumbnails? = null,
  @Json(name = "resourceId") val resourceId: YtResourceId? = null,
)

@JsonClass(generateAdapter = true)
data class YtPlaylistContentDetails(@Json(name = "videoId") val videoId: String? = null)

@JsonClass(generateAdapter = true)
data class YtCommentThreadsResponse(
  @Json(name = "items") val items: List<YtCommentThreadItem> = emptyList(),
  @Json(name = "nextPageToken") val nextPageToken: String? = null,
)

@JsonClass(generateAdapter = true)
data class YtCommentThreadItem(
  @Json(name = "id") val id: String,
  @Json(name = "snippet") val snippet: YtCommentThreadSnippet,
)

@JsonClass(generateAdapter = true)
data class YtCommentThreadSnippet(
  @Json(name = "topLevelComment") val topLevelComment: YtComment,
  @Json(name = "totalReplyCount") val totalReplyCount: Int = 0,
)

@JsonClass(generateAdapter = true)
data class YtComment(
  @Json(name = "id") val id: String,
  @Json(name = "snippet") val snippet: YtCommentSnippet,
)

@JsonClass(generateAdapter = true)
data class YtCommentSnippet(
  @Json(name = "authorDisplayName") val authorDisplayName: String = "YouTube User",
  @Json(name = "authorProfileImageUrl") val authorProfileImageUrl: String = "",
  @Json(name = "textDisplay") val textDisplay: String = "",
  @Json(name = "textOriginal") val textOriginal: String = "",
  @Json(name = "likeCount") val likeCount: Long = 0L,
  @Json(name = "publishedAt") val publishedAt: String = "",
)

@JsonClass(generateAdapter = true)
data class YtThumbnails(
  @Json(name = "maxres") val maxres: YtThumb? = null,
  @Json(name = "high") val high: YtThumb? = null,
  @Json(name = "medium") val medium: YtThumb? = null,
  @Json(name = "default") val defaultThumb: YtThumb? = null,
) {
  fun bestUrl(): String =
    maxres?.url ?: high?.url ?: medium?.url ?: defaultThumb?.url ?: ""
}

@JsonClass(generateAdapter = true)
data class YtThumb(@Json(name = "url") val url: String)

@JsonClass(generateAdapter = true)
data class YtCommentInsertBody(@Json(name = "snippet") val snippet: YtCommentInsertSnippet)

@JsonClass(generateAdapter = true)
data class YtCommentInsertSnippet(
  @Json(name = "videoId") val videoId: String,
  @Json(name = "topLevelComment") val topLevelComment: YtTopLevelCommentInput,
)

@JsonClass(generateAdapter = true)
data class YtTopLevelCommentInput(@Json(name = "snippet") val snippet: YtTextOriginalInput)

@JsonClass(generateAdapter = true)
data class YtTextOriginalInput(@Json(name = "textOriginal") val textOriginal: String)

@JsonClass(generateAdapter = true)
data class YtSubscriptionInsertBody(
  @Json(name = "snippet") val snippet: YtSubscriptionInsertSnippet
)

@JsonClass(generateAdapter = true)
data class YtSubscriptionInsertSnippet(@Json(name = "resourceId") val resourceId: YtChannelResourceId)

@JsonClass(generateAdapter = true)
data class YtChannelResourceId(
  @Json(name = "kind") val kind: String = "youtube#channel",
  @Json(name = "channelId") val channelId: String,
)
