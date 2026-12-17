package com.saya.akan.lawan.core

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger

data class SavedGalleryImageResult(
  val uri: Uri,
  val displayName: String,
  val displayPath: String,
  val byteCount: Int,
)

object GalleryMediaSaver {
  private val batchSeq = AtomicInteger(1)

  /**
   * Encodes [bitmap] into JPEG bytes, optionally targeting <= [maxTargetBytes] if specified.
   */
  fun encodeJpeg(
    bitmap: Bitmap,
    initialQuality: Int = 92,
    maxTargetBytes: Int? = null,
  ): ByteArray {
    var workingBitmap = bitmap
    val quality = initialQuality.coerceIn(10, 100)
    val baos = ByteArrayOutputStream()
    workingBitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
    var bytes = baos.toByteArray()

    if (maxTargetBytes != null && maxTargetBytes > 0 && bytes.size > maxTargetBytes) {
      // Binary search quality down to 15
      var low = 15
      var high = quality
      var bestBytes: ByteArray? = null
      while (low <= high) {
        val mid = (low + high) / 2
        val attempt = ByteArrayOutputStream()
        workingBitmap.compress(Bitmap.CompressFormat.JPEG, mid, attempt)
        val arr = attempt.toByteArray()
        if (arr.size <= maxTargetBytes) {
          bestBytes = arr
          low = mid + 1
        } else {
          high = mid - 1
        }
      }
      if (bestBytes != null) {
        return bestBytes
      }

      // If quality 15 at full resolution still exceeded target, progressively downscale dimensions by 80%
      var scaleGuard = 0
      while (bytes.size > maxTargetBytes && scaleGuard < 7 && workingBitmap.width > 32 && workingBitmap.height > 32) {
        val nw = (workingBitmap.width * 0.80f).toInt().coerceAtLeast(32)
        val nh = (workingBitmap.height * 0.80f).toInt().coerceAtLeast(32)
        val scaled = Bitmap.createScaledBitmap(workingBitmap, nw, nh, true)
        if (workingBitmap !== bitmap) workingBitmap.recycle()
        workingBitmap = scaled
        val attempt = ByteArrayOutputStream()
        workingBitmap.compress(Bitmap.CompressFormat.JPEG, 70, attempt)
        bytes = attempt.toByteArray()
        if (bytes.size > maxTargetBytes) {
          val lowerAttempt = ByteArrayOutputStream()
          workingBitmap.compress(Bitmap.CompressFormat.JPEG, 40, lowerAttempt)
          val lowerBytes = lowerAttempt.toByteArray()
          if (lowerBytes.size <= maxTargetBytes || lowerBytes.size < bytes.size) {
            bytes = lowerBytes
          }
        }
        scaleGuard++
      }
      if (workingBitmap !== bitmap) {
        workingBitmap.recycle()
      }
    }
    return bytes
  }

  /**
   * Encodes [bitmap] (preserving alpha channel) into lossless/high-quality WebP bytes.
   */
  @Suppress("DEPRECATION")
  fun encodeWebp(bitmap: Bitmap, quality: Int = 95): ByteArray {
    val baos = ByteArrayOutputStream()
    val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      if (quality >= 100) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
    } else {
      Bitmap.CompressFormat.WEBP
    }
    bitmap.compress(format, quality.coerceIn(10, 100), baos)
    return baos.toByteArray()
  }

  /**
   * Saves raw image bytes directly to the Android internal Gallery inside Pictures/[subFolder]
   * using scoped MediaStore on API 29+ (zero permissions) and public Pictures fallback on API < 29.
   */
  fun saveImageBytesToGallery(
    context: Context,
    bytes: ByteArray,
    subFolder: String,
    fileNameWithoutExt: String,
    extension: String,
    mimeType: String,
    preserveExactName: Boolean = false,
  ): SavedGalleryImageResult {
    val cleanBase = FormattingUtils.sanitizeFilename(fileNameWithoutExt).ifBlank { "km_image" }
    val cleanExt = extension.trimStart('.').lowercase()
    val finalName = if (preserveExactName) {
      "$cleanBase.$cleanExt"
    } else {
      val seq = batchSeq.getAndIncrement() % 1000
      "${cleanBase}_${System.currentTimeMillis() % 100000}_${seq}.$cleanExt"
    }

    val resolver = context.contentResolver
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val relPath = "${Environment.DIRECTORY_PICTURES}/$subFolder"
      val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
      }
      val primaryCollection = runCatching {
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
      }.getOrElse { MediaStore.Images.Media.EXTERNAL_CONTENT_URI }

      if (preserveExactName) {
        // Remove previous app-owned duplicate with the exact same name in this folder if present
        runCatching {
          resolver.delete(
            primaryCollection,
            "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?",
            arrayOf(finalName, "$relPath/"),
          )
        }
      }

      val uri = resolver.insert(primaryCollection, values)
        ?: resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: error("Gagal membuat entri MediaStore di Galeri ($relPath)")
      try {
        resolver.openOutputStream(uri)?.use { out ->
          out.write(bytes)
          out.flush()
        } ?: error("Gagal membuka OutputStream galeri")

        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)

        return SavedGalleryImageResult(
          uri = uri,
          displayName = finalName,
          displayPath = "/Galeri/Pictures/$subFolder/$finalName",
          byteCount = bytes.size,
        )
      } catch (t: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        throw t
      }
    } else {
      @Suppress("DEPRECATION")
      val picsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
      val outDir = File(picsDir, subFolder).apply { mkdirs() }
      val outFile = File(outDir, finalName)
      FileOutputStream(outFile).use { it.write(bytes) }
      MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf(mimeType), null)
      return SavedGalleryImageResult(
        uri = Uri.fromFile(outFile),
        displayName = finalName,
        displayPath = outFile.absolutePath,
        byteCount = bytes.size,
      )
    }
  }

  fun saveJpegToGallery(
    context: Context,
    bitmap: Bitmap,
    subFolder: String,
    fileNameWithoutExt: String,
    quality: Int = 92,
    maxTargetBytes: Int? = null,
    preserveExactName: Boolean = false,
  ): SavedGalleryImageResult {
    val bytes = encodeJpeg(bitmap, quality, maxTargetBytes)
    return saveImageBytesToGallery(
      context = context,
      bytes = bytes,
      subFolder = subFolder,
      fileNameWithoutExt = fileNameWithoutExt,
      extension = "jpg",
      mimeType = "image/jpeg",
      preserveExactName = preserveExactName,
    )
  }

  fun saveWebpToGallery(
    context: Context,
    bitmap: Bitmap,
    subFolder: String,
    fileNameWithoutExt: String,
    quality: Int = 95,
    preserveExactName: Boolean = false,
  ): SavedGalleryImageResult {
    val bytes = encodeWebp(bitmap, quality)
    return saveImageBytesToGallery(
      context = context,
      bytes = bytes,
      subFolder = subFolder,
      fileNameWithoutExt = fileNameWithoutExt,
      extension = "webp",
      mimeType = "image/webp",
      preserveExactName = preserveExactName,
    )
  }
}
