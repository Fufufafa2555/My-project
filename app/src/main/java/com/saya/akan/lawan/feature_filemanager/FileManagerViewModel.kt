package com.saya.akan.lawan.feature_filemanager

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saya.akan.lawan.data.BookmarkEntity
import com.saya.akan.lawan.data.DirectoryHistoryEntity
import com.saya.akan.lawan.data.FileWorkspaceRepository
import com.saya.akan.lawan.data.RecentFileEntity
import com.saya.akan.lawan.data.ThemePreferencesRepository
import com.saya.akan.lawan.domain.BreadcrumbItem
import com.saya.akan.lawan.domain.ClipboardOpType
import com.saya.akan.lawan.domain.FileCategory
import com.saya.akan.lawan.domain.FileClipboard
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.FileProperties
import com.saya.akan.lawan.domain.FileViewMode
import com.saya.akan.lawan.domain.PaneSide
import com.saya.akan.lawan.domain.SortField
import com.saya.akan.lawan.domain.SortOrder
import com.saya.akan.lawan.domain.StorageSource
import com.saya.akan.lawan.domain.StorageStatsInfo
import com.saya.akan.lawan.feature_zip.ArchiveEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class FileFilterPreset(val label: String) {
  ALL("Semua File"),
  FOLDERS_ONLY("Folder Saja"),
  APK_AND_ARCHIVE("APK & Arsip"),
  IMAGES("Gambar"),
  MEDIA("Audio & Video"),
  DOCUMENTS("Dokumen (PDF / Office)"),
  CODE_AND_TEXT("Kode & Teks"),
}

data class NavLocationSnapshot(
  val title: String,
  val currentPathOrUri: String,
  val source: StorageSource,
  val treeRootUri: String? = null,
  val breadcrumbs: List<BreadcrumbItem> = emptyList(),
)

data class PaneState(
  val side: PaneSide,
  val title: String = "0",
  val currentPathOrUri: String = "",
  val source: StorageSource = StorageSource.LOCAL_WORKSPACE,
  val treeRootUri: String? = null,
  val breadcrumbs: List<BreadcrumbItem> = emptyList(),
  val rawItems: List<FileNode> = emptyList(),
  val displayedItems: List<FileNode> = emptyList(),
  val backStack: List<NavLocationSnapshot> = emptyList(),
  val forwardStack: List<NavLocationSnapshot> = emptyList(),
  val isLoading: Boolean = false,
) {
  val folderCount: Int get() = displayedItems.count { it.isDirectory }
  val fileCount: Int get() = displayedItems.count { !it.isDirectory }
  val canGoBack: Boolean get() = backStack.isNotEmpty()
  val canGoForward: Boolean get() = forwardStack.isNotEmpty()
  val canGoUp: Boolean get() = breadcrumbs.size > 1
  val displayPathHeader: String
    get() = if (source == StorageSource.LOCAL_WORKSPACE) {
      val idx = currentPathOrUri.indexOf("MK_Workspace")
      when {
        idx >= 0 -> "/" + currentPathOrUri.substring(idx)
        currentPathOrUri.isNotBlank() -> currentPathOrUri.trimEnd('/') + "/"
        else -> "/storage/emulated/0/"
      }
    } else {
      breadcrumbs.joinToString("/") { it.label }.let { "/$it/" }
    }
}

data class FileManagerUiState(
  val leftPane: PaneState = PaneState(side = PaneSide.LEFT),
  val rightPane: PaneState = PaneState(side = PaneSide.RIGHT),
  val activeSide: PaneSide = PaneSide.LEFT,
  val storageVolumes: List<StorageStatsInfo> = emptyList(),
  val searchQuery: String = "",
  val isSearchVisible: Boolean = false,
  val isRecursiveSearch: Boolean = false,
  val filterPreset: FileFilterPreset = FileFilterPreset.ALL,
  val filterExtension: String = "",
  val showHiddenFiles: Boolean = false,
  val homepagePath: String? = null,
  val leftHomepagePath: String? = null,
  val rightHomepagePath: String? = null,
  val hasStoragePermission: Boolean = true,
  val sortField: SortField = SortField.NAME,
  val sortOrder: SortOrder = SortOrder.ASC,
  val viewMode: FileViewMode = FileViewMode.LIST,
  val selectedIds: Set<String> = emptySet(),
  val clipboard: FileClipboard? = null,
  val inspectedProperties: FileProperties? = null,
  val statusMessage: String? = null,
) {
  val activePane: PaneState get() = if (activeSide == PaneSide.LEFT) leftPane else rightPane
  val inactivePane: PaneState get() = if (activeSide == PaneSide.LEFT) rightPane else leftPane
  val isSelectionMode: Boolean get() = selectedIds.isNotEmpty()
  val hasActiveFilter: Boolean
    get() = filterPreset != FileFilterPreset.ALL || filterExtension.isNotBlank()
}

