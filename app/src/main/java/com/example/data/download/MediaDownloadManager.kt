package com.example.data.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.api.VideoItem
import com.example.data.local.DownloadedMediaDao
import com.example.data.local.DownloadedMediaEntity
import com.example.data.newpipe.DownloadStreamBundle
import com.example.data.newpipe.YouTubeNewPipeService
import com.example.data.notifications.NotificationHelper
import com.example.data.preferences.AudioDownloadFormat
import com.example.data.preferences.VideoQuality
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

object DownloadStatus {
  const val QUEUED = "QUEUED"
  const val DOWNLOADING = "DOWNLOADING"
  const val MERGING = "MERGING"
  const val COMPLETED = "COMPLETED"
  const val FAILED = "FAILED"
  const val CANCELLED = "CANCELLED"
}

class MediaDownloadManager(
  private val context: Context,
  private val dao: DownloadedMediaDao,
  private val okHttpClient: OkHttpClient,
  private val notificationHelper: NotificationHelper,
  private val newPipeService: YouTubeNewPipeService,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val activeJobs = ConcurrentHashMap<String, Job>()

  fun enqueueVideoDownload(video: VideoItem, quality: VideoQuality) {
    val downloadId = "${video.id}_${quality.heightPx}"
    val safeName = sanitizeFileName(video.title)
    startResolvedDownloadJob(
      downloadId = downloadId,
      video = video,
      requestedQuality = quality,
      audioOnly = false,
      baseFileName = "${safeName}_${quality.badge}",
      relativeFolder = "Download/VeloTube",
      initialFormatLabel = quality.label,
    )
  }

  fun enqueueFlacAudioDownload(video: VideoItem) {
    val downloadId = "${video.id}_flac"
    val safeName = sanitizeFileName(video.title)
    startResolvedDownloadJob(
      downloadId = downloadId,
      video = video,
      requestedQuality = VideoQuality.Q720P,
      audioOnly = true,
      baseFileName = safeName,
      relativeFolder = "Download/VeloTube/Music",
      initialFormatLabel = AudioDownloadFormat.FLAC_LOSSLESS.label,
    )
  }

  fun enqueueDirectMediaDownload(
    title: String,
    mediaUrl: String,
    quality: VideoQuality,
    asFlacAudio: Boolean,
  ) {
    val id = "direct_${mediaUrl.hashCode()}_${if (asFlacAudio) "flac" else quality.heightPx}"
    val video =
      VideoItem(
        id = id,
        title = title.ifBlank { "VeloTube Media" },
        channelId = "direct",
        channelTitle = "Direct Stream",
        channelAvatarUrl = "",
        thumbnailUrl = "",
        durationText = "",
        durationSeconds = 0,
        viewCountText = "",
        publishedAtText = "Now",
        description = mediaUrl,
        likeCountText = "",
        commentCountText = "",
        isShort = false,
        isMusic = asFlacAudio,
        streamUrl = mediaUrl,
      )
    if (asFlacAudio) enqueueFlacAudioDownload(video) else enqueueVideoDownload(video, quality)
  }

  fun cancelDownload(id: String) {
    activeJobs.remove(id)?.cancel()
    scope.launch {
      val existing = dao.getById(id) ?: return@launch
      dao.upsert(
        existing.copy(
          status = DownloadStatus.CANCELLED,
          speedBytesPerSec = 0L,
          errorMessage = "Cancelled by user",
        )
      )
    }
  }

  fun deleteDownload(id: String) {
    activeJobs.remove(id)?.cancel()
    scope.launch {
      val existing = dao.getById(id)
      if (existing != null && existing.mediaUri.isNotBlank()) {
        runCatching {
          val uri = Uri.parse(existing.mediaUri)
          if (uri.scheme == "content") {
            context.contentResolver.delete(uri, null, null)
          } else if (uri.scheme == "file" && uri.path != null) {
            File(uri.path!!).delete()
          }
        }
      }
      dao.deleteById(id)
    }
  }

  private fun startResolvedDownloadJob(
    downloadId: String,
    video: VideoItem,
    requestedQuality: VideoQuality,
    audioOnly: Boolean,
    baseFileName: String,
    relativeFolder: String,
    initialFormatLabel: String,
  ) {
    activeJobs.remove(downloadId)?.cancel()
    val job =
      scope.launch {
        val cacheDir = File(context.cacheDir, "dl_tmp").apply { mkdirs() }
        val tempPrimary = File(cacheDir, "${downloadId}_primary.tmp")
        val tempAudio = File(cacheDir, "${downloadId}_audio.tmp")
        val tempMerged = File(cacheDir, "${downloadId}_final.tmp")

        var entity =
          DownloadedMediaEntity(
            id = downloadId,
            videoId = video.id,
            title = video.title,
            channelName = video.channelTitle,
            thumbnailUrl = video.thumbnailUrl,
            mediaUri = "",
            fileName = "$baseFileName.${if (audioOnly) "flac" else "mp4"}",
            relativeFolder = relativeFolder,
            formatLabel = initialFormatLabel,
            isAudioOnly = audioOnly,
            isShort = false,
            durationText = video.durationText,
            fileSizeBytes = 0L,
            status = DownloadStatus.QUEUED,
            progressPercent = 0,
            speedBytesPerSec = 0L,
          )
        dao.upsert(entity)

        try {
          val bundle: DownloadStreamBundle =
            if (!video.streamUrl.isNullOrBlank()) {
              val sourceUrl =
                if (audioOnly) (video.audioStreamUrl ?: video.streamUrl) else video.streamUrl
              DownloadStreamBundle(
                videoId = video.id,
                primaryUrl = sourceUrl,
                secondaryAudioUrl = if (audioOnly) null else video.audioStreamUrl,
                isAudioOnly = audioOnly,
                isWebM = sourceUrl.contains("webm", ignoreCase = true),
                fileExtension = if (audioOnly) "flac" else "mp4",
                mimeType = if (audioOnly) "audio/flac" else "video/mp4",
                resolvedQualityLabel = initialFormatLabel,
              )
            } else {
              newPipeService
                .extractDownloadStreams(
                  videoId = video.id,
                  preferredQuality = requestedQuality,
                  audioOnly = audioOnly,
                )
                .getOrThrow()
            }

          var finalExt = bundle.fileExtension
          var finalMime = bundle.mimeType
          var finalFormatLabel = bundle.resolvedQualityLabel
          entity =
            entity.copy(
              status = DownloadStatus.DOWNLOADING,
              formatLabel = finalFormatLabel,
              fileName = "$baseFileName.$finalExt",
            )
          dao.upsert(entity)

          val hasSecondaryAudio = !audioOnly && !bundle.secondaryAudioUrl.isNullOrBlank()
          downloadFileWithRetry(bundle.primaryUrl, tempPrimary) { pct, speed ->
            val scaledPct = if (hasSecondaryAudio || audioOnly) (pct * 0.72f).toInt() else pct
            entity =
              entity.copy(
                status = DownloadStatus.DOWNLOADING,
                progressPercent = scaledPct,
                speedBytesPerSec = speed,
              )
            dao.upsert(entity)
          }

          ensureActive()
          val finalSourceFile: File =
            if (audioOnly) {
              entity =
                entity.copy(status = DownloadStatus.MERGING, progressPercent = 82, speedBytesPerSec = 0L)
              dao.upsert(entity)
              val converted = FlacAudioConverter.convertToFlac(tempPrimary, tempMerged)
              if (converted) {
                tempMerged
              } else {
                // Save clean native M4A/WebM audio when platform decoder cannot decode to PCM
                finalExt = if (bundle.isWebM) "webm" else "m4a"
                finalMime = if (bundle.isWebM) "audio/webm" else "audio/mp4"
                finalFormatLabel = "High Quality Audio (${finalExt.uppercase()})"
                tempPrimary
              }
            } else if (hasSecondaryAudio) {
              val secUrl = bundle.secondaryAudioUrl!!
              downloadFileWithRetry(secUrl, tempAudio) { pct, speed ->
                entity =
                  entity.copy(
                    status = DownloadStatus.DOWNLOADING,
                    progressPercent = 72 + (pct * 0.18f).toInt(),
                    speedBytesPerSec = speed,
                  )
                dao.upsert(entity)
              }
              entity =
                entity.copy(status = DownloadStatus.MERGING, progressPercent = 92, speedBytesPerSec = 0L)
              dao.upsert(entity)
              val muxed =
                MediaMuxerHelper.muxVideoAndAudio(
                  videoFile = tempPrimary,
                  audioFile = tempAudio,
                  outputFile = tempMerged,
                  preferWebM = bundle.isWebM,
                )
              if (muxed) tempMerged else tempPrimary
            } else {
              tempPrimary
            }

          ensureActive()
          val finalFileName = "$baseFileName.$finalExt"
          val savedUri = saveToPublicFileManager(finalSourceFile, finalFileName, relativeFolder, finalMime)
          val finalSize = finalSourceFile.length()

          dao.upsert(
            entity.copy(
              mediaUri = savedUri.toString(),
              fileName = finalFileName,
              formatLabel = finalFormatLabel,
              fileSizeBytes = finalSize,
              status = DownloadStatus.COMPLETED,
              progressPercent = 100,
              speedBytesPerSec = 0L,
              errorMessage = null,
            )
          )
          notificationHelper.showDownloadCompleted(video.title, "$relativeFolder/$finalFileName")
        } catch (e: Exception) {
          if (e is kotlinx.coroutines.CancellationException) throw e
          dao.upsert(
            entity.copy(
              status = DownloadStatus.FAILED,
              speedBytesPerSec = 0L,
              errorMessage = e.localizedMessage ?: "Download failed",
            )
          )
        } finally {
          tempPrimary.delete()
          tempAudio.delete()
          tempMerged.delete()
          activeJobs.remove(downloadId)
        }
      }
    activeJobs[downloadId] = job
  }

  private suspend fun downloadFileWithRetry(
    url: String,
    target: File,
    onProgress: suspend (percent: Int, bytesPerSec: Long) -> Unit,
  ) =
    withContext(Dispatchers.IO) {
      target.delete()
      var totalDownloaded = 0L
      var expectedTotalBytes = -1L
      var attempt = 0
      val maxAttempts = 3

      while (true) {
        ensureActive()
        try {
          val reqBuilder =
            Request.Builder()
              .url(url)
              .header("User-Agent", YOUTUBE_DOWNLOAD_UA)
              .get()
          if (totalDownloaded > 0L) {
            reqBuilder.header("Range", "bytes=$totalDownloaded-")
          }
          okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
              throw IllegalStateException("HTTP ${response.code} while downloading stream.")
            }
            val append = response.code == 206 && totalDownloaded > 0L
            if (!append) {
              totalDownloaded = 0L
            }
            val body = response.body ?: throw IllegalStateException("Empty download response body.")
            val bodyLength = body.contentLength()
            if (expectedTotalBytes <= 0L && bodyLength > 0L) {
              expectedTotalBytes = if (append) totalDownloaded + bodyLength else bodyLength
            }

            val buffer = ByteArray(128 * 1024)
            var lastEmitTime = System.currentTimeMillis()
            var bytesSinceEmit = 0L

            body.byteStream().use { input ->
              BufferedOutputStream(FileOutputStream(target, append), 128 * 1024).use { output ->
                while (true) {
                  ensureActive()
                  val read = input.read(buffer)
                  if (read == -1) break
                  output.write(buffer, 0, read)
                  totalDownloaded += read
                  bytesSinceEmit += read

                  val now = System.currentTimeMillis()
                  val elapsed = now - lastEmitTime
                  if (elapsed >= 320L) {
                    val speed = (bytesSinceEmit * 1000L) / elapsed.coerceAtLeast(1L)
                    val pct =
                      if (expectedTotalBytes > 0L) {
                        ((totalDownloaded * 100L) / expectedTotalBytes).toInt().coerceIn(0, 99)
                      } else {
                        50
                      }
                    onProgress(pct, speed)
                    lastEmitTime = now
                    bytesSinceEmit = 0L
                  }
                }
                output.flush()
              }
            }
          }
          onProgress(100, 0L)
          break
        } catch (e: Exception) {
          if (e is kotlinx.coroutines.CancellationException) throw e
          attempt++
          if (attempt >= maxAttempts) throw e
          delay(800L * attempt)
        }
      }
    }

  private fun saveToPublicFileManager(
    sourceFile: File,
    fileName: String,
    relativeFolder: String,
    mimeType: String,
  ): Uri {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val resolver = context.contentResolver
      val values =
        ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
          put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
          put(MediaStore.MediaColumns.RELATIVE_PATH, relativeFolder)
          put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
      val uri =
        resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
          ?: throw IllegalStateException("Could not create File Manager entry in Downloads.")
      resolver.openOutputStream(uri)?.use { out ->
        sourceFile.inputStream().use { input -> input.copyTo(out, 128 * 1024) }
      }
      values.clear()
      values.put(MediaStore.MediaColumns.IS_PENDING, 0)
      resolver.update(uri, values, null, null)
      return uri
    } else {
      val subDir =
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "VeloTube").apply {
          mkdirs()
        }
      val destFile = File(subDir, fileName)
      sourceFile.inputStream().use { input ->
        FileOutputStream(destFile).use { output -> input.copyTo(output, 128 * 1024) }
      }
      MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), arrayOf(mimeType), null)
      return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
    }
  }

  private fun sanitizeFileName(raw: String): String =
    raw.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_").trim().take(60).ifBlank { "velotube_media" }

  private companion object {
    const val YOUTUBE_DOWNLOAD_UA =
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
  }
}

