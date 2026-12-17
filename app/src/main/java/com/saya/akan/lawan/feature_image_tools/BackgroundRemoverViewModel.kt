package com.saya.akan.lawan.feature_image_tools

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.StorageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class BgRemoverUiState(
  val queue: List<QueuedImageItem> = emptyList(),
  val selectedIndex: Int = 0,
  val sourceUri: Uri? = null,
  val sourceName: String = "",
  val sourceBitmap: Bitmap? = null,
  val maskData: SegmentationMaskData? = null,
  val previewBitmap: Bitmap? = null,
  val channel: BgProcessingChannel = BgProcessingChannel.OFFLINE,
  val mode: BgRemovalMode = BgRemovalMode.OFFLINE_AUTO,
  val removeBgApiKey: String = "",
  val thresholdPercent: Int = 50,
  val featherPercent: Int = 25,
  val webpQuality: Int = 95,
  val isProcessing: Boolean = false,
  val progressCurrent: Int = 0,
  val progressTotal: Int = 0,
  val showOriginalPreview: Boolean = false,
  val batchResults: List<BgBatchResultItem> = emptyList(),
  val statusMessage: String? = null,
)

class BackgroundRemoverViewModel : ViewModel() {

  private val _uiState = MutableStateFlow(BgRemoverUiState())
  val uiState: StateFlow<BgRemoverUiState> = _uiState.asStateFlow()

  private var maskRenderJob: Job? = null

  fun openFromFileNode(context: Context, node: FileNode) {
    openFromFileNodes(context, listOf(node))
  }

  fun openFromFileNodes(context: Context, nodes: List<FileNode>) {
    if (nodes.isEmpty()) return
    val newItems = nodes.map { node ->
      val uri = if (node.source == StorageSource.LOCAL_WORKSPACE || node.pathOrUri.startsWith("/")) {
        Uri.fromFile(File(node.pathOrUri))
      } else {
        Uri.parse(node.pathOrUri)
      }
      QueuedImageItem(uri = uri, name = node.name, sizeBytes = node.sizeBytes)
    }
    _uiState.update { state ->
      val merged = (state.queue + newItems).distinctBy { it.uri.toString() }
      val targetIdx = (merged.size - newItems.size).coerceIn(0, (merged.size - 1).coerceAtLeast(0))
      state.copy(queue = merged, selectedIndex = targetIdx)
    }
    val selected = _uiState.value.queue.getOrNull(_uiState.value.selectedIndex)
    if (selected != null) {
      loadImage(context, selected.uri, selected.name)
    }
  }

