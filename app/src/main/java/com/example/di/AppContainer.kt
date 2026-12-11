package com.example.di

import android.content.Context
import com.example.auth.account.YouTubeAccountManager
import com.example.auth.api.BuildConfigOAuthConfigProvider
import com.example.auth.api.GoogleAuthServiceV2Engine
import com.example.auth.presenter.YTSignInPresenter
import com.example.auth.service.MobileSignInKeepaliveService
import com.example.auth.service.YouTubeSignInService
import com.example.auth.storage.AndroidKeystoreTokenCipher
import com.example.auth.storage.AuthTokenCache
import com.example.auth.storage.EncryptedAccountStore
import com.example.data.api.YouTubeDataApi
import com.example.data.api.YouTubePublicFeedService
import com.example.data.api.YouTubeRepository
import com.example.data.download.MediaDownloadManager
import com.example.data.local.AppDatabase
import com.example.data.local.BackupManager
import com.example.data.newpipe.NewPipeDownloader
import com.example.data.newpipe.YouTubeNewPipeService
import com.example.data.notifications.NotificationHelper
import com.example.data.preferences.AppPreferencesRepository
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

class AppContainer(context: Context) {

  private val appContext = context.applicationContext

  val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

  val json: Json = Json { ignoreUnknownKeys = true }

  val okHttpClient: OkHttpClient =
    OkHttpClient.Builder()
      .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(25, TimeUnit.SECONDS)
      .writeTimeout(15, TimeUnit.SECONDS)
      .build()

  val database: AppDatabase = AppDatabase.build(appContext)

  val preferencesRepository: AppPreferencesRepository = AppPreferencesRepository(appContext)

  val notificationHelper: NotificationHelper =
    NotificationHelper(appContext).apply { ensureChannels() }

  // --- 6-Layer NewTube-Architecture Authentication Stack ---
  private val tokenCipher = AndroidKeystoreTokenCipher()
  val authTokenCache = AuthTokenCache()
  private val accountStorage = EncryptedAccountStore(appContext, tokenCipher, json)
  private val oauthConfigProvider = BuildConfigOAuthConfigProvider()
  private val authServiceV2 = GoogleAuthServiceV2Engine(okHttpClient, json)

  val accountManager: YouTubeAccountManager =
    YouTubeAccountManager(
      storage = accountStorage,
      tokenCache = authTokenCache,
      authService = authServiceV2,
      configProvider = oauthConfigProvider,
      onClearAccountScopedCaches = {
        database.notificationDao().clearAll()
      },
    )

  private val signInService = YouTubeSignInService(authServiceV2, oauthConfigProvider)

  fun createSignInPresenter(): YTSignInPresenter =
    YTSignInPresenter(
      signInService = signInService,
      accountManager = accountManager,
      onStartKeepalive = { MobileSignInKeepaliveService.start(appContext) },
      onStopKeepalive = { MobileSignInKeepaliveService.stop(appContext) },
      onNotifySignInComplete = { accountTitle ->
        notificationHelper.showSignInCompletedNotification(accountTitle)
      },
    )

  // --- Anonymous Content & Stream Extraction Stack (NewPipeExtractor) ---
  val newPipeService: YouTubeNewPipeService =
    YouTubeNewPipeService(okHttpClient).also {
      NewPipeDownloader.ensureInitialized(okHttpClient)
    }

  val publicFeedService: YouTubePublicFeedService =
    YouTubePublicFeedService(okHttpClient, newPipeService)

  // --- Authenticated YouTube Data API v3 Stack ---
  private val retrofit: Retrofit =
    Retrofit.Builder()
      .baseUrl("https://www.googleapis.com/youtube/v3/")
      .client(okHttpClient)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()

  val youTubeDataApi: YouTubeDataApi = retrofit.create(YouTubeDataApi::class.java)

  val youTubeRepository: YouTubeRepository =
    YouTubeRepository(
      api = youTubeDataApi,
      accountManager = accountManager,
      publicFeedService = publicFeedService,
      newPipeService = newPipeService,
      localSubscriptionDao = database.localSubscriptionDao(),
      watchHistoryDao = database.watchHistoryDao(),
    )

  val backupManager: BackupManager =
    BackupManager(
      subscriptionDao = database.localSubscriptionDao(),
      watchHistoryDao = database.watchHistoryDao(),
    )

  val downloadManager: MediaDownloadManager =
    MediaDownloadManager(
      context = appContext,
      dao = database.downloadedMediaDao(),
      okHttpClient = okHttpClient,
      notificationHelper = notificationHelper,
      newPipeService = newPipeService,
    )
}
