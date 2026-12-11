package com.example.data.newpipe

import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response

class NewPipeDownloader(
  private val okHttpClient: OkHttpClient,
) : Downloader() {

  override fun execute(request: Request): Response {
    val httpMethod = request.httpMethod()
    val url = request.url()
    val headersMap = request.headers()
    val dataToSend = request.dataToSend()

    val body =
      dataToSend?.let { bytes ->
        bytes.toRequestBody(null, 0, bytes.size)
      }

    val headersBuilder = Headers.Builder()
    headersMap.forEach { (key, values) ->
      values.forEach { value -> headersBuilder.add(key, value) }
    }
    if (!headersMap.containsKey("User-Agent")) {
      headersBuilder.add(
        "User-Agent",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0",
      )
    }

    val okRequest =
      okhttp3.Request.Builder()
        .url(url)
        .headers(headersBuilder.build())
        .method(httpMethod, body)
        .build()

    okHttpClient.newCall(okRequest).execute().use { resp ->
      val responseBody = resp.body?.string().orEmpty()
      val responseHeaders = mutableMapOf<String, MutableList<String>>()
      resp.headers.names().forEach { name ->
        responseHeaders[name] = resp.headers.values(name).toMutableList()
      }
      return Response(
        resp.code,
        resp.message,
        responseHeaders,
        responseBody,
        resp.request.url.toString(),
      )
    }
  }

  companion object {
    @Volatile private var initialized = false

    fun ensureInitialized(okHttpClient: OkHttpClient) {
      if (initialized) return
      synchronized(this) {
        if (!initialized) {
          NewPipe.init(NewPipeDownloader(okHttpClient))
          initialized = true
        }
      }
    }
  }
}