  fun addFromPickedUris(context: Context, uris: List<Uri>) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      val items = withContext(Dispatchers.IO) {
        uris.map { uri ->
          var name = uri.lastPathSegment?.substringAfterLast('/') ?: "gambar.png"
          var size = 0L
          runCatching {
            context.contentResolver.query(
              uri,
              arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
              null,
              null,
              null,
            )?.use { c ->
              if (c.moveToFirst()) {
                val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (nIdx >= 0) name = c.getString(nIdx) ?: name
                if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx)
              }
            }
          }
          QueuedImageItem(uri = uri, name = name, sizeBytes = size)
        }
      }
      var itemToPreview: QueuedImageItem? = null
      _uiState.update { state ->
        val wasEmpty = state.queue.isEmpty()
        val merged = (state.queue + items).distinctBy { it.uri.toString() }
        val nextIdx = if (wasEmpty) 0 else state.selectedIndex.coerceIn(0, (merged.size - 1).coerceAtLeast(0))
        if (wasEmpty || state.sourceBitmap == null) {
          itemToPreview = merged.getOrNull(nextIdx)
        }
        state.copy(
          queue = merged,
          selectedIndex = nextIdx,
          statusMessage = "${items.size} gambar ditambahkan ke antrean Hapus Latar",
        )
      }
      itemToPreview?.let { loadImage(context, it.uri, it.name) }
    }
  }

  fun openFromUri(context: Context, uri: Uri) {
    addFromPickedUris(context, listOf(uri))
  }

  fun selectQueueItem(context: Context, index: Int) {
    val item = _uiState.value.queue.getOrNull(index) ?: return
    _uiState.update { it.copy(selectedIndex = index) }
    loadImage(context, item.uri, item.name)
  }

  fun removeQueueItem(context: Context, index: Int) {
    val curState = _uiState.value
    val next = curState.queue.toMutableList().apply { if (index in indices) removeAt(index) }
    val nextIdx = curState.selectedIndex.coerceIn(0, (next.size - 1).coerceAtLeast(0))
    _uiState.update {
      it.copy(
        queue = next,
        selectedIndex = nextIdx,
        sourceBitmap = if (next.isEmpty()) null else it.sourceBitmap,
        previewBitmap = if (next.isEmpty()) null else it.previewBitmap,
        maskData = if (next.isEmpty()) null else it.maskData,
      )
    }
    if (next.isNotEmpty() && index == curState.selectedIndex) {
      loadImage(context, next[nextIdx].uri, next[nextIdx].name)
    }
  }

  fun clearQueue() {
    _uiState.update {
      it.copy(
        queue = emptyList(),
        selectedIndex = 0,
        sourceUri = null,
        sourceName = "",
        sourceBitmap = null,
        maskData = null,
        previewBitmap = null,
      )
    }
  }

  private fun loadImage(context: Context, uri: Uri, name: String) {
    val curMode = _uiState.value.mode
    val curKey = _uiState.value.removeBgApiKey
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          sourceUri = uri,
          sourceName = name,
          isProcessing = true,
          statusMessage = null,
        )
      }
      runCatching {
        withContext(Dispatchers.IO) {
          val src = BackgroundRemoverEngine.decodeSourceBitmap(context, uri)
          val mask = BackgroundRemoverEngine.computeConfidenceMask(context, src, curMode, curKey)
          val cutout = BackgroundRemoverEngine.applyThresholdMask(
            source = src,
            mask = mask,
            thresholdPercent = _uiState.value.thresholdPercent,
            featherPercent = _uiState.value.featherPercent,
          )
          Triple(src, mask, cutout)
        }
      }.onSuccess { (src, mask, cutout) ->
        _uiState.update {
          it.copy(
            sourceBitmap = src,
            maskData = mask,
            previewBitmap = cutout,
            isProcessing = false,
            statusMessage = "Segmentasi selesai (${mask.usedEngineLabel})",
          )
        }
      }.onFailure { err ->
        _uiState.update {
          it.copy(
            isProcessing = false,
            statusMessage = "Gagal memproses gambar: ${err.message}",
          )
        }
      }
    }
  }

  fun selectChannel(context: Context, newChannel: BgProcessingChannel) {
    val defaultMode = if (newChannel == BgProcessingChannel.ONLINE) {
      BgRemovalMode.ONLINE_CLOUD_AI
    } else {
      BgRemovalMode.OFFLINE_AUTO
    }
    _uiState.update { it.copy(channel = newChannel) }
    setMode(context, defaultMode)
  }

  fun setMode(context: Context, newMode: BgRemovalMode) {
    val src = _uiState.value.sourceBitmap
    val curKey = _uiState.value.removeBgApiKey
    _uiState.update { it.copy(channel = newMode.channel, mode = newMode) }
    if (src == null) return
    viewModelScope.launch {
      _uiState.update { it.copy(isProcessing = true) }
      val result = runCatching {
        withContext(Dispatchers.IO) {
          val mask = BackgroundRemoverEngine.computeConfidenceMask(context, src, newMode, curKey)
          val cutout = BackgroundRemoverEngine.applyThresholdMask(
            src, mask, _uiState.value.thresholdPercent, _uiState.value.featherPercent
          )
          mask to cutout
        }
      }
      result.onSuccess { (mask, cutout) ->
        _uiState.update {
          it.copy(
            maskData = mask,
            previewBitmap = cutout,
            isProcessing = false,
            statusMessage = "Mode aktif: ${mask.usedEngineLabel}",
          )
        }
      }.onFailure { err ->
        _uiState.update { it.copy(isProcessing = false, statusMessage = "Error: ${err.message}") }
      }
    }
  }

  fun updateRemoveBgApiKey(key: String) {
    _uiState.update { it.copy(removeBgApiKey = key) }
  }

  fun updateThresholdPercent(percent: Int) {
    val clamped = percent.coerceIn(5, 95)
    _uiState.update { it.copy(thresholdPercent = clamped) }
    rerenderCutout()
  }

  fun updateFeatherPercent(percent: Int) {
    val clamped = percent.coerceIn(0, 100)
    _uiState.update { it.copy(featherPercent = clamped) }
    rerenderCutout()
  }

  fun updateWebpQuality(quality: Int) {
    _uiState.update { it.copy(webpQuality = quality.coerceIn(20, 100)) }
  }

  fun toggleOriginalPreview(showOriginal: Boolean) {
    _uiState.update { it.copy(showOriginalPreview = showOriginal) }
  }

  private fun rerenderCutout() {
    val src = _uiState.value.sourceBitmap ?: return
    val mask = _uiState.value.maskData ?: return
    val thresh = _uiState.value.thresholdPercent
    val feather = _uiState.value.featherPercent

    maskRenderJob?.cancel()
    maskRenderJob = viewModelScope.launch {
      val cutout = withContext(Dispatchers.Default) {
        BackgroundRemoverEngine.applyThresholdMask(src, mask, thresh, feather)
      }
      _uiState.update { it.copy(previewBitmap = cutout) }
    }
  }

  fun saveToNoBgGallery(context: Context) {
    val cutout = _uiState.value.previewBitmap ?: return
    val name = _uiState.value.sourceName.ifBlank { "km_nobg.png" }
    val quality = _uiState.value.webpQuality
    val label = _uiState.value.maskData?.usedEngineLabel ?: _uiState.value.mode.label
    viewModelScope.launch {
      _uiState.update { it.copy(isProcessing = true) }
      runCatching {
        withContext(Dispatchers.IO) {
          val saved = BackgroundRemoverEngine.saveCutoutWebpToNoBgGallery(
            context = context,
            cutoutBitmap = cutout,
            sourceName = name,
            webpQuality = quality,
          )
          BgBatchResultItem(sourceName = name, engineLabel = label, saved = saved)
        }
      }.onSuccess { item ->
        _uiState.update {
          it.copy(
            isProcessing = false,
            batchResults = (listOf(item) + it.batchResults).take(50),
            statusMessage = "Tersimpan ${item.saved.displayName} ke ${item.saved.displayPath}",
          )
        }
      }.onFailure { err ->
        _uiState.update {
          it.copy(
            isProcessing = false,
            statusMessage = "Gagal menyimpan .webp: ${err.message}",
          )
        }
      }
    }
  }

  fun processAllBatchToNoBgGallery(context: Context) {
    val state = _uiState.value
    val items = state.queue
    if (items.isEmpty()) return
    val mode = state.mode
    val apiKey = state.removeBgApiKey
    val thresh = state.thresholdPercent
    val feather = state.featherPercent
    val quality = state.webpQuality

    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isProcessing = true,
          progressCurrent = 0,
          progressTotal = items.size,
          statusMessage = null,
        )
      }
      val newResults = mutableListOf<BgBatchResultItem>()
      var failures = 0
      for ((idx, item) in items.withIndex()) {
        val outcome = withContext(Dispatchers.IO) {
          runCatching {
            val src = BackgroundRemoverEngine.decodeSourceBitmap(context, item.uri)
            val mask = BackgroundRemoverEngine.computeConfidenceMask(context, src, mode, apiKey)
            val cutout = BackgroundRemoverEngine.applyThresholdMask(src, mask, thresh, feather)
            val saved = BackgroundRemoverEngine.saveCutoutWebpToNoBgGallery(
              context = context,
              cutoutBitmap = cutout,
              sourceName = item.name,
              webpQuality = quality,
            )
            src.recycle()
            cutout.recycle()
            BgBatchResultItem(sourceName = item.name, engineLabel = mask.usedEngineLabel, saved = saved)
          }
        }
        outcome.onSuccess { newResults.add(it) }
          .onFailure { failures++ }
        _uiState.update { it.copy(progressCurrent = idx + 1) }
      }
      _uiState.update { s ->
        s.copy(
          isProcessing = false,
          batchResults = (newResults + s.batchResults).take(50),
          statusMessage = if (failures == 0) {
            "Batch selesai! ${newResults.size} file .webp (nama asli) disimpan di /Galeri/Pictures/NoBG"
          } else {
            "${newResults.size} berhasil ke /Pictures/NoBG, $failures gagal"
          },
        )
      }
    }
  }

  fun clearStatusMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }
}
