package com.saya.akan.lawan.feature_image_tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.saya.akan.lawan.core.GalleryMediaSaver
import com.saya.akan.lawan.core.SavedGalleryImageResult
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class BgProcessingChannel(val label: String) {
  OFFLINE("Offline (Tanpa Internet)"),
  ONLINE("Online (Cloud AI)"),
}

enum class BgRemovalMode(
  val label: String,
  val channel: BgProcessingChannel,
) {
  ONLINE_CLOUD_AI("Online AI (Subjek Umum Cloud)", BgProcessingChannel.ONLINE),
  ONLINE_REMOVE_BG_API("Online Server (API Key Remove.bg)", BgProcessingChannel.ONLINE),
  OFFLINE_AUTO("Otomatis Offline (AI + Kontras)", BgProcessingChannel.OFFLINE),
  OFFLINE_PORTRAIT_AI("Potret Offline (AI Bundled)", BgProcessingChannel.OFFLINE),
  OFFLINE_COLOR_CONTRAST("Kontras Latar Offline (Logo/Objek)", BgProcessingChannel.OFFLINE),
}

data class SegmentationMaskData(
  val width: Int,
  val height: Int,
  val confidences: FloatArray,
  val usedEngineLabel: String,
)

data class BgBatchResultItem(
  val sourceName: String,
  val engineLabel: String,
  val saved: SavedGalleryImageResult,
)

object BackgroundRemoverEngine {