object MediaMuxerHelper {
  fun muxVideoAndAudio(
    videoFile: File,
    audioFile: File,
    outputFile: File,
    preferWebM: Boolean = false,
  ): Boolean {
    val videoExtractor = MediaExtractor()
    val audioExtractor = MediaExtractor()
    var muxer: MediaMuxer? = null
    return try {
      videoExtractor.setDataSource(videoFile.absolutePath)
      audioExtractor.setDataSource(audioFile.absolutePath)

      val videoTrackIdx = findTrackIndex(videoExtractor, "video/") ?: return false
      val audioTrackIdx = findTrackIndex(audioExtractor, "audio/") ?: return false

      val videoFormat = videoExtractor.getTrackFormat(videoTrackIdx)
      val audioFormat = audioExtractor.getTrackFormat(audioTrackIdx)
      val vMime = videoFormat.getString(MediaFormat.KEY_MIME).orEmpty()
      val aMime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty()

      val useWebM =
        preferWebM || vMime.contains("vp8", true) || vMime.contains("vp9", true) || aMime.contains("opus", true)
      val outputFormat =
        if (useWebM) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
        else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4

      videoExtractor.selectTrack(videoTrackIdx)
      audioExtractor.selectTrack(audioTrackIdx)

      muxer = MediaMuxer(outputFile.absolutePath, outputFormat)
      val outVideoTrack = muxer.addTrack(videoFormat)
      val outAudioTrack = muxer.addTrack(audioFormat)
      muxer.start()

      val buffer = ByteBuffer.allocate(1024 * 1024)
      val info = MediaCodec.BufferInfo()

      copyTrackSamples(videoExtractor, muxer, outVideoTrack, buffer, info)
      copyTrackSamples(audioExtractor, muxer, outAudioTrack, buffer, info)

      muxer.stop()
      true
    } catch (_: Exception) {
      false
    } finally {
      runCatching { muxer?.release() }
      runCatching { videoExtractor.release() }
      runCatching { audioExtractor.release() }
    }
  }

