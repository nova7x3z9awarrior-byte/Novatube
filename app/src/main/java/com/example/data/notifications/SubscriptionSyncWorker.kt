package com.example.data.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.VeloTubeApp
import com.example.data.api.FeedLoadResult
import com.example.data.local.NotificationEntity
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

class SubscriptionSyncWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? VeloTubeApp ?: return Result.success()
    val prefs = app.container.preferencesRepository.preferencesFlow.first()
    if (!prefs.newVideoNotificationsEnabled) return Result.success()

    return when (val subsFeed = app.container.youTubeRepository.loadSubscriptionsFeed()) {
      is FeedLoadResult.Success -> {
        val (_, videos) = subsFeed.data
        val latest = videos.take(5)
        val entities =
          latest.map { v ->
            NotificationEntity(
              id = "new_${v.id}",
              videoId = v.id,
              channelName = v.channelTitle,
              channelAvatarUrl = v.channelAvatarUrl,
              title = v.title,
              thumbnailUrl = v.thumbnailUrl,
              type = "NEW_VIDEO",
            )
          }
        if (entities.isNotEmpty()) {
          app.container.database.notificationDao().insertAllIgnore(entities)
          val top = latest.first()
          app.container.notificationHelper.showNewVideoNotification(
            channelName = top.channelTitle,
            videoTitle = top.title,
            videoId = top.id,
          )
        }
        Result.success()
      }
      is FeedLoadResult.Error -> Result.retry()
      is FeedLoadResult.RequiresConfiguration -> Result.success()
    }
  }

  companion object {
    private const val WORK_NAME = "velotube_subscription_sync"

    fun schedule(context: Context) {
      runCatching {
        val request =
          PeriodicWorkRequestBuilder<SubscriptionSyncWorker>(30, TimeUnit.MINUTES)
            .setConstraints(
              Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()
        WorkManager.getInstance(context)
          .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
      }
    }
  }
}
