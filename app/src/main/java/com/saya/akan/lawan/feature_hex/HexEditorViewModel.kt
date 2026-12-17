package com.saya.akan.lawan.feature_hex

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saya.akan.lawan.data.FileWorkspaceRepository
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.StorageSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.nio.charset.StandardCharsets

data class HexEditorUiState(
  val fileName: String = "",
  val pathOrUri: String = "",
  val source: StorageSource = StorageSource.LOCAL_WORKSPACE,
  val bytes: ByteArray = ByteArray(0),
  val originalBytes: ByteArray = ByteArray(0),
  val modifiedOffsets: Set<Int> = emptySet(),
  val selectedOffset: Int? = null,
  val pageStartOffset: Int = 0,
  val pageSize: Int = 2048,
  val undoHistory: List<Pair<Int, Byte>> = emptyList(),
  val statusMessage: String? = null,
) {
  val hasUnsavedChanges: Boolean get() = modifiedOffsets.isNotEmpty()
  val totalBytes: Int get() = bytes.size
}

class HexEditorViewModel(
  private val repository: FileWorkspaceRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(HexEditorUiState())
  val uiState: StateFlow<HexEditorUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      val root = repository.ensureWorkspaceInitialized()
      val sampleZip = File(root, "Samples/sample_bundle.zip")
      if (sampleZip.exists() && _uiState.value.bytes.isEmpty()) {
        loadBytes(sampleZip.name, sampleZip.absolutePath, StorageSource.LOCAL_WORKSPACE, sampleZip.readBytes())
      }
    }
  }

  fun openFileNode(node: FileNode) {
    viewModelScope.launch {
      runCatching {
        val raw = repository.readBytes(node.pathOrUri, node.source)
        val capped = if (raw.size > 4 * 1024 * 1024) {
          _uiState.update { it.copy(statusMessage = "File > 4 MB: loaded first 4 MB window for safe editing.") }
          raw.copyOf(4 * 1024 * 1024)
        } else {
          raw
        }
        loadBytes(node.name, node.pathOrUri, node.source, capped)
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = "Hex load error: ${err.message}") }
      }
    }
  }

  private fun loadBytes(name: String, path: String, source: StorageSource, data: ByteArray) {
    _uiState.value = HexEditorUiState(
      fileName = name,
      pathOrUri = path,
      source = source,
      bytes = data.copyOf(),
      originalBytes = data.copyOf(),
      modifiedOffsets = emptySet(),
      selectedOffset = if (data.isNotEmpty()) 0 else null,
      pageStartOffset = 0,
    )
  }

  fun selectOffset(offset: Int) {
    if (offset in 0 until _uiState.value.bytes.size) {
      _uiState.update { it.copy(selectedOffset = offset) }
    }
  }

  fun jumpToOffset(offsetInput: String) {
    val clean = offsetInput.trim()
    val parsed = if (clean.startsWith("0x", true)) {
      clean.substring(2).toIntOrNull(16)
    } else {
      clean.toIntOrNull(16) ?: clean.toIntOrNull(10)
    }
    if (parsed == null || parsed !in 0 until _uiState.value.bytes.size) {
      _uiState.update { it.copy(statusMessage = "Offset out of range (0..0x${(_uiState.value.bytes.size - 1).coerceAtLeast(0).toString(16)})") }
      return
    }
    val alignedPage = (parsed / _uiState.value.pageSize) * _uiState.value.pageSize
    _uiState.update { it.copy(pageStartOffset = alignedPage, selectedOffset = parsed) }
  }

  fun nextPage() {
    val s = _uiState.value
    val next = s.pageStartOffset + s.pageSize
    if (next < s.bytes.size) {
      _uiState.update { it.copy(pageStartOffset = next) }
    }
  }

  fun prevPage() {
    val s = _uiState.value
    val prev = (s.pageStartOffset - s.pageSize).coerceAtLeast(0)
    _uiState.update { it.copy(pageStartOffset = prev) }
  }

  fun searchBytes(query: String, isHexMode: Boolean) {
    val data = _uiState.value.bytes
    if (data.isEmpty() || query.isBlank()) return
    val pattern = if (isHexMode) {
      val tokens = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
      val parsed = tokens.mapNotNull { it.toIntOrNull(16)?.takeIf { v -> v in 0..255 }?.toByte() }
      if (parsed.size != tokens.size || parsed.isEmpty()) {
        _uiState.update { it.copy(statusMessage = "Invalid hex byte pattern (example: 50 4B 03 04)") }
        return
      }
      parsed.toByteArray()
    } else {
      query.toByteArray(StandardCharsets.UTF_8)
    }

    val startFrom = ((_uiState.value.selectedOffset ?: -1) + 1).coerceAtLeast(0)
    val matchOffset = findPattern(data, pattern, startFrom) ?: findPattern(data, pattern, 0)
    if (matchOffset == null) {
      _uiState.update { it.copy(statusMessage = "Byte sequence not found") }
    } else {
      val page = (matchOffset / _uiState.value.pageSize) * _uiState.value.pageSize
      _uiState.update {
        it.copy(
          pageStartOffset = page,
          selectedOffset = matchOffset,
          statusMessage = "Found at 0x${matchOffset.toString(16).uppercase().padStart(8, '0')}",
        )
      }
    }
  }

  fun editByte(offset: Int, hexInput: String) {
    val clean = hexInput.trim()
    if (!Regex("^[0-9a-fA-F]{1,2}$").matches(clean)) {
      _uiState.update { it.copy(statusMessage = "Invalid byte '$hexInput'. Must be 00..FF.") }
      return
    }
    val newVal = clean.toInt(16).toByte()
    val s = _uiState.value
    if (offset !in s.bytes.indices) return
    val prevByte = s.bytes[offset]
    if (prevByte == newVal) return

    val updatedBytes = s.bytes.copyOf()
    updatedBytes[offset] = newVal
    val nextMods = s.modifiedOffsets.toMutableSet()
    if (updatedBytes[offset] == s.originalBytes[offset]) nextMods.remove(offset) else nextMods.add(offset)

    _uiState.update {
      it.copy(
        bytes = updatedBytes,
        modifiedOffsets = nextMods,
        undoHistory = (it.undoHistory + (offset to prevByte)).takeLast(100),
      )
    }
  }

  fun undoLastByte() {
    val s = _uiState.value
    if (s.undoHistory.isEmpty()) return
    val (off, prevByte) = s.undoHistory.last()
    val updated = s.bytes.copyOf()
    if (off in updated.indices) updated[off] = prevByte
    val nextMods = s.modifiedOffsets.toMutableSet()
    if (off in updated.indices && updated[off] == s.originalBytes[off]) nextMods.remove(off) else nextMods.add(off)
    _uiState.update {
      it.copy(bytes = updated, modifiedOffsets = nextMods, undoHistory = s.undoHistory.dropLast(1))
    }
  }

  fun saveChanges() {
    val s = _uiState.value
    if (s.pathOrUri.isBlank() || s.bytes.isEmpty()) return
    viewModelScope.launch {
      runCatching {
        repository.writeBytes(s.pathOrUri, s.source, s.bytes)
        _uiState.update {
          it.copy(
            originalBytes = s.bytes.copyOf(),
            modifiedOffsets = emptySet(),
            statusMessage = "Saved ${s.fileName} (${s.bytes.size} bytes)",
          )
        }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = "Save failed: ${err.message}") }
      }
    }
  }

  fun clearStatus() {
    _uiState.update { it.copy(statusMessage = null) }
  }

  private fun findPattern(haystack: ByteArray, needle: ByteArray, start: Int): Int? {
    if (needle.isEmpty() || needle.size > haystack.size) return null
    for (i in start..(haystack.size - needle.size)) {
      var ok = true
      for (j in needle.indices) {
        if (haystack[i + j] != needle[j]) {
          ok = false
          break
        }
      }
      if (ok) return i
    }
    return null
  }
}