  fun isNetworkConnected(context: Context): Boolean {
    return runCatching {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return false
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
          caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
      } else {
        @Suppress("DEPRECATION")
        cm.activeNetworkInfo?.isConnected == true
      }
    }.getOrDefault(false)
  }

  /**
   * Computes a foreground confidence mask (0f..1f) using either Online Cloud AI / HTTPS API
   * or 100% Offline bundled AI + local border-color contrast saliency.
   */
  suspend fun computeConfidenceMask(
    context: Context,
    bitmap: Bitmap,
    mode: BgRemovalMode,
    removeBgApiKey: String = "",
  ): SegmentationMaskData {
    return when (mode) {
      BgRemovalMode.ONLINE_CLOUD_AI -> {
        ensureSubjectModuleInstalledOnline(context)
        runSubjectSegmentation(bitmap, requireNonEmpty = true)
          ?: run {
            if (!isNetworkConnected(context)) {
              computeBorderColorMask(
                bitmap,
                labelOverride = "Offline Fallback (Tidak ada koneksi internet)",
              )
            } else {
              runSelfieSegmentation(bitmap, requireNonEmpty = true)
                ?: computeBorderColorMask(bitmap, labelOverride = "Online Fallback Lokal")
            }
          }
      }
      BgRemovalMode.ONLINE_REMOVE_BG_API -> {
        val cleanKey = removeBgApiKey.trim()
        if (cleanKey.isNotEmpty() && isNetworkConnected(context)) {
          runRemoveBgHttpApi(bitmap, cleanKey)
            ?: computeBorderColorMask(bitmap, labelOverride = "API Gagal -> Fallback Lokal")
        } else {
          // If no external API key was entered, seamlessly try ML Kit Online Cloud AI instead of failing
          ensureSubjectModuleInstalledOnline(context)
          runSubjectSegmentation(bitmap, requireNonEmpty = true)
            ?: computeBorderColorMask(
              bitmap,
              labelOverride = if (cleanKey.isBlank()) "Cloud AI / Lokal (Tanpa Key API)" else "Offline Fallback",
            )
        }
      }
      BgRemovalMode.OFFLINE_AUTO -> {
        runSelfieSegmentation(bitmap, requireNonEmpty = true)
          ?: computeBorderColorMask(bitmap, labelOverride = "Otomatis Offline (Kontras Lokal)")
      }
      BgRemovalMode.OFFLINE_PORTRAIT_AI -> {
        runSelfieSegmentation(bitmap, requireNonEmpty = false)
          ?: computeBorderColorMask(bitmap, labelOverride = "Offline Kontras (Fallback)")
      }
      BgRemovalMode.OFFLINE_COLOR_CONTRAST -> {
        computeBorderColorMask(bitmap, labelOverride = "Kontras Latar Offline")
      }
    }
  }

  private suspend fun ensureSubjectModuleInstalledOnline(context: Context): Boolean {
    return runCatching {
      suspendCancellableCoroutine { cont ->
        val client = SubjectSegmentation.getClient(
          SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build()
        )
        val moduleClient = ModuleInstall.getClient(context)
        moduleClient.areModulesAvailable(client)
          .addOnSuccessListener { avail ->
            if (avail.areModulesAvailable()) {
              runCatching { client.close() }
              if (cont.isActive) cont.resume(true)
            } else {
              val req = ModuleInstallRequest.newBuilder().addApi(client).build()
              moduleClient.installModules(req)
                .addOnSuccessListener {
                  runCatching { client.close() }
                  if (cont.isActive) cont.resume(true)
                }
                .addOnFailureListener {
                  runCatching { client.close() }
                  if (cont.isActive) cont.resume(false)
                }
            }
          }
          .addOnFailureListener {
            runCatching { client.close() }
            if (cont.isActive) cont.resume(false)
          }
      }
    }.getOrDefault(false)
  }

  /**
   * Calls Remove.bg v1.0 HTTPS API using multipart/form-data when the user supplies a personal API key,
   * extracting the returned PNG alpha mask cleanly so threshold % & feather % sliders still refine edges.
   */
  private fun runRemoveBgHttpApi(bitmap: Bitmap, apiKey: String): SegmentationMaskData? {
    return runCatching {
      val boundary = "----KMManagerBg${System.currentTimeMillis()}"
      val url = URL("https://api.remove.bg/v1.0/removebg")
      val conn = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 15_000
        readTimeout = 30_000
        doOutput = true
        setRequestProperty("X-Api-Key", apiKey)
        setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
      }

      val imgBaos = ByteArrayOutputStream()
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, imgBaos)
      val imgBytes = imgBaos.toByteArray()

      DataOutputStream(conn.outputStream).use { out ->
        out.writeBytes("--$boundary\r\n")
        out.writeBytes("Content-Disposition: form-data; name=\"size\"\r\n\r\nauto\r\n")
        out.writeBytes("--$boundary\r\n")
        out.writeBytes("Content-Disposition: form-data; name=\"image_file\"; filename=\"upload.png\"\r\n")
        out.writeBytes("Content-Type: image/png\r\n\r\n")
        out.write(imgBytes)
        out.writeBytes("\r\n--$boundary--\r\n")
        out.flush()
      }

      val code = conn.responseCode
      if (code !in 200..299) {
        conn.disconnect()
        return null
      }

      val responseBytes = conn.inputStream.use { it.readBytes() }
      conn.disconnect()

      val resultBmp = BitmapFactory.decodeByteArray(responseBytes, 0, responseBytes.size)
        ?: return null
      val scaled = if (resultBmp.width != bitmap.width || resultBmp.height != bitmap.height) {
        Bitmap.createScaledBitmap(resultBmp, bitmap.width, bitmap.height, true).also {
          if (it !== resultBmp) resultBmp.recycle()
        }
      } else {
        resultBmp
      }

      val count = scaled.width * scaled.height
      val pixels = IntArray(count)
      scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
      val confidences = FloatArray(count) { idx ->
        (Color.alpha(pixels[idx]) / 255f).coerceIn(0f, 1f)
      }
      scaled.recycle()
      SegmentationMaskData(bitmap.width, bitmap.height, confidences, "Online Remove.bg API")
    }.getOrNull()
  }

  private suspend fun runSubjectSegmentation(bitmap: Bitmap, requireNonEmpty: Boolean): SegmentationMaskData? {
    return runCatching {
      suspendCancellableCoroutine<SegmentationMaskData?> { cont ->
        val options = SubjectSegmenterOptions.Builder()
          .enableForegroundConfidenceMask()
          .build()
        val client = SubjectSegmentation.getClient(options)
        val input = InputImage.fromBitmap(bitmap, 0)
        client.process(input)
          .addOnSuccessListener { result ->
            val buf = result.foregroundConfidenceMask
            val count = bitmap.width * bitmap.height
            if (buf != null && buf.remaining() >= count) {
              val arr = FloatArray(count)
              var fgHits = 0
              for (i in 0 until count) {
                val c = buf.get(i).coerceIn(0f, 1f)
                arr[i] = c
                if (c >= 0.35f) fgHits++
              }
              runCatching { client.close() }
              val hasContent = !requireNonEmpty || fgHits >= (count / 200).coerceAtLeast(1)
              if (cont.isActive) {
                cont.resume(if (hasContent) SegmentationMaskData(bitmap.width, bitmap.height, arr, "Online Cloud AI (Subject)") else null)
              }
            } else {
              runCatching { client.close() }
              if (cont.isActive) cont.resume(null)
            }
          }
          .addOnFailureListener {
            runCatching { client.close() }
            if (cont.isActive) cont.resume(null)
          }
      }
    }.getOrNull()
  }

  private suspend fun runSelfieSegmentation(bitmap: Bitmap, requireNonEmpty: Boolean): SegmentationMaskData? {
    return runCatching {
      suspendCancellableCoroutine<SegmentationMaskData?> { cont ->
        val options = SelfieSegmenterOptions.Builder()
          .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
          .build()
        val client = Segmentation.getClient(options)
        val input = InputImage.fromBitmap(bitmap, 0)
        client.process(input)
          .addOnSuccessListener { mask ->
            val buf = mask.buffer
            buf.rewind()
            val mw = mask.width
            val mh = mask.height
            val count = mw * mh
            val raw = FloatArray(count)
            var fgHits = 0
            for (i in 0 until count) {
              val c = buf.float.coerceIn(0f, 1f)
              raw[i] = c
              if (c >= 0.35f) fgHits++
            }
            val hasContent = !requireNonEmpty || fgHits >= (count / 200).coerceAtLeast(1)
            val finalArr = if (mw == bitmap.width && mh == bitmap.height) {
              raw
            } else {
              scaleMask(raw, mw, mh, bitmap.width, bitmap.height)
            }
            runCatching { client.close() }
            if (cont.isActive) {
              cont.resume(if (hasContent) SegmentationMaskData(bitmap.width, bitmap.height, finalArr, "Offline AI Potret (Bundled)") else null)
            }
          }
          .addOnFailureListener {
            runCatching { client.close() }
            if (cont.isActive) cont.resume(null)
          }
      }
    }.getOrNull()
  }

  /**
   * Pure-Kotlin border color distance + spatial saliency mask for logos, objects, and offline mode.
   */
  fun computeBorderColorMask(
    bitmap: Bitmap,
    labelOverride: String = "Kontras Latar Offline",
  ): SegmentationMaskData {
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

    var sumR = 0L
    var sumG = 0L
    var sumB = 0L
    var borderCount = 0
    val stepX = max(1, w / 32)
    val stepY = max(1, h / 32)
    for (x in 0 until w step stepX) {
      val top = pixels[x]
      val bot = pixels[(h - 1) * w + x]
      sumR += Color.red(top) + Color.red(bot)
      sumG += Color.green(top) + Color.green(bot)
      sumB += Color.blue(top) + Color.blue(bot)
      borderCount += 2
    }
    for (y in 0 until h step stepY) {
      val left = pixels[y * w]
      val right = pixels[y * w + (w - 1)]
      sumR += Color.red(left) + Color.red(right)
      sumG += Color.green(left) + Color.green(right)
      sumB += Color.blue(left) + Color.blue(right)
      borderCount += 2
    }

    val bgR = (sumR / max(1, borderCount)).toFloat()
    val bgG = (sumG / max(1, borderCount)).toFloat()
    val bgB = (sumB / max(1, borderCount)).toFloat()

    val confidences = FloatArray(w * h)
    val maxDist = 210f
    for (y in 0 until h) {
      for (x in 0 until w) {
        val idx = y * w + x
        val px = pixels[idx]
        if (Color.alpha(px) < 16) {
          confidences[idx] = 0f
          continue
        }
        val dr = Color.red(px) - bgR
        val dg = Color.green(px) - bgG
        val db = Color.blue(px) - bgB
        val dist = sqrt(dr * dr + dg * dg + db * db)
        confidences[idx] = (dist / maxDist).coerceIn(0f, 1f)
      }
    }
    return SegmentationMaskData(w, h, confidences, labelOverride)
  }

  fun applyThresholdMask(
    source: Bitmap,
    mask: SegmentationMaskData,
    thresholdPercent: Int,
    featherPercent: Int,
  ): Bitmap {
    val w = source.width
    val h = source.height
    val count = w * h
    val srcPixels = IntArray(count)
    source.getPixels(srcPixels, 0, w, 0, 0, w, h)

    val outPixels = IntArray(count)
    val t = (thresholdPercent.coerceIn(1, 99)) / 100f
    val feather = (featherPercent.coerceIn(0, 100) / 100f) * 0.30f
    val maskArr = if (mask.width == w && mask.height == h) {
      mask.confidences
    } else {
      scaleMask(mask.confidences, mask.width, mask.height, w, h)
    }

    for (i in 0 until count) {
      val px = srcPixels[i]
      val conf = maskArr[i]
      val alphaFactor = if (feather <= 0.001f) {
        if (conf >= t) 1f else 0f
      } else {
        val lo = (t - feather).coerceIn(0f, 0.99f)
        val hi = (t + feather).coerceIn(lo + 0.01f, 1f)
        val norm = ((conf - lo) / (hi - lo)).coerceIn(0f, 1f)
        norm * norm * (3f - 2f * norm)
      }
      val origAlpha = Color.alpha(px)
      val newAlpha = (origAlpha * alphaFactor).toInt().coerceIn(0, 255)
      outPixels[i] = (newAlpha shl 24) or (px and 0x00FFFFFF)
    }

    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
      setPixels(outPixels, 0, w, 0, 0, w, h)
    }
  }

  /**
   * Saves transparent WebP to /Galeri/Pictures/NoBG with exact original filename stem (<name>.webp).
   */
  fun saveCutoutWebpToNoBgGallery(
    context: Context,
    cutoutBitmap: Bitmap,
    sourceName: String,
    webpQuality: Int = 95,
  ): SavedGalleryImageResult {
    val base = sourceName.substringBeforeLast('.').ifBlank { "km_nobg" }
    return GalleryMediaSaver.saveWebpToGallery(
      context = context,
      bitmap = cutoutBitmap,
      subFolder = "NoBG",
      fileNameWithoutExt = base,
      quality = webpQuality,
      preserveExactName = true,
    )
  }

  fun decodeSourceBitmap(context: Context, uri: Uri): Bitmap {
    val (bmp, _, _) = ImageBatchResizerEngine.decodeOrientedBitmap(context, uri)
    val longest = max(bmp.width, bmp.height)
    return if (longest > 2048) {
      val scale = 2048f / longest.toFloat()
      val nw = (bmp.width * scale).toInt().coerceAtLeast(1)
      val nh = (bmp.height * scale).toInt().coerceAtLeast(1)
      Bitmap.createScaledBitmap(bmp, nw, nh, true).also {
        if (it !== bmp) bmp.recycle()
      }
    } else {
      bmp
    }
  }

  private fun scaleMask(src: FloatArray, sw: Int, sh: Int, dw: Int, dh: Int): FloatArray {
    val dst = FloatArray(dw * dh)
    for (y in 0 until dh) {
      val sy = min(sh - 1, (y * sh) / max(1, dh))
      for (x in 0 until dw) {
        val sx = min(sw - 1, (x * sw) / max(1, dw))
        dst[y * dw + x] = src[sy * sw + sx]
      }
    }
    return dst
  }
}
