package com.saya.akan.lawan.feature_image_tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.saya.akan.lawan.core.GalleryMediaSaver
import com.saya.akan.lawan.core.SavedGalleryImageResult
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

enum class ResizePreset(val label: String) {
  ORIGINAL("Asli (100%)"),
  PERCENT_75("75%"),
  PERCENT_50("50%"),
  PERCENT_25("25%"),
  MAX_1920("Full HD (1920px)"),
  MAX_1280("HD (1280px)"),
  MAX_800("Sedang (800px)"),
  MAX_512("Kecil (512px)"),
  CUSTOM("Kustom (Px)"),
}

enum class TargetSizeUnit(val label: String, val multiplierBytes: Int) {
  KB("KB", 1024),
  MB("MB", 1024 * 1024),
}

data class ImageResizeConfig(
  val preset: ResizePreset = ResizePreset.MAX_1280,
  val customWidth: Int = 1080,
  val customHeight: Int = 1080,
  val keepAspectRatio: Boolean = true,
  val jpegQuality: Int = 88,
  val targetMaxBytes: Int? = null,
  val manualSizeEnabled: Boolean = false,
  val manualSizeValue: String = "200",
  val manualSizeUnit: TargetSizeUnit = TargetSizeUnit.KB,
)

data class ImageResizeOutcome(
  val sourceName: String,
  val originalWidth: Int,
  val originalHeight: Int,
  val originalBytes: Long,
  val outputWidth: Int,
  val outputHeight: Int,
  val saved: SavedGalleryImageResult,
)

object ImageBatchResizerEngine {

  fun computeTargetMaxBytes(valueText: String, unit: TargetSizeUnit): Int? {
    val normalized = valueText.trim().replace(',', '.')
    val num = normalized.toDoubleOrNull() ?: return null
    if (num <= 0.0) return null
    return (num * unit.multiplierBytes.toDouble())
      .roundToInt()
      .coerceIn(4 * 1024, 512 * 1024 * 1024)
  }

  fun computeTargetDimensions(
    srcWidth: Int,
    srcHeight: Int,
    config: ImageResizeConfig,
  ): Pair<Int, Int> {
    val w = srcWidth.coerceAtLeast(1)
    val h = srcHeight.coerceAtLeast(1)
    return when (config.preset) {
      ResizePreset.ORIGINAL -> w to h
      ResizePreset.PERCENT_75 -> (w * 0.75f).roundToInt().coerceAtLeast(1) to (h * 0.75f).roundToInt().coerceAtLeast(1)
      ResizePreset.PERCENT_50 -> (w * 0.50f).roundToInt().coerceAtLeast(1) to (h * 0.50f).roundToInt().coerceAtLeast(1)
      ResizePreset.PERCENT_25 -> (w * 0.25f).roundToInt().coerceAtLeast(1) to (h * 0.25f).roundToInt().coerceAtLeast(1)
      ResizePreset.MAX_1920 -> fitLongestSide(w, h, 1920)
      ResizePreset.MAX_1280 -> fitLongestSide(w, h, 1280)
      ResizePreset.MAX_800 -> fitLongestSide(w, h, 800)
      ResizePreset.MAX_512 -> fitLongestSide(w, h, 512)
      ResizePreset.CUSTOM -> {
        val reqW = config.customWidth.coerceIn(16, 8192)
        val reqH = config.customHeight.coerceIn(16, 8192)
        if (config.keepAspectRatio) {
          val ratio = w.toFloat() / h.toFloat()
          val outH = (reqW / ratio).roundToInt().coerceAtLeast(1)
          reqW to outH
        } else {
          reqW to reqH
        }
      }
    }
  }

  private fun fitLongestSide(w: Int, h: Int, maxSide: Int): Pair<Int, Int> {
    val longest = max(w, h)
    if (longest <= maxSide) return w to h
    val scale = maxSide.toFloat() / longest.toFloat()
    return (w * scale).roundToInt().coerceAtLeast(1) to (h * scale).roundToInt().coerceAtLeast(1)
  }

