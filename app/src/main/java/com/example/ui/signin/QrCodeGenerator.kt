package com.example.ui.signin

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.YouTubeRed
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class QrPixelMatrix(
  val width: Int,
  val height: Int,
  val pixels: IntArray,
)

object QrCodeGenerator {
  fun encodeToMatrix(content: String, sizePx: Int = 512): QrPixelMatrix? {
    val clean = content.trim()
    if (clean.isBlank() || sizePx <= 0) return null
    return runCatching {
        val hints =
          mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
          )
        val matrix = QRCodeWriter().encode(clean, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        val dark = 0xFF111111.toInt()
        val light = 0xFFFFFFFF.toInt()
        for (y in 0 until height) {
          val rowOffset = y * width
          for (x in 0 until width) {
            pixels[rowOffset + x] = if (matrix.get(x, y)) dark else light
          }
        }
        QrPixelMatrix(width = width, height = height, pixels = pixels)
      }
      .getOrNull()
  }

  fun encodeToImageBitmap(content: String, sizePx: Int = 512): ImageBitmap? {
    val qr = encodeToMatrix(content, sizePx) ?: return null
    val bitmap = Bitmap.createBitmap(qr.pixels, qr.width, qr.height, Bitmap.Config.ARGB_8888)
    return bitmap.asImageBitmap()
  }
}

@Composable
fun LocalQrCodeImage(
  url: String,
  contentDescription: String,
  size: Dp = 156.dp,
  modifier: Modifier = Modifier,
) {
  val bitmapState =
    produceState<ImageBitmap?>(initialValue = null, key1 = url) {
      value = withContext(Dispatchers.Default) { QrCodeGenerator.encodeToImageBitmap(url, 512) }
    }

  Box(
    modifier =
      modifier
        .size(size)
        .clip(RoundedCornerShape(14.dp))
        .background(Color.White)
        .padding(8.dp),
    contentAlignment = Alignment.Center,
  ) {
    val imageBitmap = bitmapState.value
    if (imageBitmap != null) {
      Image(
        bitmap = imageBitmap,
        contentDescription = contentDescription,
        filterQuality = FilterQuality.None,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      CircularProgressIndicator(color = YouTubeRed, modifier = Modifier.size(28.dp))
    }
  }
}
