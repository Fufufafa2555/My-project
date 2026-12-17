package com.saya.akan.lawan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.saya.akan.lawan.core.GalleryMediaSaver
import com.saya.akan.lawan.data.FileWorkspaceRepository
import com.saya.akan.lawan.domain.FileCategory
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.StorageSource
import com.saya.akan.lawan.domain.categorizeExtension
import com.saya.akan.lawan.feature_image_tools.BackgroundRemoverEngine
import com.saya.akan.lawan.feature_image_tools.BackgroundRemoverViewModel
import com.saya.akan.lawan.feature_image_tools.BgProcessingChannel
import com.saya.akan.lawan.feature_image_tools.BgRemovalMode
import com.saya.akan.lawan.feature_image_tools.ImageBatchResizerEngine
import com.saya.akan.lawan.feature_image_tools.ImageBatchResizerViewModel
import com.saya.akan.lawan.feature_image_tools.ImageResizeConfig
import com.saya.akan.lawan.feature_image_tools.ResizePreset
import com.saya.akan.lawan.feature_image_tools.TargetSizeUnit
import com.saya.akan.lawan.feature_media.MediaPlayerViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaAndImageToolsTest {

  private fun idleUntil(timeoutMs: Long = 5000L, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      Thread.sleep(25)
    }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    assertTrue("Timed out waiting for async ViewModel state", condition())
  }

  private fun createSamplePngFile(dir: File, name: String, width: Int, height: Int): File {
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
      for (x in 0 until width) {
        val inCenter = x in (width / 4) until (width * 3 / 4) && y in (height / 4) until (height * 3 / 4)
        pixels[y * width + x] = if (inCenter) Color.rgb(220, 20, 45) else Color.WHITE
      }
    }
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.setPixels(pixels, 0, width, 0, 0, width, height)
    val out = File(dir, name)
    FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bmp.recycle()
    return out
  }

  @Test
  fun `compute target dimensions respects presets aspect ratio lock and manual KB MB inputs`() {
    assertEquals(
      800 to 400,
      ImageBatchResizerEngine.computeTargetDimensions(1600, 800, ImageResizeConfig(preset = ResizePreset.MAX_800)),
    )
    assertEquals(
      800 to 400,
      ImageBatchResizerEngine.computeTargetDimensions(1600, 800, ImageResizeConfig(preset = ResizePreset.PERCENT_50)),
    )
    assertEquals(
      600 to 300,
      ImageBatchResizerEngine.computeTargetDimensions(
        1600,
        800,
        ImageResizeConfig(preset = ResizePreset.CUSTOM, customWidth = 600, customHeight = 600, keepAspectRatio = true),
      ),
    )
    assertEquals(
      600 to 600,
      ImageBatchResizerEngine.computeTargetDimensions(
        1600,
        800,
        ImageResizeConfig(preset = ResizePreset.CUSTOM, customWidth = 600, customHeight = 600, keepAspectRatio = false),
      ),
    )
    assertEquals(150 * 1024, ImageBatchResizerEngine.computeTargetMaxBytes("150", TargetSizeUnit.KB))
    assertEquals((1.5 * 1024 * 1024).toInt(), ImageBatchResizerEngine.computeTargetMaxBytes("1,5", TargetSizeUnit.MB))

    listOf("jpg", "png", "webp", "heic", "heif", "avif", "tiff", "bmp", "wbmp", "dng").forEach { ext ->
      assertEquals(FileCategory.IMAGE, categorizeExtension(ext, false))
    }
  }

  @Test
  fun `batch image resizer converts pngs to jpg with exact filename stem in Pictures batch and enforces manual bytes cap`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tmpDir = File(context.cacheDir, "batch_img_test").apply { deleteRecursively(); mkdirs() }
    val img1 = createSamplePngFile(tmpDir, "foto_satu.png", 640, 480)
    val img2 = createSamplePngFile(tmpDir, "foto_dua.png", 900, 600)

    val outcome = ImageBatchResizerEngine.resizeAndSaveToBatchGallery(
      context = context,
      sourceUri = Uri.fromFile(img1),
      sourceName = img1.name,
      sourceSizeBytes = img1.length(),
      config = ImageResizeConfig(
        preset = ResizePreset.MAX_512,
        jpegQuality = 85,
        targetMaxBytes = 25 * 1024,
        manualSizeEnabled = true,
        manualSizeValue = "25",
        manualSizeUnit = TargetSizeUnit.KB,
      ),
    )

    assertEquals(512, outcome.outputWidth)
    assertEquals(384, outcome.outputHeight)
    assertEquals("foto_satu.jpg", outcome.saved.displayName)
    assertTrue(outcome.saved.displayPath.contains("/Pictures/batch/"))
    assertTrue("Saved JPEG should be <= 25 KB cap", outcome.saved.byteCount <= 25 * 1024)

    val savedBytes = context.contentResolver.openInputStream(outcome.saved.uri)?.use { it.readBytes() }
    assertNotNull(savedBytes)
    assertEquals(0xFF.toByte(), savedBytes!![0])
    assertEquals(0xD8.toByte(), savedBytes[1])

    // ViewModel batch processing of multiple FileNodes
    val vm = ImageBatchResizerViewModel()
    val node1 = FileNode("1", img1.name, img1.absolutePath, false, img1.length(), 0L, "image/png", "png", FileCategory.IMAGE, StorageSource.LOCAL_WORKSPACE)
    val node2 = FileNode("2", img2.name, img2.absolutePath, false, img2.length(), 0L, "image/png", "png", FileCategory.IMAGE, StorageSource.LOCAL_WORKSPACE)
    vm.addFromFileNodes(listOf(node1, node2))
    assertEquals(2, vm.uiState.value.queue.size)

    vm.updateConfig { it.copy(preset = ResizePreset.PERCENT_50, targetMaxBytes = null, manualSizeEnabled = false) }
    vm.processAllBatch(context)
    idleUntil { !vm.uiState.value.isProcessing && vm.uiState.value.results.size == 2 }
    assertEquals(2, vm.uiState.value.results.size)
    assertEquals(listOf("foto_satu.jpg", "foto_dua.jpg"), vm.uiState.value.results.map { it.saved.displayName })

    tmpDir.deleteRecursively()
  }

  @Test
  fun `background remover supports online offline modes single and batch processing with original filename webp in Pictures NoBG`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tmpDir = File(context.cacheDir, "nobg_test").apply { deleteRecursively(); mkdirs() }
    val sampleFile = createSamplePngFile(tmpDir, "produk_uji.png", 160, 160)
    val sampleFile2 = createSamplePngFile(tmpDir, "produk_dua.png", 140, 140)
    val srcBmp = BitmapFactory.decodeFile(sampleFile.absolutePath)

    val mask = BackgroundRemoverEngine.computeBorderColorMask(srcBmp)
    assertEquals(160, mask.width)
    assertEquals(160, mask.height)

    // White border corner -> low foreground confidence; center crimson -> high foreground confidence
    val lowCut = BackgroundRemoverEngine.applyThresholdMask(srcBmp, mask, thresholdPercent = 25, featherPercent = 0)
    val highCut = BackgroundRemoverEngine.applyThresholdMask(srcBmp, mask, thresholdPercent = 65, featherPercent = 0)

    assertEquals(0, Color.alpha(lowCut.getPixel(2, 2)))
    assertEquals(255, Color.alpha(lowCut.getPixel(80, 80)))
    assertEquals(0, Color.alpha(highCut.getPixel(2, 2)))

    // Test saving transparent WebP into Pictures/NoBG with exact source stem
    val webpBytes = GalleryMediaSaver.encodeWebp(lowCut, 95)
    assertTrue("Encoded WebP byte output should be non-empty", webpBytes.size > 12)
    if (webpBytes[0] == 'R'.code.toByte()) {
      assertEquals('W'.code.toByte(), webpBytes[8])
      assertEquals('E'.code.toByte(), webpBytes[9])
      assertEquals('B'.code.toByte(), webpBytes[10])
      assertEquals('P'.code.toByte(), webpBytes[11])
    }

    val saved = BackgroundRemoverEngine.saveCutoutWebpToNoBgGallery(context, lowCut, sampleFile.name, 95)
    assertEquals("produk_uji.webp", saved.displayName)
    assertTrue(saved.displayPath.contains("/Pictures/NoBG/"))
    assertTrue(saved.byteCount > 12)

    // Test ViewModel online/offline channel switch, single save, and batch processing
    val vm = BackgroundRemoverViewModel()
    vm.selectChannel(context, BgProcessingChannel.ONLINE)
    assertEquals(BgProcessingChannel.ONLINE, vm.uiState.value.channel)
    assertEquals(BgRemovalMode.ONLINE_CLOUD_AI, vm.uiState.value.mode)

    vm.selectChannel(context, BgProcessingChannel.OFFLINE)
    assertEquals(BgProcessingChannel.OFFLINE, vm.uiState.value.channel)
    vm.setMode(context, BgRemovalMode.OFFLINE_COLOR_CONTRAST)

    val node1 = FileNode("b1", sampleFile.name, sampleFile.absolutePath, false, sampleFile.length(), 0L, "image/png", "png", FileCategory.IMAGE, StorageSource.LOCAL_WORKSPACE)
    val node2 = FileNode("b2", sampleFile2.name, sampleFile2.absolutePath, false, sampleFile2.length(), 0L, "image/png", "png", FileCategory.IMAGE, StorageSource.LOCAL_WORKSPACE)
    vm.openFromFileNodes(context, listOf(node1, node2))
    idleUntil { !vm.uiState.value.isProcessing && vm.uiState.value.previewBitmap != null }

    vm.updateThresholdPercent(40)
    vm.updateFeatherPercent(15)
    idleUntil { vm.uiState.value.thresholdPercent == 40 && vm.uiState.value.featherPercent == 15 }

    vm.saveToNoBgGallery(context)
    idleUntil { !vm.uiState.value.isProcessing && vm.uiState.value.batchResults.isNotEmpty() }
    assertTrue(vm.uiState.value.batchResults.first().saved.displayPath.contains("/Pictures/NoBG/"))

    vm.processAllBatchToNoBgGallery(context)
    idleUntil { !vm.uiState.value.isProcessing && vm.uiState.value.batchResults.size >= 3 }
    val batchNames = vm.uiState.value.batchResults.take(2).map { it.saved.displayName }
    assertTrue(batchNames.contains("produk_uji.webp"))
    assertTrue(batchNames.contains("produk_dua.webp"))

    srcBmp.recycle()
    lowCut.recycle()
    highCut.recycle()
    tmpDir.deleteRecursively()
  }

  @Test
  fun `media player viewmodel distinguishes audio vs video and saves video screenshot to Pictures KM_Screenshots`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = FileWorkspaceRepository(context)
    val vm = MediaPlayerViewModel(repo)

    val audioNode = FileNode("a1", "lagu.flac", "/tmp/lagu.flac", false, 1200L, 0L, "audio/flac", "flac", FileCategory.AUDIO, StorageSource.LOCAL_WORKSPACE)
    val videoNode = FileNode("v1", "klip.mp4", "/tmp/klip.mp4", false, 5400L, 0L, "video/mp4", "mp4", FileCategory.VIDEO, StorageSource.LOCAL_WORKSPACE)

    vm.openMediaNode(audioNode, listOf(audioNode, videoNode))
    assertFalse(vm.uiState.value.isVideo)
    assertEquals(2, vm.uiState.value.playlist.size)

    vm.playNext()
    assertTrue(vm.uiState.value.isVideo)
    assertEquals("klip.mp4", vm.uiState.value.currentFile?.name)

    vm.cycleSpeed()
    assertEquals(1.25f, vm.uiState.value.playbackSpeed)
    vm.toggleLoop()
    assertTrue(vm.uiState.value.isLooping)

    val frameBmp = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.DKGRAY)
    }
    vm.saveVideoScreenshot(
      context = context,
      capturedTextureBitmap = frameBmp,
      mediaUri = null,
      positionMs = 1500L,
      fileName = "klip.mp4",
    )
    idleUntil { vm.uiState.value.statusMessage != null }
    assertTrue(vm.uiState.value.statusMessage!!.contains("Pictures/KM_Screenshots"))
    frameBmp.recycle()
  }
}