  private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int? {
    for (i in 0 until extractor.trackCount) {
      val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
      if (mime.startsWith(mimePrefix)) return i
    }
    return null
  }

  private fun copyTrackSamples(
    extractor: MediaExtractor,
    muxer: MediaMuxer,
    outTrack: Int,
    buffer: ByteBuffer,
    info: MediaCodec.BufferInfo,
  ) {
    while (true) {
      val sampleSize = extractor.readSampleData(buffer, 0)
      if (sampleSize < 0) break
      info.offset = 0
      info.size = sampleSize
      info.presentationTimeUs = extractor.sampleTime
      info.flags = extractor.sampleFlags
      muxer.writeSampleData(outTrack, buffer, info)
      extractor.advance()
    }
  }
}

object FlacAudioConverter {
  fun convertToFlac(inputFile: File, outputFile: File): Boolean {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    return try {
      extractor.setDataSource(inputFile.absolutePath)
      var audioTrack = -1
      var format: MediaFormat? = null
      for (i in 0 until extractor.trackCount) {
        val f = extractor.getTrackFormat(i)
        val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
        if (mime.startsWith("audio/")) {
          if (mime == "audio/flac") {
            inputFile.copyTo(outputFile, overwrite = true)
            return true
          }
          audioTrack = i
          format = f
          break
        }
      }
      if (audioTrack < 0 || format == null) return false
      extractor.selectTrack(audioTrack)
      val mime = format.getString(MediaFormat.KEY_MIME)!!
      val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
      val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)

      val pcmOut = ByteArrayOutputStream()
      codec = MediaCodec.createDecoderByType(mime)
      codec.configure(format, null, null, 0)
      codec.start()

      val info = MediaCodec.BufferInfo()
      var inputDone = false
      var outputDone = false
      while (!outputDone) {
        if (!inputDone) {
          val inIdx = codec.dequeueInputBuffer(10_000)
          if (inIdx >= 0) {
            val inBuf = codec.getInputBuffer(inIdx)!!
            val sampleSize = extractor.readSampleData(inBuf, 0)
            if (sampleSize < 0) {
              codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              inputDone = true
            } else {
              codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
              extractor.advance()
            }
          }
        }
        val outIdx = codec.dequeueOutputBuffer(info, 10_000)
        if (outIdx >= 0) {
          val outBuf = codec.getOutputBuffer(outIdx)!!
          val chunk = ByteArray(info.size)
          outBuf.get(chunk)
          pcmOut.write(chunk)
          codec.releaseOutputBuffer(outIdx, false)
          if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
            outputDone = true
          }
        }
      }

