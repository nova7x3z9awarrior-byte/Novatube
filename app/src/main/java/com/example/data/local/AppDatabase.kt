package com.example.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Immutable
@Entity(tableName = "downloaded_media")
data class DownloadedMediaEntity(
  @PrimaryKey val id: String,
  val videoId: String,
  val title: String,
  val channelName: String,
  val thumbnailUrl: String,
  val mediaUri: String,
  val fileName: String,
  val relativeFolder: String,
  val formatLabel: String,
  val isAudioOnly: Boolean,
  val isShort: Boolean,
  val durationText: String,
  val fileSizeBytes: Long,
  val status: String,
  val progressPercent: Int,
  val speedBytesPerSec: Long,
  val errorMessage: String? = null,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "notifications")
data class NotificationEntity(
  @PrimaryKey val id: String,
  val videoId: String,
  val channelName: String,
  val channelAvatarUrl: String,
  val title: String,
  val thumbnailUrl: String,
  val type: String,
  val isRead: Boolean = false,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "search_history")
data class SearchHistoryEntity(
  @PrimaryKey val query: String,
  val timestampMillis: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "watch_history")
data class WatchHistoryEntity(
  @PrimaryKey val videoId: String,
  val title: String,
  val channelName: String,
  val thumbnailUrl: String,
  val durationText: String,
  val positionMillis: Long,
  val watchedAtMillis: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "local_subscriptions")
data class LocalSubscriptionEntity(
  @PrimaryKey val channelId: String,
  val title: String,
  val avatarUrl: String = "",
  val subscribedAtMillis: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "watch_later")
data class WatchLaterEntity(
  @PrimaryKey val videoId: String,
  val title: String,
  val channelId: String,
  val channelTitle: String,
  val channelAvatarUrl: String,
  val thumbnailUrl: String,
  val durationText: String,
  val durationSeconds: Int,
  val viewCountText: String,
  val publishedAtText: String,
  val addedAtMillis: Long = System.currentTimeMillis(),
)

@Dao
interface DownloadedMediaDao {
  @Query("SELECT * FROM downloaded_media ORDER BY createdAtMillis DESC")
  fun observeAll(): Flow<List<DownloadedMediaEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(item: DownloadedMediaEntity)

  @Query("SELECT * FROM downloaded_media WHERE id = :id LIMIT 1")
  suspend fun getById(id: String): DownloadedMediaEntity?

  @Query("DELETE FROM downloaded_media WHERE id = :id")
  suspend fun deleteById(id: String)
}

@Dao
interface NotificationDao {
  @Query("SELECT * FROM notifications ORDER BY createdAtMillis DESC LIMIT 60")
  fun observeAll(): Flow<List<NotificationEntity>>

  @Query("SELECT COUNT(*) FROM notifications WHERE isRead = 0")
  fun observeUnreadCount(): Flow<Int>

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertAllIgnore(items: List<NotificationEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(item: NotificationEntity)

  @Query("UPDATE notifications SET isRead = 1")
  suspend fun markAllRead()

  @Query("DELETE FROM notifications")
  suspend fun clearAll()
}

@Dao
interface SearchHistoryDao {
  @Query("SELECT * FROM search_history ORDER BY timestampMillis DESC LIMIT 15")
  fun observeRecent(): Flow<List<SearchHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entry: SearchHistoryEntity)

  @Query("DELETE FROM search_history WHERE `query` = :query")
  suspend fun delete(query: String)

  @Query("DELETE FROM search_history")
  suspend fun clearAll()
}

@Dao
interface WatchHistoryDao {
  @Query("SELECT * FROM watch_history ORDER BY watchedAtMillis DESC LIMIT 250")
  fun observeAll(): Flow<List<WatchHistoryEntity>>

  @Query("SELECT * FROM watch_history ORDER BY watchedAtMillis DESC LIMIT 500")
  suspend fun getAll(): List<WatchHistoryEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(item: WatchHistoryEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(items: List<WatchHistoryEntity>)

  @Query("DELETE FROM watch_history WHERE videoId = :videoId")
  suspend fun deleteById(videoId: String)

  @Query("DELETE FROM watch_history")
  suspend fun clearAll()
}

@Dao
interface LocalSubscriptionDao {
  @Query("SELECT * FROM local_subscriptions ORDER BY subscribedAtMillis DESC")
  fun observeAll(): Flow<List<LocalSubscriptionEntity>>

  @Query("SELECT * FROM local_subscriptions ORDER BY subscribedAtMillis DESC")
  suspend fun getAll(): List<LocalSubscriptionEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(item: LocalSubscriptionEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(items: List<LocalSubscriptionEntity>)

  @Query("DELETE FROM local_subscriptions WHERE channelId = :channelId")
  suspend fun deleteByChannelId(channelId: String)

  @Query("DELETE FROM local_subscriptions")
  suspend fun deleteAll()
}

@Dao
interface WatchLaterDao {
  @Query("SELECT * FROM watch_later ORDER BY addedAtMillis DESC")
  fun observeAll(): Flow<List<WatchLaterEntity>>

  @Query("SELECT * FROM watch_later ORDER BY addedAtMillis DESC")
  suspend fun getAll(): List<WatchLaterEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(item: WatchLaterEntity)

  @Query("DELETE FROM watch_later WHERE videoId = :videoId")
  suspend fun deleteById(videoId: String)

  @Query("DELETE FROM watch_later")
  suspend fun clearAll()
}

@Database(
  entities =
    [
      DownloadedMediaEntity::class,
      NotificationEntity::class,
      SearchHistoryEntity::class,
      WatchHistoryEntity::class,
      LocalSubscriptionEntity::class,
      WatchLaterEntity::class,
    ],
  version = 3,
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun downloadedMediaDao(): DownloadedMediaDao
  abstract fun notificationDao(): NotificationDao
  abstract fun searchHistoryDao(): SearchHistoryDao
  abstract fun watchHistoryDao(): WatchHistoryDao
  abstract fun localSubscriptionDao(): LocalSubscriptionDao
  abstract fun watchLaterDao(): WatchLaterDao

  companion object {
    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `local_subscriptions` (
              `channelId` TEXT NOT NULL,
              `title` TEXT NOT NULL,
              `avatarUrl` TEXT NOT NULL,
              `subscribedAtMillis` INTEGER NOT NULL,
              PRIMARY KEY(`channelId`)
            )
            """.trimIndent()
          )
        }
      }

    val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `watch_later` (
              `videoId` TEXT NOT NULL,
              `title` TEXT NOT NULL,
              `channelId` TEXT NOT NULL,
              `channelTitle` TEXT NOT NULL,
              `channelAvatarUrl` TEXT NOT NULL,
              `thumbnailUrl` TEXT NOT NULL,
              `durationText` TEXT NOT NULL,
              `durationSeconds` INTEGER NOT NULL,
              `viewCountText` TEXT NOT NULL,
              `publishedAtText` TEXT NOT NULL,
              `addedAtMillis` INTEGER NOT NULL,
              PRIMARY KEY(`videoId`)
            )
            """.trimIndent()
          )
        }
      }

    fun build(context: Context): AppDatabase =
      Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "velotube.db")
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()
  }
}
