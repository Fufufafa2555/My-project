package com.saya.akan.lawan.feature_zip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saya.akan.lawan.data.FileWorkspaceRepository
import com.saya.akan.lawan.domain.ApkEntryInfo
import com.saya.akan.lawan.domain.FileNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ArchiveUiState(
  val archiveFile: File? = null,
  val archiveDisplayName: String = "",
  val allEntries: List<ApkEntryInfo> = emptyList(),
  val currentFolderPrefix: String = "",
  val selectedEntries: Set<String> = emptySet(),
  val isLoading: Boolean = false,
  val integrityReport: ArchiveIntegrityReport? = null,
  val statusMessage: String? = null,
) {
  val isZipEditable: Boolean
    get() = archiveFile?.name?.lowercase()?.let {
      it.endsWith(".zip") || it.endsWith(".jar") || it.endsWith(".aar") || it.endsWith(".apk")
    } == true

  val visibleItems: List<ApkEntryInfo>
    get() {
      val prefix = currentFolderPrefix
      val seenDirs = mutableSetOf<String>()
      val result = mutableListOf<ApkEntryInfo>()
      for (e in allEntries) {
        if (!e.path.startsWith(prefix)) continue
        val rest = e.path.removePrefix(prefix)
        if (rest.isEmpty()) continue
        val slashIdx = rest.indexOf('/')
        if (slashIdx >= 0) {
          val dirName = rest.substring(0, slashIdx + 1)
          val fullDir = prefix + dirName
          if (seenDirs.add(fullDir)) {
            result.add(ApkEntryInfo(fullDir, 0L, 0L, 0L, 0, isDirectory = true, lastModified = e.lastModified))
          }
        } else {
          result.add(e)
        }
      }
      return result.sortedWith(compareBy<ApkEntryInfo> { !it.isDirectory }.thenBy { it.path })
    }
}

class ArchiveManagerViewModel(
  private val repository: FileWorkspaceRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(ArchiveUiState())
  val uiState: StateFlow<ArchiveUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      val root = repository.ensureWorkspaceInitialized()
      val defaultZip = File(root, "Samples/sample_bundle.zip")
      if (defaultZip.exists()) {
        openLocalArchive(defaultZip, defaultZip.name)
      }
    }
  }

  fun openFileNode(node: FileNode) {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true) }
      runCatching {
        val local = repository.materializeToLocalFile(node.pathOrUri, node.name)
        openLocalArchive(local, node.name)
      }.onFailure { err ->
        _uiState.update { it.copy(isLoading = false, statusMessage = "Failed to open archive: ${err.message}") }
      }
    }
  }

  fun openLocalArchive(file: File, displayName: String) {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true, integrityReport = null) }
      runCatching {
        val entries = withContext(Dispatchers.IO) { ArchiveEngine.listEntries(file) }
        _uiState.update {
          it.copy(
            archiveFile = file,
            archiveDisplayName = displayName,
            allEntries = entries,
            currentFolderPrefix = "",
            selectedEntries = emptySet(),
            isLoading = false,
          )
        }
      }.onFailure { err ->
        _uiState.update { it.copy(isLoading = false, statusMessage = "Archive read error: ${err.message}") }
      }
    }
  }

  fun enterDirectory(dirPath: String) {
    _uiState.update { it.copy(currentFolderPrefix = dirPath, selectedEntries = emptySet()) }
  }

  fun navigateUp(): Boolean {
    val cur = _uiState.value.currentFolderPrefix.trimEnd('/')
    if (cur.isEmpty()) return false
    val parent = if ('/' in cur) cur.substringBeforeLast('/') + "/" else ""
    _uiState.update { it.copy(currentFolderPrefix = parent, selectedEntries = emptySet()) }
    return true
  }

  fun toggleSelect(path: String) {
    _uiState.update { state ->
      val next = state.selectedEntries.toMutableSet()
      if (!next.add(path)) next.remove(path)
      state.copy(selectedEntries = next)
    }
  }

  fun extractAllOrSelected(entryPaths: List<String>) {
    val file = _uiState.value.archiveFile ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true) }
      runCatching {
        val root = repository.getWorkspaceRootPath()
        val destDir = File(root, "Extracted/${file.nameWithoutExtension}")
        val count = withContext(Dispatchers.IO) {
          ArchiveEngine.extractSelected(file, entryPaths, destDir)
        }
        _uiState.update {
          it.copy(
            isLoading = false,
            selectedEntries = emptySet(),
            statusMessage = "Extracted $count file(s) to MK_Workspace/Extracted/${file.nameWithoutExtension}",
          )
        }
      }.onFailure { err ->
        _uiState.update { it.copy(isLoading = false, statusMessage = "Extract failed: ${err.message}") }
      }
    }
  }

  fun addEntryFromText(entryName: String, content: String) {
    val file = _uiState.value.archiveFile ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true) }
      runCatching {
        val fullPath = _uiState.value.currentFolderPrefix + entryName.trimStart('/')
        withContext(Dispatchers.IO) {
          ArchiveEngine.addFilesToZip(file, mapOf(fullPath to content.toByteArray()))
        }
        openLocalArchive(file, _uiState.value.archiveDisplayName)
        _uiState.update { it.copy(statusMessage = "Added '$fullPath' to archive") }
      }.onFailure { err ->
        _uiState.update { it.copy(isLoading = false, statusMessage = "Add entry failed: ${err.message}") }
      }
    }
  }

  fun deleteSelectedEntries() {
    val file = _uiState.value.archiveFile ?: return
    val toDelete = _uiState.value.selectedEntries
    if (toDelete.isEmpty()) return
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true) }
      runCatching {
        withContext(Dispatchers.IO) {
          ArchiveEngine.deleteEntriesFromZip(file, toDelete)
        }
        openLocalArchive(file, _uiState.value.archiveDisplayName)
        _uiState.update { it.copy(statusMessage = "Deleted ${toDelete.size} entry(s)") }
      }.onFailure { err ->
        _uiState.update { it.copy(isLoading = false, statusMessage = "Delete failed: ${err.message}") }
      }
    }
  }

  fun testIntegrity() {
    val file = _uiState.value.archiveFile ?: return
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true) }
      runCatching {
        val report = withContext(Dispatchers.IO) { ArchiveEngine.testIntegrity(file) }
        _uiState.update { it.copy(isLoading = false, integrityReport = report) }
      }.onFailure { err ->
        _uiState.update { it.copy(isLoading = false, statusMessage = "Integrity test error: ${err.message}") }
      }
    }
  }

  fun dismissIntegrityReport() {
    _uiState.update { it.copy(integrityReport = null) }
  }

  fun clearStatus() {
    _uiState.update { it.copy(statusMessage = null) }
  }
}
