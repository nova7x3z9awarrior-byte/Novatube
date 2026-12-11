package com.example

import android.app.Application
import android.graphics.Bitmap
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.notifications.SubscriptionSyncWorker
import com.example.di.AppContainer

class VeloTubeApp : Application(), ImageLoaderFactory {

  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
    SubscriptionSyncWorker.schedule(this)
  }

  override fun newImageLoader(): ImageLoader {
    val isEmulator =
      Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
        Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
        Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
        Build.MODEL.contains("Emulator", ignoreCase = true)

    return ImageLoader.Builder(this)
      .okHttpClient(container.okHttpClient)
      .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.30).build() }
      .diskCache {
        DiskCache.Builder()
          .directory(cacheDir.resolve("coil_image_cache"))
          .maxSizeBytes(150L * 1024L * 1024L)
          .build()
      }
      .bitmapConfig(Bitmap.Config.RGB_565)
      .allowHardware(!isEmulator)
      .allowRgb565(true)
      .crossfade(false)
      .respectCacheHeaders(false)
      .build()
  }
}
