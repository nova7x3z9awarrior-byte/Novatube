package com.example.data.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

interface YouTubeDataApi {

  @GET("subscriptions")
  suspend fun getMySubscriptions(
    @Header("Authorization") authorization: String,
    @Query("part") part: String = "snippet,contentDetails",
    @Query("mine") mine: Boolean = true,
    @Query("maxResults") maxResults: Int = 50,
    @Query("order") order: String = "relevance",
  ): Response<YtSubscriptionsResponse>

  @GET("channels")
  suspend fun getChannels(
    @Header("Authorization") authorization: String? = null,
    @Query("key") apiKey: String? = null,
    @Query("part") part: String = "snippet,contentDetails,statistics",
    @Query("id") ids: String,
  ): Response<YtChannelsResponse>

  @GET("playlistItems")
  suspend fun getPlaylistItems(
    @Header("Authorization") authorization: String? = null,
    @Query("key") apiKey: String? = null,
    @Query("part") part: String = "snippet,contentDetails",
    @Query("playlistId") playlistId: String,
    @Query("maxResults") maxResults: Int = 10,
  ): Response<YtPlaylistItemsResponse>

  @GET("videos")
  suspend fun getPopularVideos(
    @Header("Authorization") authorization: String? = null,
    @Query("key") apiKey: String? = null,
    @Query("part") part: String = "snippet,contentDetails,statistics",
    @Query("chart") chart: String = "mostPopular",
    @Query("regionCode") regionCode: String = "US",
    @Query("videoCategoryId") videoCategoryId: String? = null,
    @Query("maxResults") maxResults: Int = 25,
  ): Response<YtVideosResponse>

  @GET("videos")
  suspend fun getVideosByIds(
    @Header("Authorization") authorization: String? = null,
    @Query("key") apiKey: String? = null,
    @Query("part") part: String = "snippet,contentDetails,statistics",
    @Query("id") ids: String,
  ): Response<YtVideosResponse>

  @GET("videos")
  suspend fun getMyLikedVideos(
    @Header("Authorization") authorization: String,
    @Query("part") part: String = "snippet,contentDetails,statistics",
    @Query("myRating") myRating: String = "like",
    @Query("maxResults") maxResults: Int = 20,
  ): Response<YtVideosResponse>

  @GET("search")
  suspend fun search(
    @Header("Authorization") authorization: String? = null,
    @Query("key") apiKey: String? = null,
    @Query("part") part: String = "snippet",
    @Query("q") query: String,
    @Query("type") type: String = "video",
    @Query("videoCategoryId") videoCategoryId: String? = null,
    @Query("videoDuration") videoDuration: String? = null,
    @Query("order") order: String = "relevance",
    @Query("maxResults") maxResults: Int = 25,
  ): Response<YtSearchResponse>

  @GET("commentThreads")
  suspend fun getCommentThreads(
    @Header("Authorization") authorization: String? = null,
    @Query("key") apiKey: String? = null,
    @Query("part") part: String = "snippet,replies",
    @Query("videoId") videoId: String,
    @Query("order") order: String = "relevance",
    @Query("textFormat") textFormat: String = "plainText",
    @Query("maxResults") maxResults: Int = 30,
  ): Response<YtCommentThreadsResponse>

  @POST("commentThreads")
  suspend fun postCommentThread(
    @Header("Authorization") authorization: String,
    @Query("part") part: String = "snippet",
    @Body body: YtCommentInsertBody,
  ): Response<YtCommentThreadItem>

  @POST("videos/rate")
  suspend fun rateVideo(
    @Header("Authorization") authorization: String,
    @Query("id") videoId: String,
    @Query("rating") rating: String,
  ): Response<Unit>

  @POST("subscriptions")
  suspend fun subscribe(
    @Header("Authorization") authorization: String,
    @Query("part") part: String = "snippet",
    @Body body: YtSubscriptionInsertBody,
  ): Response<YtSubscriptionItem>

  @DELETE("subscriptions")
  suspend fun unsubscribe(
    @Header("Authorization") authorization: String,
    @Query("id") subscriptionId: String,
  ): Response<Unit>
}