      val pcmBytes = pcmOut.toByteArray()
      BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { out ->
        writeFlacStream(out, pcmBytes, sampleRate, channels)
      }
      true
    } catch (_: Exception) {
      false
    } finally {
      runCatching { codec?.stop(); codec?.release() }
      runCatching { extractor.release() }
    }
  }

  private fun writeFlacStream(
    out: OutputStream,
    pcmLeBytes: ByteArray,
    sampleRate: Int,
    channels: Int,
  ) {
    val bytesPerSampleAllChannels = 2 * channels
    val totalSamples = (pcmLeBytes.size / bytesPerSampleAllChannels).toLong()
    val blockSize = 4096

    out.write(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))
    out.write(0x80)
    out.write(0x00)
    out.write(0x00)
    out.write(34)

    val streamInfo = ByteBuffer.allocate(34).order(ByteOrder.BIG_ENDIAN)
    streamInfo.putShort(blockSize.toShort())
    streamInfo.putShort(blockSize.toShort())
    streamInfo.put(0); streamInfo.put(0); streamInfo.put(0)
    streamInfo.put(0); streamInfo.put(0); streamInfo.put(0)

    val packed =
      ((sampleRate.toLong() and 0xFFFFFL) shl 44) or
        (((channels - 1).toLong() and 0x7L) shl 41) or
        (15L shl 36) or
        (totalSamples and 0xFFFFFFFFFL)
    streamInfo.putLong(packed)
    streamInfo.put(ByteArray(16))
    out.write(streamInfo.array())

    val shortBuf = ByteBuffer.wrap(pcmLeBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    var sampleOffset = 0
    var frameNumber = 0
    while (sampleOffset < totalSamples) {
      val samplesInFrame = minOf(blockSize, (totalSamples - sampleOffset).toInt())
      val frameBuf = ByteArrayOutputStream(samplesInFrame * bytesPerSampleAllChannels + 32)

      val header = ByteArrayOutputStream(16)
      header.write(0xFF)
      header.write(0xF8)
      val blockCode = if (samplesInFrame == 4096) 0x0C else 0x07
      val mappedSr =
        when (sampleRate) {
          44100 -> 0x09
          48000 -> 0x0A
          else -> 0x00
        }
      header.write((blockCode shl 4) or mappedSr)
      val channelAssignment = if (channels == 1) 0x00 else 0x01
      header.write((channelAssignment shl 4) or (0x04 shl 1))

      writeUtf8Uint(header, frameNumber.toLong())
      if (blockCode == 0x07) {
        val bsMinus1 = samplesInFrame - 1
        header.write((bsMinus1 ushr 8) and 0xFF)
        header.write(bsMinus1 and 0xFF)
      }
      val headerBytes = header.toByteArray()
      frameBuf.write(headerBytes)
      frameBuf.write(crc8(headerBytes))

      val frameSamples = ShortArray(samplesInFrame * channels)
      shortBuf.get(frameSamples)
      for (ch in 0 until channels) {
        frameBuf.write(0x02)
        for (i in 0 until samplesInFrame) {
          val s = frameSamples[i * channels + ch].toInt()
          frameBuf.write((s ushr 8) and 0xFF)
          frameBuf.write(s and 0xFF)
        }
      }

      val bodyBytes = frameBuf.toByteArray()
      val crc16Val = crc16(bodyBytes)
      out.write(bodyBytes)
      out.write((crc16Val ushr 8) and 0xFF)
      out.write(crc16Val and 0xFF)

      sampleOffset += samplesInFrame
      frameNumber++
    }
    out.flush()
  }

  private fun writeUtf8Uint(out: ByteArrayOutputStream, value: Long) {
    if (value < 0x80) {
      out.write(value.toInt())
    } else if (value < 0x800) {
      out.write(0xC0 or ((value ushr 6).toInt() and 0x1F))
      out.write(0x80 or (value.toInt() and 0x3F))
    } else if (value < 0x10000) {
      out.write(0xE0 or ((value ushr 12).toInt() and 0x0F))
      out.write(0x80 or ((value ushr 6).toInt() and 0x3F))
      out.write(0x80 or (value.toInt() and 0x3F))
    } else {
      out.write(0xF0 or ((value ushr 18).toInt() and 0x07))
      out.write(0x80 or ((value ushr 12).toInt() and 0x3F))
      out.write(0x80 or ((value ushr 6).toInt() and 0x3F))
      out.write(0x80 or (value.toInt() and 0x3F))
    }
  }

  private fun crc8(data: ByteArray): Int {
    var crc = 0
    for (b in data) {
      crc = crc xor (b.toInt() and 0xFF)
      repeat(8) {
        crc = if ((crc and 0x80) != 0) ((crc shl 1) xor 0x07) and 0xFF else (crc shl 1) and 0xFF
      }
    }
    return crc
  }

  private fun crc16(data: ByteArray): Int {
    var crc = 0
    for (b in data) {
      crc = crc xor ((b.toInt() and 0xFF) shl 8)
      repeat(8) {
        crc =
          if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x8005) and 0xFFFF
          else (crc shl 1) and 0xFFFF
      }
    }
    return crc
  }
}