  /**
   * Decodes any Android-supported image format (JPG, PNG, WEBP, GIF, BMP, HEIC, HEIF, AVIF, WBMP)
   * using ImageDecoder on API 28+ with software allocation, falling back to BitmapFactory + EXIF.
   */
  fun decodeOrientedBitmap(context: Context, uri: Uri): Triple<Bitmap, Int, Int> {
    val rawBytes = readUriBytes(context, uri)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val imageDecoderBmp = runCatching {
        val src = ImageDecoder.createSource(ByteBuffer.wrap(rawBytes))
        ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
          decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
          val rw = info.size.width.coerceAtLeast(1)
          val rh = info.size.height.coerceAtLeast(1)
          var sample = 1
          while ((rw / sample) > 4096 || (rh / sample) > 4096) {
            sample *= 2
          }
          if (sample > 1) {
            decoder.setTargetSampleSize(sample)
          }
        }
      }.getOrNull()
      if (imageDecoderBmp != null) {
        return Triple(imageDecoderBmp, imageDecoderBmp.width, imageDecoderBmp.height)
      }
    }

    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
    val rawW = opts.outWidth.coerceAtLeast(1)
    val rawH = opts.outHeight.coerceAtLeast(1)

    var sample = 1
    while ((rawW / sample) > 4096 || (rawH / sample) > 4096) {
      sample *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply {
      inSampleSize = sample
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
      ?: error("Format gambar tidak didukung atau file rusak")

    val rotationDeg = readExifRotation(rawBytes)
    val oriented = if (rotationDeg != 0) {
      val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
      Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
        if (it !== decoded) decoded.recycle()
      }
    } else {
      decoded
    }
    return Triple(oriented, oriented.width, oriented.height)
  }

  fun resizeAndSaveToBatchGallery(
    context: Context,
    sourceUri: Uri,
    sourceName: String,
    sourceSizeBytes: Long,
    config: ImageResizeConfig,
  ): ImageResizeOutcome {
    val (orientedBmp, origW, origH) = decodeOrientedBitmap(context, sourceUri)
    val (targetW, targetH) = computeTargetDimensions(origW, origH, config)
    val resizedBmp = if (targetW != origW || targetH != origH) {
      Bitmap.createScaledBitmap(orientedBmp, targetW, targetH, true).also {
        if (it !== orientedBmp) orientedBmp.recycle()
      }
    } else {
      orientedBmp
    }

    val rgbBmp = if (resizedBmp.hasAlpha()) {
      Bitmap.createBitmap(resizedBmp.width, resizedBmp.height, Bitmap.Config.ARGB_8888).also { canvasBmp ->
        val canvas = android.graphics.Canvas(canvasBmp)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.drawBitmap(resizedBmp, 0f, 0f, null)
        resizedBmp.recycle()
      }
    } else {
      resizedBmp
    }

    val effectiveMaxBytes = if (config.manualSizeEnabled) {
      computeTargetMaxBytes(config.manualSizeValue, config.manualSizeUnit) ?: config.targetMaxBytes
    } else {
      config.targetMaxBytes
    }
    val baseName = sourceName.substringBeforeLast('.').ifBlank { "km_batch" }
    val saved = try {
      GalleryMediaSaver.saveJpegToGallery(
        context = context,
        bitmap = rgbBmp,
        subFolder = "batch",
        fileNameWithoutExt = baseName,
        quality = config.jpegQuality,
        maxTargetBytes = effectiveMaxBytes,
        preserveExactName = true,
      )
    } finally {
      rgbBmp.recycle()
    }

    return ImageResizeOutcome(
      sourceName = sourceName,
      originalWidth = origW,
      originalHeight = origH,
      originalBytes = sourceSizeBytes,
      outputWidth = targetW,
      outputHeight = targetH,
      saved = saved,
    )
  }

  fun readUriBytes(context: Context, uri: Uri): ByteArray {
    return if (uri.scheme == "file" || uri.scheme.isNullOrBlank()) {
      File(uri.path ?: uri.toString()).readBytes()
    } else {
      context.contentResolver.openInputStream(uri)?.use(InputStream::readBytes)
        ?: error("Tidak dapat membaca file gambar: $uri")
    }
  }

  private fun readExifRotation(bytes: ByteArray): Int {
    return runCatching {
      val exif = ExifInterface(bytes.inputStream())
      when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
      }
    }.getOrDefault(0)
  }
}