class FileManagerViewModel(
  private val repository: FileWorkspaceRepository,
  private val themePreferences: ThemePreferencesRepository? = null,
) : ViewModel() {

  private val _uiState = MutableStateFlow(FileManagerUiState())
  val uiState: StateFlow<FileManagerUiState> = _uiState.asStateFlow()

  val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val directoryHistory: StateFlow<List<DirectoryHistoryEntity>> = repository.directoryHistory
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val recentFiles: StateFlow<List<RecentFileEntity>> = repository.recentFiles
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  init {
    viewModelScope.launch {
      repository.ensureWorkspaceInitialized()
      val prefsConfig = themePreferences?.themeConfig?.first()
      val showHidden = prefsConfig?.showHiddenFiles ?: false
      val volumes = repository.getLocalStorageVolumes()
      val defaultZero = repository.getInternalStorageZeroPath()

      val rawLeftHome = prefsConfig?.leftHomepagePath ?: prefsConfig?.homepagePath
      val rawRightHome = prefsConfig?.rightHomepagePath ?: prefsConfig?.homepagePath
      var recoveredFallback = false

      val leftPath = if (!rawLeftHome.isNullOrBlank()) {
        val f = File(rawLeftHome)
        if (f.exists() && f.isDirectory) {
          f.absolutePath
        } else {
          recoveredFallback = true
          themePreferences?.setLeftHomepagePath(null)
          defaultZero
        }
      } else defaultZero

      val rightPath = if (!rawRightHome.isNullOrBlank()) {
        val f = File(rawRightHome)
        if (f.exists() && f.isDirectory) {
          f.absolutePath
        } else {
          recoveredFallback = true
          themePreferences?.setRightHomepagePath(null)
          defaultZero
        }
      } else defaultZero

      val leftTitle = if (leftPath == defaultZero) "0" else File(leftPath).name.ifBlank { "0" }
      val rightTitle = if (rightPath == defaultZero) "0" else File(rightPath).name.ifBlank { "0" }

      val leftInitial = PaneState(
        side = PaneSide.LEFT,
        title = leftTitle,
        currentPathOrUri = leftPath,
        source = StorageSource.LOCAL_WORKSPACE,
        breadcrumbs = repository.buildLocalBreadcrumbs(leftPath),
        isLoading = true,
      )

      val rightInitial = PaneState(
        side = PaneSide.RIGHT,
        title = rightTitle,
        currentPathOrUri = rightPath,
        source = StorageSource.LOCAL_WORKSPACE,
        breadcrumbs = repository.buildLocalBreadcrumbs(rightPath),
        isLoading = true,
      )

      _uiState.update {
        it.copy(
          leftPane = leftInitial,
          rightPane = rightInitial,
          storageVolumes = volumes,
          showHiddenFiles = showHidden,
          homepagePath = leftPath,
          leftHomepagePath = leftPath,
          rightHomepagePath = rightPath,
          statusMessage = if (recoveredFallback) "Folder homepage hilang, dikembalikan ke default /storage/emulated/0" else null,
        )
      }
      loadPane(PaneSide.LEFT)
      loadPane(PaneSide.RIGHT)
    }

    themePreferences?.let { prefs ->
      viewModelScope.launch {
        prefs.themeConfig
          .map { it.showHiddenFiles }
          .distinctUntilChanged()
          .collect { showHidden ->
            syncShowHiddenFromPreferences(showHidden)
          }
      }
    }
  }

  fun onStoragePermissionStateChanged(granted: Boolean) {
    val previous = _uiState.value.hasStoragePermission
    _uiState.update { it.copy(hasStoragePermission = granted) }
    if (granted && !previous) {
      refreshAll()
    }
  }

  fun setActiveSide(side: PaneSide) {
    if (_uiState.value.activeSide != side) {
      _uiState.update { it.copy(activeSide = side, selectedIds = emptySet()) }
    }
  }

  fun refreshAll() {
    _uiState.update {
      it.copy(storageVolumes = repository.getLocalStorageVolumes())
    }
    loadPane(PaneSide.LEFT)
    loadPane(PaneSide.RIGHT)
  }

  fun refreshActive() {
    loadPane(_uiState.value.activeSide)
  }

  fun openStorageVolume(volume: StorageStatsInfo, side: PaneSide = _uiState.value.activeSide) {
    _uiState.update { it.copy(activeSide = side) }
    navigatePane(
      side = side,
      label = volume.label,
      pathOrUri = volume.pathOrUri,
      source = StorageSource.LOCAL_WORKSPACE,
      treeRootUri = null,
      pushHistory = true,
    )
  }

  fun openDirectoryInPane(side: PaneSide, node: FileNode) {
    if (!node.isDirectory) return
    _uiState.update { it.copy(activeSide = side) }
    navigatePane(
      side = side,
      label = node.name,
      pathOrUri = node.pathOrUri,
      source = node.source,
      treeRootUri = node.treeRootUri,
      pushHistory = true,
    )
  }

  fun navigateTo(
    label: String,
    pathOrUri: String,
    source: StorageSource,
    treeRootUri: String?,
    side: PaneSide = _uiState.value.activeSide,
  ) {
    _uiState.update { it.copy(activeSide = side) }
    navigatePane(side, label, pathOrUri, source, treeRootUri, pushHistory = true)
  }

  fun goUpInPane(side: PaneSide = _uiState.value.activeSide): Boolean {
    val pane = getPane(side)
    if (pane.breadcrumbs.size <= 1) return false
    val parent = pane.breadcrumbs[pane.breadcrumbs.size - 2]
    val newCrumbs = pane.breadcrumbs.dropLast(1)
    val snapshot = pane.toSnapshot()
    updatePane(side) {
      it.copy(
        title = parent.label,
        currentPathOrUri = parent.pathOrUri,
        source = parent.source,
        treeRootUri = parent.treeRootUri,
        breadcrumbs = newCrumbs,
        backStack = (it.backStack + snapshot).takeLast(30),
        forwardStack = emptyList(),
      )
    }
    loadPane(side)
    return true
  }

  fun goBackInActivePane(): Boolean {
    val side = _uiState.value.activeSide
    val pane = getPane(side)
    if (pane.backStack.isEmpty()) return false
    val prev = pane.backStack.last()
    val currentSnap = pane.toSnapshot()
    updatePane(side) {
      it.copy(
        title = prev.title,
        currentPathOrUri = prev.currentPathOrUri,
        source = prev.source,
        treeRootUri = prev.treeRootUri,
        breadcrumbs = prev.breadcrumbs,
        backStack = it.backStack.dropLast(1),
        forwardStack = (it.forwardStack + currentSnap).takeLast(30),
      )
    }
    loadPane(side)
    return true
  }

  fun goForwardInActivePane(): Boolean {
    val side = _uiState.value.activeSide
    val pane = getPane(side)
    if (pane.forwardStack.isEmpty()) return false
    val next = pane.forwardStack.last()
    val currentSnap = pane.toSnapshot()
    updatePane(side) {
      it.copy(
        title = next.title,
        currentPathOrUri = next.currentPathOrUri,
        source = next.source,
        treeRootUri = next.treeRootUri,
        breadcrumbs = next.breadcrumbs,
        backStack = (it.backStack + currentSnap).takeLast(30),
        forwardStack = it.forwardStack.dropLast(1),
      )
    }
    loadPane(side)
    return true
  }

  fun syncOtherPaneToActive() {
    val active = _uiState.value.activePane
    val otherSide = if (_uiState.value.activeSide == PaneSide.LEFT) PaneSide.RIGHT else PaneSide.LEFT
    navigatePane(
      side = otherSide,
      label = active.title,
      pathOrUri = active.currentPathOrUri,
      source = active.source,
      treeRootUri = active.treeRootUri,
      pushHistory = true,
    )
    setStatus("Panel disejajarkan ke '${active.title}'")
  }

  fun swapLeftAndRightPanes() {
    _uiState.update { s ->
      val newLeft = s.rightPane.copy(side = PaneSide.LEFT)
      val newRight = s.leftPane.copy(side = PaneSide.RIGHT)
      s.copy(
        leftPane = newLeft,
        rightPane = newRight,
        activeSide = if (s.activeSide == PaneSide.LEFT) PaneSide.RIGHT else PaneSide.LEFT,
        selectedIds = emptySet(),
      )
    }
    setStatus("Jendela kiri dan kanan ditukar")
  }

  fun toggleSearchVisible() {
    _uiState.update { state ->
      val nextVis = !state.isSearchVisible
      if (!nextVis) {
        val next = state.copy(isSearchVisible = false, searchQuery = "", isRecursiveSearch = false)
        recomputeDisplayedItems(next)
      } else {
        state.copy(isSearchVisible = true)
      }
    }
  }

  fun updateSearchQuery(query: String) {
    _uiState.update { state ->
      val next = state.copy(searchQuery = query, isRecursiveSearch = false)
      recomputeDisplayedItems(next)
    }
  }

  fun runRecursiveSearch() {
    val side = _uiState.value.activeSide
    val pane = getPane(side)
    val query = _uiState.value.searchQuery
    if (query.isBlank()) return
    viewModelScope.launch {
      updatePane(side) { it.copy(isLoading = true) }
      val found = repository.searchRecursive(pane.currentPathOrUri, pane.source, pane.treeRootUri, query)
      _uiState.update { state -> state.copy(isRecursiveSearch = true) }
      val s = _uiState.value
      updatePane(side) {
        it.copy(
          isLoading = false,
          displayedItems = applyFilterAndSort(
            items = found,
            query = "",
            filterPreset = s.filterPreset,
            filterExtension = s.filterExtension,
            showHiddenFiles = s.showHiddenFiles,
            sortField = s.sortField,
            sortOrder = s.sortOrder,
          ),
        )
      }
    }
  }

  fun setFilter(preset: FileFilterPreset, extensionFilter: String = "") {
    val cleanExt = extensionFilter.trim()
    _uiState.update { state ->
      val next = state.copy(filterPreset = preset, filterExtension = cleanExt)
      recomputeDisplayedItems(next).copy(
        statusMessage = if (preset == FileFilterPreset.ALL && cleanExt.isBlank()) {
          "Penyaringan dihapus"
        } else {
          "Saring aktif: ${preset.label}${if (cleanExt.isNotBlank()) " ($cleanExt)" else ""}"
        }
      )
    }
  }

  fun clearFilter() {
    setFilter(FileFilterPreset.ALL, "")
  }

  fun toggleShowHiddenFiles() {
    setShowHiddenFiles(!_uiState.value.showHiddenFiles)
  }

  fun setShowHiddenFiles(show: Boolean) {
    syncShowHiddenFromPreferences(show)
    setStatus(if (show) "File tersembunyi ditampilkan" else "File tersembunyi disembunyikan")
    themePreferences?.let { prefs ->
      viewModelScope.launch { prefs.setShowHiddenFiles(show) }
    }
  }

  private fun syncShowHiddenFromPreferences(show: Boolean) {
    if (_uiState.value.showHiddenFiles == show && _uiState.value.leftPane.rawItems.isNotEmpty()) return
    _uiState.update { state ->
      val next = state.copy(showHiddenFiles = show)
      recomputeDisplayedItems(next)
    }
  }

  fun setActiveAsHomepage() {
    val activeSide = _uiState.value.activeSide
    val pane = _uiState.value.activePane
    val path = pane.currentPathOrUri
    if (path.isBlank()) return
    val dir = File(path)
    if (pane.source == StorageSource.LOCAL_WORKSPACE && (!dir.exists() || !dir.isDirectory)) {
      setStatus("Folder tidak valid untuk dijadikan homepage")
      return
    }
    _uiState.update { state ->
      if (activeSide == PaneSide.LEFT) {
        state.copy(homepagePath = path, leftHomepagePath = path)
      } else {
        state.copy(homepagePath = path, rightHomepagePath = path)
      }
    }
    themePreferences?.let { prefs ->
      viewModelScope.launch {
        if (activeSide == PaneSide.LEFT) {
          prefs.setLeftHomepagePath(path)
        } else {
          prefs.setRightHomepagePath(path)
        }
      }
    }
    val sideName = if (activeSide == PaneSide.LEFT) "Panel Kiri" else "Panel Kanan"
    setStatus("Homepage $sideName disetel ke '$path'")
  }

  fun setSort(field: SortField, order: SortOrder) {
    _uiState.update { state ->
      val next = state.copy(sortField = field, sortOrder = order)
      recomputeDisplayedItems(next)
    }
  }

  fun toggleViewMode() {
    _uiState.update {
      it.copy(viewMode = if (it.viewMode == FileViewMode.LIST) FileViewMode.GRID else FileViewMode.LIST)
    }
  }

  fun toggleSelection(side: PaneSide, node: FileNode) {
    _uiState.update { state ->
      val baseSet = if (state.activeSide == side) state.selectedIds else emptySet()
      val next = baseSet.toMutableSet()
      if (!next.add(node.id)) next.remove(node.id)
      state.copy(activeSide = side, selectedIds = next)
    }
  }

  fun selectAllInActivePane() {
    _uiState.update { state ->
      state.copy(selectedIds = state.activePane.displayedItems.map { it.id }.toSet())
    }
  }

  fun clearSelection() {
    _uiState.update { it.copy(selectedIds = emptySet()) }
  }

  fun createFolder(name: String) {
    val side = _uiState.value.activeSide
    val pane = getPane(side)
    viewModelScope.launch {
      val ok = repository.createFolder(pane.currentPathOrUri, pane.source, pane.treeRootUri, name)
      setStatus(if (ok) "Folder '$name' dibuat" else "Gagal membuat folder")
      loadPane(side)
    }
  }

  fun createFile(name: String) {
    val side = _uiState.value.activeSide
    val pane = getPane(side)
    viewModelScope.launch {
      val node = repository.createFile(pane.currentPathOrUri, pane.source, pane.treeRootUri, name)
      setStatus(if (node != null) "File '${node.name}' dibuat" else "Gagal membuat file")
      loadPane(side)
    }
  }

  fun renameNode(side: PaneSide, node: FileNode, newName: String) {
    viewModelScope.launch {
      val ok = repository.renameNode(node, newName)
      setStatus(if (ok) "Diubah ke '$newName'" else "Gagal mengganti nama")
      loadPane(side)
    }
  }

  fun deleteNodes(side: PaneSide, nodes: List<FileNode>) {
    viewModelScope.launch {
      val count = repository.deleteNodes(nodes)
      _uiState.update { it.copy(selectedIds = emptySet()) }
      setStatus("Menghapus $count item")
      loadPane(side)
    }
  }

  fun transferNodesToOtherPane(sourceSide: PaneSide, nodes: List<FileNode>, isMove: Boolean) {
    if (nodes.isEmpty()) return
    val targetSide = if (sourceSide == PaneSide.LEFT) PaneSide.RIGHT else PaneSide.LEFT
    val targetPane = getPane(targetSide)
    viewModelScope.launch {
      updatePane(targetSide) { it.copy(isLoading = true) }
      val result = repository.copyOrMoveNodesDetailed(
        nodes = nodes,
        targetDirPathOrUri = targetPane.currentPathOrUri,
        targetSource = targetPane.source,
        targetTreeRootUri = targetPane.treeRootUri,
        isMove = isMove,
      )
      _uiState.update { it.copy(selectedIds = emptySet()) }
      setStatus(
        if (result.succeededCount > 0) "${if (isMove) "Memindahkan" else "Menyalin"} ${result.succeededCount} item ke ${targetPane.title}"
        else (result.errorMessage ?: "Gagal mentransfer item ke ${targetPane.title}")
      )
      loadPane(sourceSide)
      loadPane(targetSide)
    }
  }

  fun queueClipboard(op: ClipboardOpType, items: List<FileNode>) {
    if (items.isEmpty()) return
    _uiState.update {
      it.copy(
        clipboard = FileClipboard(op, items),
        selectedIds = emptySet(),
        statusMessage = "${items.size} item siap di-${op.name.lowercase()}",
      )
    }
  }

  fun pasteClipboardInActivePane() {
    val side = _uiState.value.activeSide
    val pane = getPane(side)
    val clip = _uiState.value.clipboard ?: return
    val isMove = clip.operation == ClipboardOpType.MOVE
    viewModelScope.launch {
      updatePane(side) { it.copy(isLoading = true) }
      val result = repository.copyOrMoveNodesDetailed(
        nodes = clip.items,
        targetDirPathOrUri = pane.currentPathOrUri,
        targetSource = pane.source,
        targetTreeRootUri = pane.treeRootUri,
        isMove = isMove,
      )
      _uiState.update { it.copy(clipboard = null) }
      setStatus(
        if (result.succeededCount > 0) "${if (isMove) "Dipindahkan" else "Disalin"} ${result.succeededCount} item"
        else (result.errorMessage ?: "Gagal menempel item")
      )
      loadPane(PaneSide.LEFT)
      loadPane(PaneSide.RIGHT)
    }
  }

  fun clearClipboard() {
    _uiState.update { it.copy(clipboard = null) }
  }

  fun compressSelectedToZip(zipName: String) {
    val side = _uiState.value.activeSide
    val pane = getPane(side)
    val selected = pane.displayedItems.filter { it.id in _uiState.value.selectedIds }
    if (selected.isEmpty()) return
    viewModelScope.launch {
      updatePane(side) { it.copy(isLoading = true) }
      _uiState.update { it.copy(selectedIds = emptySet()) }
      val cleanName = if (zipName.endsWith(".zip", true)) zipName else "$zipName.zip"
      runCatching {
        withContext(Dispatchers.IO) {
          val localSources = selected.map { node ->
            repository.materializeToLocalFile(node.pathOrUri, node.name)
          }
          if (pane.source == StorageSource.LOCAL_WORKSPACE) {
            ArchiveEngine.createZipArchive(localSources, File(pane.currentPathOrUri, cleanName))
          } else {
            val tmpZip = File(repository.getWorkspaceRootPath(), ".tmp_$cleanName")
            ArchiveEngine.createZipArchive(localSources, tmpZip)
            repository.createFile(pane.currentPathOrUri, pane.source, pane.treeRootUri, cleanName, tmpZip.readBytes())
            tmpZip.delete()
          }
        }
      }.onSuccess {
        setStatus("Arsip '$cleanName' dibuat")
      }.onFailure {
        setStatus("ZIP gagal: ${it.message}")
      }
      loadPane(side)
    }
  }

  fun inspectProperties(node: FileNode) {
    viewModelScope.launch {
      val props = repository.getFileProperties(node)
      _uiState.update { it.copy(inspectedProperties = props) }
    }
  }

  fun dismissProperties() {
    _uiState.update { it.copy(inspectedProperties = null) }
  }

  fun bookmarkActiveDirectory() {
    val pane = _uiState.value.activePane
    viewModelScope.launch {
      repository.addBookmark(pane.title, pane.currentPathOrUri, pane.source, pane.treeRootUri)
      setStatus("Bookmark '${pane.title}' disimpan")
    }
  }

  fun bookmarkNode(node: FileNode) {
    if (!node.isDirectory) return
    viewModelScope.launch {
      repository.addBookmark(node.name, node.pathOrUri, node.source, node.treeRootUri)
      setStatus("Bookmark '${node.name}' disimpan")
    }
  }

  fun removeBookmark(id: Long) {
    viewModelScope.launch { repository.removeBookmark(id) }
  }

  fun clearHistory() {
    viewModelScope.launch { repository.clearDirectoryHistory() }
  }

  fun clearRecentFiles() {
    viewModelScope.launch { repository.clearRecentFiles() }
  }

  fun recordOpenedFile(node: FileNode, tool: String) {
    viewModelScope.launch { repository.recordRecentFile(node, tool) }
  }

  fun clearStatusMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }

  private fun setStatus(msg: String) {
    _uiState.update { it.copy(statusMessage = msg) }
  }

  private fun getPane(side: PaneSide): PaneState {
    return if (side == PaneSide.LEFT) _uiState.value.leftPane else _uiState.value.rightPane
  }

  private fun updatePane(side: PaneSide, transform: (PaneState) -> PaneState) {
    _uiState.update { state ->
      if (side == PaneSide.LEFT) state.copy(leftPane = transform(state.leftPane))
      else state.copy(rightPane = transform(state.rightPane))
    }
  }

  private fun PaneState.toSnapshot() = NavLocationSnapshot(
    title = title,
    currentPathOrUri = currentPathOrUri,
    source = source,
    treeRootUri = treeRootUri,
    breadcrumbs = breadcrumbs,
  )

  private fun navigatePane(
    side: PaneSide,
    label: String,
    pathOrUri: String,
    source: StorageSource,
    treeRootUri: String?,
    pushHistory: Boolean,
  ) {
    val curPane = getPane(side)
    val newBreadcrumbs = if (source == StorageSource.LOCAL_WORKSPACE) {
      repository.buildLocalBreadcrumbs(pathOrUri)
    } else {
      val existingIdx = curPane.breadcrumbs.indexOfFirst { it.pathOrUri == pathOrUri }
      if (existingIdx >= 0) {
        curPane.breadcrumbs.take(existingIdx + 1)
      } else if (curPane.treeRootUri == treeRootUri && curPane.breadcrumbs.isNotEmpty() && curPane.currentPathOrUri != pathOrUri) {
        curPane.breadcrumbs + BreadcrumbItem(label, pathOrUri, source, treeRootUri)
      } else {
        listOf(BreadcrumbItem(label, pathOrUri, source, treeRootUri))
      }
    }

    val snapshot = if (pushHistory && curPane.currentPathOrUri.isNotBlank()) curPane.toSnapshot() else null
    updatePane(side) {
      it.copy(
        title = label,
        currentPathOrUri = pathOrUri,
        source = source,
        treeRootUri = treeRootUri,
        breadcrumbs = newBreadcrumbs,
        backStack = if (snapshot != null) (it.backStack + snapshot).takeLast(30) else it.backStack,
        forwardStack = if (pushHistory) emptyList() else it.forwardStack,
      )
    }
    if (side == _uiState.value.activeSide) {
      _uiState.update { it.copy(selectedIds = emptySet()) }
    }
    loadPane(side)
  }

  private fun loadPane(side: PaneSide) {
    val pane = getPane(side)
    if (pane.currentPathOrUri.isBlank()) return
    viewModelScope.launch {
      if (pane.source == StorageSource.LOCAL_WORKSPACE) {
        val currentDir = File(pane.currentPathOrUri)
        val defaultZero = repository.getInternalStorageZeroPath()
        if ((!currentDir.exists() || !currentDir.isDirectory) && pane.currentPathOrUri != defaultZero) {
          // Saved homepage or open folder disappeared -> clear saved homepage if matching and fall back to default 0
          val savedForSide = if (side == PaneSide.LEFT) _uiState.value.leftHomepagePath else _uiState.value.rightHomepagePath
          if (savedForSide == pane.currentPathOrUri) {
            themePreferences?.let { prefs ->
              if (side == PaneSide.LEFT) prefs.setLeftHomepagePath(null)
              else prefs.setRightHomepagePath(null)
            }
            _uiState.update { state ->
              if (side == PaneSide.LEFT) state.copy(leftHomepagePath = defaultZero)
              else state.copy(rightHomepagePath = defaultZero)
            }
          }
          setStatus("Folder '${pane.title}' tidak ditemukan, kembali ke default /storage/emulated/0")
          navigatePane(
            side = side,
            label = "0",
            pathOrUri = defaultZero,
            source = StorageSource.LOCAL_WORKSPACE,
            treeRootUri = null,
            pushHistory = false,
          )
          return@launch
        }
      }

      updatePane(side) { it.copy(isLoading = true) }
      val items = runCatching {
        repository.listDirectory(pane.currentPathOrUri, pane.source, pane.treeRootUri)
      }.getOrElse {
        setStatus("Error membaca folder: ${it.message}")
        emptyList()
      }
      repository.recordDirectoryVisit(pane.title, pane.currentPathOrUri, pane.source, pane.treeRootUri)
      val s = _uiState.value
      updatePane(side) {
        it.copy(
          isLoading = false,
          rawItems = items,
          displayedItems = applyFilterAndSort(
            items = items,
            query = s.searchQuery,
            filterPreset = s.filterPreset,
            filterExtension = s.filterExtension,
            showHiddenFiles = s.showHiddenFiles,
            sortField = s.sortField,
            sortOrder = s.sortOrder,
          ),
        )
      }
    }
  }

  private fun recomputeDisplayedItems(state: FileManagerUiState): FileManagerUiState {
    return state.copy(
      leftPane = state.leftPane.copy(
        displayedItems = applyFilterAndSort(
          items = state.leftPane.rawItems,
          query = state.searchQuery,
          filterPreset = state.filterPreset,
          filterExtension = state.filterExtension,
          showHiddenFiles = state.showHiddenFiles,
          sortField = state.sortField,
          sortOrder = state.sortOrder,
        )
      ),
      rightPane = state.rightPane.copy(
        displayedItems = applyFilterAndSort(
          items = state.rightPane.rawItems,
          query = state.searchQuery,
          filterPreset = state.filterPreset,
          filterExtension = state.filterExtension,
          showHiddenFiles = state.showHiddenFiles,
          sortField = state.sortField,
          sortOrder = state.sortOrder,
        )
      ),
    )
  }

  private fun applyFilterAndSort(
    items: List<FileNode>,
    query: String,
    filterPreset: FileFilterPreset,
    filterExtension: String,
    showHiddenFiles: Boolean,
    sortField: SortField,
    sortOrder: SortOrder,
  ): List<FileNode> {
    val visibilityFiltered = if (showHiddenFiles) {
      items
    } else {
      items.filterNot { it.name.startsWith(".") }
    }

    val presetFiltered = when (filterPreset) {
      FileFilterPreset.ALL -> visibilityFiltered
      FileFilterPreset.FOLDERS_ONLY -> visibilityFiltered.filter { it.isDirectory }
      FileFilterPreset.APK_AND_ARCHIVE -> visibilityFiltered.filter {
        it.isDirectory || it.category in setOf(FileCategory.APK, FileCategory.ARCHIVE)
      }
      FileFilterPreset.IMAGES -> visibilityFiltered.filter {
        it.isDirectory || it.category == FileCategory.IMAGE
      }
      FileFilterPreset.MEDIA -> visibilityFiltered.filter {
        it.isDirectory || it.category in setOf(FileCategory.AUDIO, FileCategory.VIDEO)
      }
      FileFilterPreset.DOCUMENTS -> visibilityFiltered.filter {
        it.isDirectory || it.category in setOf(FileCategory.PDF, FileCategory.DOC_WORD, FileCategory.DOC_EXCEL, FileCategory.DOC_PPT)
      }
      FileFilterPreset.CODE_AND_TEXT -> visibilityFiltered.filter {
        it.isDirectory || it.category in setOf(FileCategory.CODE, FileCategory.TEXT, FileCategory.JSON, FileCategory.SMALI, FileCategory.XML_ARSC)
      }
    }

    val extTokens = filterExtension.split(',', ';', ' ')
      .map { it.trim().trimStart('.').lowercase() }
      .filter { it.isNotBlank() }

    val extFiltered = if (extTokens.isEmpty()) {
      presetFiltered
    } else {
      presetFiltered.filter { node ->
        node.isDirectory || extTokens.any { token ->
          node.extension.equals(token, ignoreCase = true) || node.name.contains(token, ignoreCase = true)
        }
      }
    }

    val queryFiltered = if (query.isBlank()) extFiltered else extFiltered.filter {
      it.name.contains(query.trim(), ignoreCase = true)
    }

    val comparator = when (sortField) {
      SortField.NAME -> compareBy<FileNode> { !it.isDirectory }.thenBy { it.name.lowercase() }
      SortField.SIZE -> compareBy<FileNode> { !it.isDirectory }.thenBy { it.sizeBytes }
      SortField.DATE -> compareBy<FileNode> { !it.isDirectory }.thenBy { it.lastModifiedMillis }
    }
    val sorted = queryFiltered.sortedWith(comparator)
    return if (sortOrder == SortOrder.ASC) sorted else {
      val dirs = sorted.filter { it.isDirectory }.reversed()
      val files = sorted.filter { !it.isDirectory }.reversed()
      dirs + files
    }
  }
}
