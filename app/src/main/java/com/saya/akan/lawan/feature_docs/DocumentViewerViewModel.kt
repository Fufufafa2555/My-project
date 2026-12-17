package com.saya.akan.lawan.feature_docs

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saya.akan.lawan.data.FileWorkspaceRepository
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.StorageSource
import com.saya.akan.lawan.domain.categorizeExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DocumentViewerUiState(
  val currentFile: FileNode? = null,
  val isLoading: Boolean = false,
  val parsedDocument: ParsedDocument? = null,
  val pdfPageIndex: Int = 0,
  val pdfBitmap: Bitmap? = null,
  val pdfZoom: Float = 1.0f,
  val selectedSheetIndex: Int = 0,
  val selectedSlideIndex: Int = 0,
  val textFontSizeSp: Int = 14,
  val searchQuery: String = "",
  val errorMessage: String? = null,
)

class DocumentViewerViewModel(
  private val repository: FileWorkspaceRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(DocumentViewerUiState())
  val uiState: StateFlow<DocumentViewerUiState> = _uiState.asStateFlow()

  fun openFileNode(node: FileNode) {
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          currentFile = node,
          isLoading = true,
          errorMessage = null,
          pdfPageIndex = 0,
          pdfBitmap = null,
          selectedSheetIndex = 0,
          selectedSlideIndex = 0,
          searchQuery = "",
        )
      }
      runCatching {
        withContext(Dispatchers.IO) {
          val local = repository.materializeToLocalFile(node.pathOrUri, node.name)
          val doc = DocumentReaderEngine.parseDocument(local, node.name)
          val firstBitmap = if (doc is ParsedDocument.PdfDocument && doc.pageCount > 0) {
            DocumentReaderEngine.renderPdfPage(doc.localFile, 0, 1080)
          } else null
          doc to firstBitmap
        }
      }.onSuccess { (doc, bmp) ->
        repository.recordRecentFile(node, "Document Viewer (${doc.formatLabel})")
        _uiState.update {
          it.copy(
            isLoading = false,
            parsedDocument = doc,
            pdfBitmap = bmp,
          )
        }
      }.onFailure { err ->
        _uiState.update {
          it.copy(
            isLoading = false,
            parsedDocument = null,
            errorMessage = "Gagal membaca dokumen: ${err.message}",
          )
        }
      }
    }
  }

  fun openExternalUri(uri: Uri, displayName: String, mimeType: String) {
    val ext = displayName.substringAfterLast('.', "")
    val node = FileNode(
      id = uri.toString(),
      name = displayName,
      pathOrUri = uri.toString(),
      isDirectory = false,
      sizeBytes = 0L,
      lastModifiedMillis = System.currentTimeMillis(),
      mimeType = mimeType,
      extension = ext,
      category = categorizeExtension(ext, false, mimeType),
      source = StorageSource.SAF_TREE,
    )
    openFileNode(node)
  }

  fun goToPdfPage(newIndex: Int) {
    val doc = _uiState.value.parsedDocument as? ParsedDocument.PdfDocument ?: return
    val clamped = newIndex.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0))
    val width = (1080 * _uiState.value.pdfZoom).toInt().coerceIn(480, 2200)
    viewModelScope.launch {
      _uiState.update { it.copy(pdfPageIndex = clamped, isLoading = true) }
      val bmp = runCatching {
        withContext(Dispatchers.IO) {
          DocumentReaderEngine.renderPdfPage(doc.localFile, clamped, width)
        }
      }.getOrNull()
      _uiState.update { it.copy(pdfBitmap = bmp, isLoading = false) }
    }
  }

  fun setPdfZoom(zoom: Float) {
    val clampedZoom = zoom.coerceIn(0.75f, 2.0f)
    _uiState.update { it.copy(pdfZoom = clampedZoom) }
    goToPdfPage(_uiState.value.pdfPageIndex)
  }

  fun selectExcelSheet(index: Int) {
    _uiState.update { it.copy(selectedSheetIndex = index) }
  }

  fun selectSlide(index: Int) {
    val ppt = _uiState.value.parsedDocument as? ParsedDocument.PowerPointDocument ?: return
    val clamped = index.coerceIn(0, (ppt.slides.size - 1).coerceAtLeast(0))
    _uiState.update { it.copy(selectedSlideIndex = clamped) }
  }

  fun adjustFontSize(delta: Int) {
    _uiState.update { it.copy(textFontSizeSp = (it.textFontSizeSp + delta).coerceIn(10, 24)) }
  }

  fun updateSearchQuery(query: String) {
    _uiState.update { it.copy(searchQuery = query) }
  }
}
