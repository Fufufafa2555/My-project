package com.saya.akan.lawan.feature_image_tools

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.StorageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class QueuedImageItem(
  val uri: Uri,
  val name: String,
  val sizeBytes: Long,
)

data class ImageBatchUiState(
  val queue: List<QueuedImageItem> = emptyList(),
  val selectedIndex: Int = 0,
  val config: ImageResizeConfig = ImageResizeConfig(),
  val isProcessing: Boolean = false,
  val progressCurrent: Int = 0,
  val progressTotal: Int = 0,
  val results: List<ImageResizeOutcome> = emptyList(),
  val statusMessage: String? = null,
)

class ImageBatchResizerViewModel : ViewModel() {

  private val _uiState = MutableStateFlow(ImageBatchUiState())
  val uiState: StateFlow<ImageBatchUiState> = _uiState.asStateFlow()

  fun addFromFileNode(node: FileNode) {
    addFromFileNodes(listOf(node))
  }

  fun addFromFileNodes(nodes: List<FileNode>) {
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
      val deduped = (state.queue + newItems).distinctBy { it.uri.toString() }
      state.copy(
        queue = deduped,
        selectedIndex = (deduped.size - 1).coerceAtLeast(0),
        statusMessage = "${newItems.size} gambar ditambahkan ke antrean",
      )
    }
  }

  fun addFromPickedUris(context: Context, uris: List<Uri>) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      val items = withContext(Dispatchers.IO) {
        uris.map { uri ->
          var name = uri.lastPathSegment?.substringAfterLast('/') ?: "image.jpg"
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
      _uiState.update { state ->
        val merged = (state.queue + items).distinctBy { it.uri.toString() }
        state.copy(
          queue = merged,
          selectedIndex = state.selectedIndex.coerceIn(0, (merged.size - 1).coerceAtLeast(0)),
          statusMessage = "${items.size} gambar ditambahkan ke antrean",
        )
      }
    }
  }

  fun selectQueueItem(index: Int) {
    _uiState.update { it.copy(selectedIndex = index.coerceIn(0, (it.queue.size - 1).coerceAtLeast(0))) }
  }

  fun removeQueueItem(index: Int) {
    _uiState.update { state ->
      val next = state.queue.toMutableList().apply { if (index in indices) removeAt(index) }
      state.copy(
        queue = next,
        selectedIndex = state.selectedIndex.coerceIn(0, (next.size - 1).coerceAtLeast(0)),
      )
    }
  }

  fun clearQueue() {
    _uiState.update { it.copy(queue = emptyList(), selectedIndex = 0) }
  }

  fun updateConfig(transform: (ImageResizeConfig) -> ImageResizeConfig) {
    _uiState.update { it.copy(config = transform(it.config)) }
  }

  fun processSingleSelected(context: Context) {
    val state = _uiState.value
    val item = state.queue.getOrNull(state.selectedIndex) ?: return
    runBatch(context, listOf(item))
  }

  fun processAllBatch(context: Context) {
    val items = _uiState.value.queue
    if (items.isEmpty()) return
    runBatch(context, items)
  }

  private fun runBatch(context: Context, items: List<QueuedImageItem>) {
    val cfg = _uiState.value.config
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isProcessing = true,
          progressCurrent = 0,
          progressTotal = items.size,
          statusMessage = null,
        )
      }
      val outList = mutableListOf<ImageResizeOutcome>()
      var failures = 0
      for ((idx, item) in items.withIndex()) {
        val res = withContext(Dispatchers.IO) {
          runCatching {
            ImageBatchResizerEngine.resizeAndSaveToBatchGallery(
              context = context,
              sourceUri = item.uri,
              sourceName = item.name,
              sourceSizeBytes = item.sizeBytes,
              config = cfg,
            )
          }
        }
        res.onSuccess { outList.add(it) }
          .onFailure { failures++ }
        _uiState.update { it.copy(progressCurrent = idx + 1) }
      }
      _uiState.update { state ->
        state.copy(
          isProcessing = false,
          results = (outList + state.results).take(50),
          statusMessage = if (failures == 0) {
            "Selesai! ${outList.size} file .jpg disimpan ke /Galeri/Pictures/batch"
          } else {
            "${outList.size} berhasil (.jpg di /Pictures/batch), $failures gagal"
          },
        )
      }
    }
  }

  fun clearStatusMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }
}
