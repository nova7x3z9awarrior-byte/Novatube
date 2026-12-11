package com.example.data.preferences

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "velotube_settings")

enum class VideoQuality(val label: String, val heightPx: Int, val badge: String) {
  Q2160P("2160p (4K Ultra HD)", 2160, "4K"),
  Q1440P("1440p (2K QHD)", 1440, "2K"),
  Q1080P("1080p (Full HD)", 1080, "FHD"),
  Q720P("720p (HD)", 720, "HD"),
  Q480P("480p (SD)", 480, "SD"),
  Q360P("360p (Data Saver)", 360, "360p"),
}

enum class AudioDownloadFormat(val label: String, val mimeType: String, val extension: String) {
  FLAC_LOSSLESS("FLAC Lossless (Best Quality)", "audio/flac", "flac")
}

@Immutable
data class UserPreferences(
  val rememberDownloadQuality: Boolean = false,
  val defaultVideoQuality: VideoQuality = VideoQuality.Q1080P,
  val defaultAudioFormat: AudioDownloadFormat = AudioDownloadFormat.FLAC_LOSSLESS,
  val wifiOnlyDownloads: Boolean = false,
  val autoplayNext: Boolean = true,
  val doubleTapSeekSeconds: Int = 10,
  val newVideoNotificationsEnabled: Boolean = true,
  val darkThemeEnabled: Boolean = true,
)

class AppPreferencesRepository(private val context: Context) {

  val preferencesFlow: Flow<UserPreferences> =
    context.dataStore.data.map { prefs ->
      val qualityName = prefs[KEY_DEFAULT_QUALITY] ?: VideoQuality.Q1080P.name
      val quality =
        VideoQuality.entries.firstOrNull { it.name == qualityName } ?: VideoQuality.Q1080P
      UserPreferences(
        rememberDownloadQuality = prefs[KEY_REMEMBER_DOWNLOAD] ?: false,
        defaultVideoQuality = quality,
        defaultAudioFormat = AudioDownloadFormat.FLAC_LOSSLESS,
        wifiOnlyDownloads = prefs[KEY_WIFI_ONLY] ?: false,
        autoplayNext = prefs[KEY_AUTOPLAY] ?: true,
        doubleTapSeekSeconds = prefs[KEY_DOUBLE_TAP_SEEK] ?: 10,
        newVideoNotificationsEnabled = prefs[KEY_NOTIFICATIONS_ENABLED] ?: true,
        darkThemeEnabled = prefs[KEY_DARK_THEME] ?: true,
      )
    }

  suspend fun setRememberDownloadQuality(enabled: Boolean) {
    context.dataStore.edit { it[KEY_REMEMBER_DOWNLOAD] = enabled }
  }

  suspend fun setDefaultVideoQuality(quality: VideoQuality) {
    context.dataStore.edit { it[KEY_DEFAULT_QUALITY] = quality.name }
  }

  suspend fun setWifiOnlyDownloads(enabled: Boolean) {
    context.dataStore.edit { it[KEY_WIFI_ONLY] = enabled }
  }

  suspend fun setAutoplayNext(enabled: Boolean) {
    context.dataStore.edit { it[KEY_AUTOPLAY] = enabled }
  }

  suspend fun setDoubleTapSeekSeconds(seconds: Int) {
    context.dataStore.edit { it[KEY_DOUBLE_TAP_SEEK] = seconds }
  }

  suspend fun setNewVideoNotificationsEnabled(enabled: Boolean) {
    context.dataStore.edit { it[KEY_NOTIFICATIONS_ENABLED] = enabled }
  }

  suspend fun setDarkThemeEnabled(enabled: Boolean) {
    context.dataStore.edit { it[KEY_DARK_THEME] = enabled }
  }

  private companion object {
    val KEY_REMEMBER_DOWNLOAD = booleanPreferencesKey("remember_download_quality")
    val KEY_DEFAULT_QUALITY = stringPreferencesKey("default_video_quality")
    val KEY_WIFI_ONLY = booleanPreferencesKey("wifi_only_downloads")
    val KEY_AUTOPLAY = booleanPreferencesKey("autoplay_next")
    val KEY_DOUBLE_TAP_SEEK = intPreferencesKey("double_tap_seek_seconds")
    val KEY_NOTIFICATIONS_ENABLED = booleanPreferencesKey("new_video_notifications_enabled")
    val KEY_DARK_THEME = booleanPreferencesKey("dark_theme_enabled")
  }
}
