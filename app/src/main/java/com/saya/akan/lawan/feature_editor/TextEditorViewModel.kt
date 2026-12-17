package com.saya.akan.lawan.feature_editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saya.akan.lawan.data.FileWorkspaceRepository
import com.saya.akan.lawan.data.ThemePreferencesRepository
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.StorageSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

data class EditorTab(
  val id: String = UUID.randomUUID().toString(),
  val title: String,
  val pathOrUri: String,
  val source: StorageSource,
  val content: String,
  val savedContent: String,
  val encodingName: String,
  val language: CodeLanguage,
  val undoStack: List<String> = emptyList(),
  val redoStack: List<String> = emptyList(),
) {
  val isDirty: Boolean get() = content != savedContent
}

data class TextEditorUiState(
  val tabs: List<EditorTab> = emptyList(),
  val activeTabIndex: Int = 0,
  val searchQuery: String = "",
  val replaceQuery: String = "",
  val showFindReplace: Boolean = false,
  val statusMessage: String? = null,
) {
  val activeTab: EditorTab? get() = tabs.getOrNull(activeTabIndex)
}

class TextEditorViewModel(
  private val repository: FileWorkspaceRepository,
  private val themePreferences: ThemePreferencesRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(TextEditorUiState())
  val uiState: StateFlow<TextEditorUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      val root = repository.ensureWorkspaceInitialized()
      val ktFile = File(root, "Projects/HelloMK.kt")
      val smaliFile = File(root, "Projects/MainActivity.smali")
      val initialTabs = mutableListOf<EditorTab>()
      if (ktFile.exists()) {
        initialTabs.add(loadLocalTab(ktFile))
      }
      if (smaliFile.exists()) {
        initialTabs.add(loadLocalTab(smaliFile))
      }
      if (initialTabs.isNotEmpty() && _uiState.value.tabs.isEmpty()) {
        _uiState.update { it.copy(tabs = initialTabs, activeTabIndex = 0) }
      }
    }
  }

  private fun loadLocalTab(file: File): EditorTab {
    val decoded = TextEncodingDetector.detectAndDecode(file.readBytes())
    return EditorTab(
      title = file.name,
      pathOrUri = file.absolutePath,
      source = StorageSource.LOCAL_WORKSPACE,
      content = decoded.text,
      savedContent = decoded.text,
      encodingName = decoded.encodingName,
      language = TextEncodingDetector.detectLanguage(file.name),
    )
  }

  fun openFileNode(node: FileNode) {
    val existingIdx = _uiState.value.tabs.indexOfFirst { it.pathOrUri == node.pathOrUri }
    if (existingIdx >= 0) {
      _uiState.update { it.copy(activeTabIndex = existingIdx) }
      return
    }
    viewModelScope.launch {
      runCatching {
        val bytes = repository.readBytes(node.pathOrUri, node.source)
        val decoded = TextEncodingDetector.detectAndDecode(bytes)
        val tab = EditorTab(
          title = node.name,
          pathOrUri = node.pathOrUri,
          source = node.source,
          content = decoded.text,
          savedContent = decoded.text,
          encodingName = decoded.encodingName,
          language = TextEncodingDetector.detectLanguage(node.name),
        )
        _uiState.update {
          val next = it.tabs + tab
          it.copy(tabs = next, activeTabIndex = next.lastIndex)
        }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = "Failed to open file: ${err.message}") }
      }
    }
  }

  fun switchTab(index: Int) {
    if (index in _uiState.value.tabs.indices) {
      _uiState.update { it.copy(activeTabIndex = index) }
    }
  }

  fun closeTab(index: Int) {
    val tabs = _uiState.value.tabs
    if (index !in tabs.indices) return
    val next = tabs.toMutableList().apply { removeAt(index) }
    val nextIdx = if (next.isEmpty()) 0 else _uiState.value.activeTabIndex.coerceAtMost(next.lastIndex)
    _uiState.update { it.copy(tabs = next, activeTabIndex = nextIdx) }
  }

  fun updateActiveContent(newText: String, autoIndentEnabled: Boolean) {
    val tab = _uiState.value.activeTab ?: return
    if (newText == tab.content) return

    val finalText = if (autoIndentEnabled && newText.length == tab.content.length + 1) {
      applyAutoIndentIfNewline(tab.content, newText)
    } else {
      newText
    }

    val nextUndo = (tab.undoStack + tab.content).takeLast(60)
    updateActiveTab(tab.copy(content = finalText, undoStack = nextUndo, redoStack = emptyList()))
  }

  fun undo() {
    val tab = _uiState.value.activeTab ?: return
    if (tab.undoStack.isEmpty()) return
    val prev = tab.undoStack.last()
    updateActiveTab(
      tab.copy(
        content = prev,
        undoStack = tab.undoStack.dropLast(1),
        redoStack = (tab.redoStack + tab.content).takeLast(60),
      )
    )
  }

  fun redo() {
    val tab = _uiState.value.activeTab ?: return
    if (tab.redoStack.isEmpty()) return
    val nextVal = tab.redoStack.last()
    updateActiveTab(
      tab.copy(
        content = nextVal,
        undoStack = (tab.undoStack + tab.content).takeLast(60),
        redoStack = tab.redoStack.dropLast(1),
      )
    )
  }

  fun toggleFindReplace() {
    _uiState.update { it.copy(showFindReplace = !it.showFindReplace) }
  }

  fun updateSearchQuery(q: String) {
    _uiState.update { it.copy(searchQuery = q) }
  }

  fun updateReplaceQuery(r: String) {
    _uiState.update { it.copy(replaceQuery = r) }
  }

  fun replaceAll() {
    val tab = _uiState.value.activeTab ?: return
    val query = _uiState.value.searchQuery
    val repl = _uiState.value.replaceQuery
    if (query.isEmpty()) return
    val updated = tab.content.replace(query, repl, ignoreCase = false)
    if (updated != tab.content) {
      updateActiveTab(tab.copy(content = updated, undoStack = (tab.undoStack + tab.content).takeLast(60)))
      _uiState.update { it.copy(statusMessage = "Replaced occurrences of '$query'") }
    } else {
      _uiState.update { it.copy(statusMessage = "No matches found for '$query'") }
    }
  }

  fun setLanguage(lang: CodeLanguage) {
    val tab = _uiState.value.activeTab ?: return
    updateActiveTab(tab.copy(language = lang))
  }

  fun adjustFontSize(newSizeSp: Int) {
    viewModelScope.launch { themePreferences.setEditorFontSize(newSizeSp) }
  }

  fun toggleAutoIndent(enabled: Boolean) {
    viewModelScope.launch { themePreferences.setAutoIndent(enabled) }
  }

  fun saveActiveTab() {
    val tab = _uiState.value.activeTab ?: return
    viewModelScope.launch {
      runCatching {
        repository.writeBytes(tab.pathOrUri, tab.source, tab.content.toByteArray(StandardCharsets.UTF_8))
        updateActiveTab(tab.copy(savedContent = tab.content, encodingName = "UTF-8"))
        _uiState.update { it.copy(statusMessage = "Saved '${tab.title}' (UTF-8)") }
      }.onFailure { err ->
        _uiState.update { it.copy(statusMessage = "Save failed: ${err.message}") }
      }
    }
  }

  fun clearStatus() {
    _uiState.update { it.copy(statusMessage = null) }
  }

  private fun updateActiveTab(updated: EditorTab) {
    _uiState.update { state ->
      val list = state.tabs.toMutableList()
      if (state.activeTabIndex in list.indices) {
        list[state.activeTabIndex] = updated
      }
      state.copy(tabs = list)
    }
  }

  private fun applyAutoIndentIfNewline(oldText: String, newText: String): String {
    var diffIdx = 0
    while (diffIdx < oldText.length && oldText[diffIdx] == newText[diffIdx]) diffIdx++
    if (diffIdx >= newText.length || newText[diffIdx] != '\n') return newText
    val lineStart = newText.lastIndexOf('\n', startIndex = (diffIdx - 1).coerceAtLeast(0)) + 1
    val prevLine = newText.substring(lineStart, diffIdx)
    val leadingSpaces = prevLine.takeWhile { it == ' ' || it == '\t' }
    val trimmed = prevLine.trimEnd()
    val extra = if (trimmed.endsWith("{") || trimmed.endsWith(":")) "    " else ""
    val indent = leadingSpaces + extra
    if (indent.isEmpty()) return newText
    return newText.substring(0, diffIdx + 1) + indent + newText.substring(diffIdx + 1)
  }
}
