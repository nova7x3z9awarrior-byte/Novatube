package com.example.data.local

import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class VeloTubeBackupPayload(
  val version: Int = 1,
  val exportedAtMillis: Long = System.currentTimeMillis(),
  val subscriptions: List<BackupSubscriptionItem> = emptyList(),
  val watchHistory: List<BackupWatchHistoryItem> = emptyList(),
)

@Serializable
data class BackupSubscriptionItem(
  val channelId: String,
  val title: String,
  val avatarUrl: String = "",
  val subscribedAtMillis: Long = System.currentTimeMillis(),
)

@Serializable
data class BackupWatchHistoryItem(
  val videoId: String,
  val title: String,
  val channelName: String = "",
  val thumbnailUrl: String = "",
  val durationText: String = "",
  val positionMillis: Long = 0L,
  val watchedAtMillis: Long = System.currentTimeMillis(),
)

data class BackupImportSummary(
  val importedSubscriptions: Int,
  val importedWatchHistory: Int,
  val detectedFormat: String = "JSON",
)

/**
 * Supports VeloTube JSON export/import, CSV subscriptions export,
 * NewPipe/LibreTube JSON import, and Google Takeout CSV/JSON import
 * (local-only; never claims to sync watch history back to Google servers).
 */
class BackupManager(
  private val subscriptionDao: LocalSubscriptionDao,
  private val watchHistoryDao: WatchHistoryDao,
) {
  private val json = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  suspend fun exportJson(): Pair<String, BackupImportSummary> {
    val subs = subscriptionDao.getAll()
    val history = watchHistoryDao.getAll()
    val payload =
      VeloTubeBackupPayload(
        version = 1,
        exportedAtMillis = System.currentTimeMillis(),
        subscriptions =
          subs.map {
            BackupSubscriptionItem(
              channelId = it.channelId,
              title = it.title,
              avatarUrl = it.avatarUrl,
              subscribedAtMillis = it.subscribedAtMillis,
            )
          },
        watchHistory =
          history.map {
            BackupWatchHistoryItem(
              videoId = it.videoId,
              title = it.title,
              channelName = it.channelName,
              thumbnailUrl = it.thumbnailUrl,
              durationText = it.durationText,
              positionMillis = it.positionMillis,
              watchedAtMillis = it.watchedAtMillis,
            )
          },
      )
    return json.encodeToString(payload) to
      BackupImportSummary(
        importedSubscriptions = subs.size,
        importedWatchHistory = history.size,
        detectedFormat = "VeloTube JSON",
      )
  }

  suspend fun exportSubscriptionsCsv(): Pair<String, BackupImportSummary> {
    val subs = subscriptionDao.getAll()
    val sb = StringBuilder()
    sb.append("Channel Id,Channel Url,Channel Title\n")
    subs.forEach { sub ->
      val url = "https://www.youtube.com/channel/${sub.channelId}"
      sb.append(escapeCsv(sub.channelId))
        .append(',')
        .append(escapeCsv(url))
        .append(',')
        .append(escapeCsv(sub.title))
        .append('\n')
    }
    return sb.toString() to
      BackupImportSummary(
        importedSubscriptions = subs.size,
        importedWatchHistory = 0,
        detectedFormat = "CSV",
      )
  }

  suspend fun importJson(rawContent: String, replaceExisting: Boolean): Result<BackupImportSummary> =
    importAutoDetect(rawContent, replaceExisting)

  suspend fun importAutoDetect(
    rawContent: String,
    replaceExisting: Boolean,
  ): Result<BackupImportSummary> {
    return runCatching {
      val trimmed = rawContent.trim().trimStart('\uFEFF')
      require(trimmed.isNotEmpty()) { "Backup file is empty." }

      val (parsed, formatLabel) =
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
          parseFlexibleJson(trimmed)
        } else {
          parseSubscriptionsCsv(trimmed) to "Google Takeout / Subscriptions CSV"
        }

      if (parsed.subscriptions.isEmpty() && parsed.watchHistory.isEmpty()) {
        throw IllegalArgumentException(
          "No subscriptions or watch history entries found in this file."
        )
      }

      if (replaceExisting) {
        if (parsed.subscriptions.isNotEmpty()) subscriptionDao.deleteAll()
        if (parsed.watchHistory.isNotEmpty()) watchHistoryDao.clearAll()
      }

      val subEntities =
        parsed.subscriptions
          .filter { it.channelId.isNotBlank() }
          .distinctBy { it.channelId }
          .map {
            LocalSubscriptionEntity(
              channelId = it.channelId,
              title = it.title.ifBlank { it.channelId },
              avatarUrl = it.avatarUrl,
              subscribedAtMillis = it.subscribedAtMillis,
            )
          }

      val historyEntities =
        parsed.watchHistory
          .filter { it.videoId.isNotBlank() }
          .distinctBy { it.videoId }
          .map {
            WatchHistoryEntity(
              videoId = it.videoId,
              title = it.title.ifBlank { "YouTube Video" },
              channelName = it.channelName,
              thumbnailUrl =
                it.thumbnailUrl.ifBlank { "https://i.ytimg.com/vi/${it.videoId}/hqdefault.jpg" },
              durationText = it.durationText,
              positionMillis = it.positionMillis,
              watchedAtMillis = it.watchedAtMillis,
            )
          }

      if (subEntities.isNotEmpty()) subscriptionDao.upsertAll(subEntities)
      if (historyEntities.isNotEmpty()) watchHistoryDao.upsertAll(historyEntities)

      BackupImportSummary(
        importedSubscriptions = subEntities.size,
        importedWatchHistory = historyEntities.size,
        detectedFormat = formatLabel,
      )
    }
  }

  private fun parseFlexibleJson(raw: String): Pair<VeloTubeBackupPayload, String> {
    val native = runCatching { json.decodeFromString<VeloTubeBackupPayload>(raw) }.getOrNull()
    if (native != null && (native.subscriptions.isNotEmpty() || native.watchHistory.isNotEmpty())) {
      return native to "VeloTube JSON"
    }

    val element = json.parseToJsonElement(raw)
    val now = System.currentTimeMillis()
    val subs = mutableListOf<BackupSubscriptionItem>()
    val history = mutableListOf<BackupWatchHistoryItem>()
    var detected = "JSON"

    fun parseSubArray(arr: JsonArray) {
      arr.forEach { el ->
        val obj = el as? JsonObject ?: return@forEach
        val rawUrl =
          obj["url"]?.jsonPrimitive?.contentOrNull
            ?: obj["Channel Url"]?.jsonPrimitive?.contentOrNull
            ?: ""
        val channelId =
          obj["channelId"]?.jsonPrimitive?.contentOrNull
            ?: obj["channel_id"]?.jsonPrimitive?.contentOrNull
            ?: obj["Channel Id"]?.jsonPrimitive?.contentOrNull
            ?: extractChannelIdFromUrl(rawUrl)
        val title =
          obj["title"]?.jsonPrimitive?.contentOrNull
            ?: obj["name"]?.jsonPrimitive?.contentOrNull
            ?: obj["Channel Title"]?.jsonPrimitive?.contentOrNull
            ?: channelId
        val avatar =
          obj["avatarUrl"]?.jsonPrimitive?.contentOrNull
            ?: obj["avatar"]?.jsonPrimitive?.contentOrNull
            ?: ""
        if (channelId.isNotBlank()) {
          subs +=
            BackupSubscriptionItem(
              channelId = channelId,
              title = title,
              avatarUrl = avatar,
              subscribedAtMillis = now,
            )
        }
      }
    }

    fun tryParseTakeoutHistoryArray(arr: JsonArray): Boolean {
      var foundTakeout = false
      arr.forEach { el ->
        val obj = el as? JsonObject ?: return@forEach
        val titleUrl = obj["titleUrl"]?.jsonPrimitive?.contentOrNull
        if (!titleUrl.isNullOrBlank()) {
          val vid = extractVideoIdFromUrl(titleUrl)
          if (!vid.isNullOrBlank()) {
            foundTakeout = true
            val rawTitle = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val cleanTitle =
              rawTitle.removePrefix("Watched ").trim().ifBlank { "YouTube Video" }
            val channelName =
              (obj["subtitles"] as? JsonArray)
                ?.firstOrNull()
                ?.let { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull }
                .orEmpty()
            val watchedAt =
              obj["time"]?.jsonPrimitive?.contentOrNull?.let { iso ->
                runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
              } ?: now
            history +=
              BackupWatchHistoryItem(
                videoId = vid,
                title = cleanTitle,
                channelName = channelName,
                watchedAtMillis = watchedAt,
              )
          }
        }
      }
      return foundTakeout
    }

    when (element) {
      is JsonArray -> {
        if (tryParseTakeoutHistoryArray(element)) {
          detected = "Google Takeout Watch History JSON"
        } else {
          parseSubArray(element)
          detected = "NewPipe / Subscriptions JSON"
        }
      }
      is JsonObject -> {
        element["subscriptions"]?.let {
          if (it is JsonArray) {
            parseSubArray(it)
            detected = "NewPipe / Subscriptions JSON"
          }
        }
        element["watchHistory"]?.jsonArray?.forEach { el ->
          val obj = el as? JsonObject ?: return@forEach
          val videoId =
            obj["videoId"]?.jsonPrimitive?.contentOrNull
              ?: obj["id"]?.jsonPrimitive?.contentOrNull
              ?: return@forEach
          history +=
            BackupWatchHistoryItem(
              videoId = videoId,
              title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "YouTube Video",
              channelName = obj["channelName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
              thumbnailUrl = obj["thumbnailUrl"]?.jsonPrimitive?.contentOrNull.orEmpty(),
              durationText = obj["durationText"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }
      }
      else -> Unit
    }

    return VeloTubeBackupPayload(subscriptions = subs, watchHistory = history) to detected
  }

  private fun parseSubscriptionsCsv(rawCsv: String): VeloTubeBackupPayload {
    val lines =
      rawCsv
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .toList()
    if (lines.isEmpty()) return VeloTubeBackupPayload()

    val now = System.currentTimeMillis()
    val subs = mutableListOf<BackupSubscriptionItem>()
    val firstCols = parseCsvLine(lines.first()).map { it.trim().lowercase() }
    val hasHeader =
      firstCols.any { it.contains("channel id") || it.contains("channel url") || it == "id" }

    val idCol = firstCols.indexOfFirst { it == "channel id" || it == "channel_id" || it == "id" }.let {
      if (it >= 0) it else 0
    }
    val urlCol = firstCols.indexOfFirst { it == "channel url" || it == "url" }.let {
      if (it >= 0) it else 1
    }
    val titleCol =
      firstCols.indexOfFirst { it == "channel title" || it == "title" || it == "name" }.let {
        if (it >= 0) it else 2
      }

    val startIdx = if (hasHeader) 1 else 0
    for (i in startIdx until lines.size) {
      val cols = parseCsvLine(lines[i])
      if (cols.isEmpty()) continue
      val rawId = cols.getOrNull(idCol).orEmpty().trim()
      val rawUrl = cols.getOrNull(urlCol).orEmpty().trim()
      val rawTitle = cols.getOrNull(titleCol).orEmpty().trim()

      val channelId = rawId.ifBlank { extractChannelIdFromUrl(rawUrl) }
      if (channelId.isNotBlank()) {
        subs +=
          BackupSubscriptionItem(
            channelId = channelId,
            title = rawTitle.ifBlank { channelId },
            avatarUrl = "",
            subscribedAtMillis = now,
          )
      }
    }
    return VeloTubeBackupPayload(subscriptions = subs)
  }

  companion object {
    internal fun escapeCsv(value: String): String {
      val needsQuotes =
        value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
      if (!needsQuotes) return value
      return "\"${value.replace("\"", "\"\"")}\""
    }

    internal fun parseCsvLine(line: String): List<String> {
      val out = mutableListOf<String>()
      val current = StringBuilder()
      var inQuotes = false
      var i = 0
      while (i < line.length) {
        val ch = line[i]
        when {
          ch == '"' -> {
            if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
              current.append('"')
              i++
            } else {
              inQuotes = !inQuotes
            }
          }
          ch == ',' && !inQuotes -> {
            out += current.toString()
            current.clear()
          }
          else -> current.append(ch)
        }
        i++
      }
      out += current.toString()
      return out
    }

    private fun extractChannelIdFromUrl(url: String): String {
      val idx = url.indexOf("/channel/")
      if (idx >= 0) {
        return url.substring(idx + 9).substringBefore('/').substringBefore('?').trim()
      }
      return ""
    }

    private fun extractVideoIdFromUrl(url: String): String? {
      val vIdx = url.indexOf("v=")
      if (vIdx >= 0) {
        return url.substring(vIdx + 2).substringBefore('&').substringBefore('#').takeIf { it.isNotBlank() }
      }
      val shortsIdx = url.indexOf("/shorts/")
      if (shortsIdx >= 0) {
        return url.substring(shortsIdx + 8).substringBefore('?').substringBefore('/').takeIf { it.isNotBlank() }
      }
      val youtuIdx = url.indexOf("youtu.be/")
      if (youtuIdx >= 0) {
        return url.substring(youtuIdx + 9).substringBefore('?').substringBefore('/').takeIf { it.isNotBlank() }
      }
      return null
    }
  }
}
