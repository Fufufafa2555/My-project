package com.saya.akan.lawan.feature_filemanager

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.domain.ClipboardOpType
import com.saya.akan.lawan.domain.FileCategory
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.FileProperties
import com.saya.akan.lawan.domain.FileViewMode
import com.saya.akan.lawan.domain.PaneSide
import com.saya.akan.lawan.domain.SortField
import com.saya.akan.lawan.domain.SortOrder
import com.saya.akan.lawan.domain.StorageSource
import com.saya.akan.lawan.ui.components.FileTypeBadge
import com.saya.akan.lawan.ui.components.MonoTagChip
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileManagerScreen(
  viewModel: FileManagerViewModel,
  onOpenDrawer: () -> Unit,
  onOpenTextEditor: (FileNode) -> Unit,
  onOpenHexEditor: (FileNode) -> Unit,
  onOpenArchive: (FileNode) -> Unit,
  onOpenApkStudio: (FileNode) -> Unit,
  onOpenMediaPlayer: (FileNode, List<FileNode>) -> Unit,
  onOpenDocumentViewer: (FileNode) -> Unit,
  onOpenImageBatchResizer: (List<FileNode>) -> Unit,
  onOpenBgRemover: (FileNode) -> Unit,
  onOpenBgRemoverBatch: (List<FileNode>) -> Unit,
  onSetWallpaperFromFile: (FileNode) -> Unit,
  onOpenTerminal: (String) -> Unit,
  onOpenPreferences: () -> Unit,
  onExitApp: () -> Unit,
  showHistorySheetExternal: Boolean = false,
  onDismissExternalHistorySheet: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
  val dirHistory by viewModel.directoryHistory.collectAsStateWithLifecycle()
  val recentFiles by viewModel.recentFiles.collectAsStateWithLifecycle()
  val context = LocalContext.current

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(uiState.statusMessage) {
    val msg = uiState.statusMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatusMessage()
    }
  }

  val legacyStoragePermissions = remember {
    arrayOf(
      Manifest.permission.READ_EXTERNAL_STORAGE,
      Manifest.permission.WRITE_EXTERNAL_STORAGE,
    )
  }
  val storagePermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions()
  ) { result ->
    val allGranted = result.values.all { it }
    viewModel.onStoragePermissionStateChanged(allGranted)
  }

  val allFilesSettingsLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult()
  ) {
    val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      Environment.isExternalStorageManager()
    } else true
    viewModel.onStoragePermissionStateChanged(granted)
  }

  fun checkAndSyncStoragePermission() {
    val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      Environment.isExternalStorageManager()
    } else {
      val readOk = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
      val writeOk = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
      readOk && writeOk
    }
    viewModel.onStoragePermissionStateChanged(granted)
  }

  LaunchedEffect(Unit) {
    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
      val readOk = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
      val writeOk = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
      val granted = readOk && writeOk
      viewModel.onStoragePermissionStateChanged(granted)
      if (!granted) {
        storagePermissionLauncher.launch(legacyStoragePermissions)
      }
    } else {
      viewModel.onStoragePermissionStateChanged(Environment.isExternalStorageManager())
    }
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        checkAndSyncStoragePermission()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  var showOverflowMenu by remember { mutableStateOf(false) }
  var showAddMenu by remember { mutableStateOf(false) }
  var showSyncMenu by remember { mutableStateOf(false) }
  var showCreateFolderDialog by remember { mutableStateOf(false) }
  var showCreateFileDialog by remember { mutableStateOf(false) }
  var showSortDialog by remember { mutableStateOf(false) }
  var showFilterDialog by remember { mutableStateOf(false) }
  var showHiddenDialog by remember { mutableStateOf(false) }
  var showBookmarksSheet by remember { mutableStateOf(false) }
  var showZipSelectedDialog by remember { mutableStateOf(false) }
  var renameTarget by remember { mutableStateOf<Pair<PaneSide, FileNode>?>(null) }
  var deleteConfirmList by remember { mutableStateOf<Pair<PaneSide, List<FileNode>>?>(null) }
  var contextMenuTarget by remember { mutableStateOf<Pair<PaneSide, FileNode>?>(null) }

  LaunchedEffect(showHistorySheetExternal) {
    if (showHistorySheetExternal) {
      showBookmarksSheet = true
      onDismissExternalHistorySheet()
    }
  }

  BackHandler(enabled = uiState.isSelectionMode || uiState.activePane.canGoBack || uiState.activePane.canGoUp) {
    when {
      uiState.isSelectionMode -> viewModel.clearSelection()
      uiState.activePane.canGoBack -> viewModel.goBackInActivePane()
      else -> viewModel.goUpInPane(uiState.activeSide)
    }
  }

  val activePane = uiState.activePane
  val primaryVol = uiState.storageVolumes.firstOrNull()
  val storageSummary = if (primaryVol != null) {
    "Penyimpanan: ${FormattingUtils.formatBytes(primaryVol.usedBytes)}/${FormattingUtils.formatBytes(primaryVol.totalBytes)}"
  } else {
    ""
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = Color.Transparent,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    bottomBar = {
      Column {
        // Multi-select contextual bar above bottom bar
        AnimatedVisibility(visible = uiState.isSelectionMode) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "${uiState.selectedIds.size} dipilih",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 6.dp),
              )
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(onClick = { viewModel.selectAllInActivePane() }) {
                  Icon(Icons.Filled.SelectAll, contentDescription = "Pilih semua")
                }
                IconButton(onClick = {
                  val chosen = activePane.displayedItems.filter { it.id in uiState.selectedIds }
                  viewModel.queueClipboard(ClipboardOpType.COPY, chosen)
                }) {
                  Icon(Icons.Filled.ContentCopy, contentDescription = "Salin ke clipboard")
                }
                IconButton(onClick = {
                  val chosen = activePane.displayedItems.filter { it.id in uiState.selectedIds }
                  viewModel.queueClipboard(ClipboardOpType.MOVE, chosen)
                }) {
                  Icon(Icons.Filled.ContentCut, contentDescription = "Potong / Cut ke clipboard")
                }
                IconButton(onClick = {
                  val chosen = activePane.displayedItems.filter { it.id in uiState.selectedIds }
                  viewModel.transferNodesToOtherPane(uiState.activeSide, chosen, isMove = true)
                }) {
                  Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Pindah ke panel sebelah")
                }
                IconButton(onClick = { showZipSelectedDialog = true }) {
                  Icon(Icons.Filled.Archive, contentDescription = "Kompres ke ZIP")
                }
                val selectedImages = activePane.displayedItems.filter { it.id in uiState.selectedIds && it.category == FileCategory.IMAGE }
                if (selectedImages.isNotEmpty()) {
                  IconButton(onClick = {
                    viewModel.clearSelection()
                    onOpenImageBatchResizer(selectedImages)
                  }) {
                    Icon(Icons.Filled.PhotoSizeSelectLarge, contentDescription = "Edit & Kompres Gambar Batch (.jpg)")
                  }
                  IconButton(onClick = {
                    viewModel.clearSelection()
                    onOpenBgRemoverBatch(selectedImages)
                  }) {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = "Hapus Latar Gambar Batch (.webp)")
                  }
                }
                IconButton(onClick = {
                  val chosen = activePane.displayedItems.filter { it.id in uiState.selectedIds }
                  deleteConfirmList = uiState.activeSide to chosen
                }) {
                  Icon(Icons.Filled.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error)
                }
                IconButton(onClick = { viewModel.clearSelection() }) {
                  Icon(Icons.Filled.Close, contentDescription = "Batal pilih")
                }
              }
            }
          }
        }

        // Clipboard Paste Banner
        AnimatedVisibility(visible = uiState.clipboard != null) {
          uiState.clipboard?.let { clip ->
            Surface(
              color = AccentCyan.copy(alpha = 0.16f),
              border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${clip.operation.name}: ${clip.items.size} item",
                  style = MaterialTheme.typography.labelLarge,
                  modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = { viewModel.pasteClipboardInActivePane() }) {
                  Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Tempel di Panel Aktif")
                }
                IconButton(onClick = { viewModel.clearClipboard() }) {
                  Icon(Icons.Filled.Close, contentDescription = "Batal clipboard")
                }
              }
            }
          }
        }

        // Exact 5-Button MT-Style Bottom Action Bar: <  >  +  ⇄  ↑
        Surface(
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .height(52.dp),
              horizontalArrangement = Arrangement.SpaceEvenly,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(
                onClick = { viewModel.goBackInActivePane() },
                enabled = activePane.canGoBack,
                modifier = Modifier.weight(1f).testTag("bottom_back_btn"),
              ) {
                Icon(
                  Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                  contentDescription = "Kembali",
                  tint = if (activePane.canGoBack) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                )
              }

              IconButton(
                onClick = { viewModel.goForwardInActivePane() },
                enabled = activePane.canGoForward,
                modifier = Modifier.weight(1f).testTag("bottom_forward_btn"),
              ) {
                Icon(
                  Icons.AutoMirrored.Filled.KeyboardArrowRight,
                  contentDescription = "Maju",
                  tint = if (activePane.canGoForward) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                )
              }

              Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                IconButton(
                  onClick = { showAddMenu = true },
                  modifier = Modifier.testTag("bottom_add_btn"),
                ) {
                  Icon(Icons.Filled.Add, contentDescription = "Tambah file atau folder")
                }
                DropdownMenu(expanded = showAddMenu, onDismissRequest = { showAddMenu = false }) {
                  DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null) },
                    text = { Text("Folder Baru") },
                    onClick = { showAddMenu = false; showCreateFolderDialog = true },
                  )
                  DropdownMenuItem(
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = null) },
                    text = { Text("File Baru") },
                    onClick = { showAddMenu = false; showCreateFileDialog = true },
                  )
                }
              }

              Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                IconButton(
                  onClick = { showSyncMenu = true },
                  modifier = Modifier.testTag("bottom_sync_btn"),
                ) {
                  Icon(Icons.Filled.SwapHoriz, contentDescription = "Sinkron, tampilan, & tukar panel")
                }
                DropdownMenu(expanded = showSyncMenu, onDismissRequest = { showSyncMenu = false }) {
                  DropdownMenuItem(
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.CompareArrows, contentDescription = null) },
                    text = { Text("Samakan Panel Sebelah ke Sini") },
                    onClick = { showSyncMenu = false; viewModel.syncOtherPaneToActive() },
                  )
                  DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null) },
                    text = { Text("Tukar Panel Kiri ↔ Kanan") },
                    onClick = { showSyncMenu = false; viewModel.swapLeftAndRightPanes() },
                  )
                  DropdownMenuItem(
                    leadingIcon = {
                      Icon(
                        if (uiState.viewMode == FileViewMode.LIST) Icons.Filled.GridView else Icons.AutoMirrored.Filled.ViewList,
                        contentDescription = null,
                      )
                    },
                    text = { Text(if (uiState.viewMode == FileViewMode.LIST) "Mode Grid" else "Mode Daftar") },
                    onClick = { showSyncMenu = false; viewModel.toggleViewMode() },
                  )
                  DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
                    text = { Text("Bookmark & Riwayat") },
                    onClick = { showSyncMenu = false; showBookmarksSheet = true },
                  )
                  DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                    text = { Text("Muat Ulang Kedua Panel") },
                    onClick = { showSyncMenu = false; viewModel.refreshAll() },
                  )
                }
              }

              IconButton(
                onClick = { viewModel.goUpInPane(uiState.activeSide) },
                enabled = activePane.canGoUp,
                modifier = Modifier.weight(1f).testTag("bottom_up_btn"),
              ) {
                Icon(
                  Icons.Filled.ArrowUpward,
                  contentDescription = "Folder induk",
                  tint = if (activePane.canGoUp) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                )
              }
            }
          }
        }
      }
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      // Top Header Bar matching Screenshot 1: [☰] [Path + Folder/File/Storage Stats] [⋮]
      Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = onOpenDrawer,
              modifier = Modifier.testTag("open_drawer_btn"),
            ) {
              Icon(Icons.Filled.Menu, contentDescription = "Buka menu laci")
            }

            Column(
              modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
            ) {
              Text(
                text = activePane.displayPathHeader.ifBlank { "/storage/emulated/0/" },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "Folder: ${activePane.folderCount}  File: ${activePane.fileCount}  $storageSummary",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            Box {
              IconButton(
                onClick = { showOverflowMenu = true },
                modifier = Modifier.testTag("top_overflow_btn"),
              ) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Opsi lainnya")
              }
              DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                  text = { Text("Menyegarkan") },
                  onClick = { showOverflowMenu = false; viewModel.refreshAll() },
                  modifier = Modifier.testTag("menu_refresh"),
                )
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                  text = { Text(if (uiState.isSearchVisible) "Tutup Pencarian" else "Mencari") },
                  onClick = { showOverflowMenu = false; viewModel.toggleSearchVisible() },
                  modifier = Modifier.testTag("menu_search"),
                )
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.Filled.FilterAlt, contentDescription = null) },
                  text = {
                    Text(
                      if (uiState.hasActiveFilter) "Saring (${uiState.filterPreset.label})"
                      else "Saring"
                    )
                  },
                  onClick = { showOverflowMenu = false; showFilterDialog = true },
                  modifier = Modifier.testTag("menu_filter"),
                )
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null) },
                  text = { Text("Menyortir") },
                  onClick = { showOverflowMenu = false; showSortDialog = true },
                  modifier = Modifier.testTag("menu_sort"),
                )
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.Filled.Terminal, contentDescription = null) },
                  text = { Text("Buka terminal") },
                  onClick = {
                    showOverflowMenu = false
                    onOpenTerminal(activePane.currentPathOrUri)
                  },
                  modifier = Modifier.testTag("menu_terminal"),
                )
                DropdownMenuItem(
                  leadingIcon = {
                    Icon(
                      if (uiState.showHiddenFiles) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                      contentDescription = null,
                    )
                  },
                  trailingIcon = { Icon(Icons.Filled.ChevronRight, contentDescription = null) },
                  text = {
                    Text(
                      if (uiState.showHiddenFiles) "File tersembunyi (Tampil)"
                      else "File tersembunyi"
                    )
                  },
                  onClick = { showOverflowMenu = false; showHiddenDialog = true },
                  modifier = Modifier.testTag("menu_hidden"),
                )
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.Filled.BookmarkAdd, contentDescription = null) },
                  text = { Text("Tambahkan ke bookmark") },
                  onClick = { showOverflowMenu = false; viewModel.bookmarkActiveDirectory() },
                  modifier = Modifier.testTag("menu_bookmark"),
                )
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.Filled.Home, contentDescription = null) },
                  text = { Text("Setel sebagai homepage") },
                  onClick = { showOverflowMenu = false; viewModel.setActiveAsHomepage() },
                  modifier = Modifier.testTag("menu_homepage"),
                )
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null) },
                  text = { Text("Tukar jendela") },
                  onClick = { showOverflowMenu = false; viewModel.swapLeftAndRightPanes() },
                  modifier = Modifier.testTag("menu_swap"),
                )
                DropdownMenuItem(
                  leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                  text = { Text("Preferensi") },
                  onClick = { showOverflowMenu = false; onOpenPreferences() },
                  modifier = Modifier.testTag("menu_preferences"),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DropdownMenuItem(
                  leadingIcon = {
                    Icon(
                      Icons.AutoMirrored.Filled.ExitToApp,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.error,
                    )
                  },
                  text = { Text("keluar", color = MaterialTheme.colorScheme.error) },
                  onClick = { showOverflowMenu = false; onExitApp() },
                  modifier = Modifier.testTag("menu_exit"),
                )
              }
            }
          }

          AnimatedVisibility(visible = uiState.isSearchVisible) {
            OutlinedTextField(
              value = uiState.searchQuery,
              onValueChange = viewModel::updateSearchQuery,
              placeholder = { Text("Cari di kedua panel...") },
              leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
              trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  if (uiState.searchQuery.isNotBlank()) {
                    TextButton(onClick = { viewModel.runRecursiveSearch() }) {
                      Text("Deep", style = MaterialTheme.typography.labelMedium)
                    }
                  }
                  IconButton(onClick = { viewModel.toggleSearchVisible() }) {
                    Icon(Icons.Filled.Close, contentDescription = "Tutup cari")
                  }
                }
              },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("file_search_input"),
            )
          }

          AnimatedVisibility(visible = uiState.hasActiveFilter) {
            Surface(
              color = AccentCyan.copy(alpha = 0.14f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Filled.FilterAlt, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                  text = "Saring: ${uiState.filterPreset.label}${if (uiState.filterExtension.isNotBlank()) " • ${uiState.filterExtension}" else ""}",
                  style = MaterialTheme.typography.labelMedium,
                  modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { viewModel.clearFilter() }) {
                  Text("Hapus Saring")
                }
              }
            }
          }

          if (!uiState.hasStoragePermission) {
            Surface(
              color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    "Aktifkan Akses Semua File agar copy, cut & paste internal dan eksternal berjalan penuh."
                  } else {
                    "Izin penyimpanan internal & eksternal diperlukan untuk baca, salin, dan pindah file."
                  },
                  style = MaterialTheme.typography.labelSmall,
                  modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                  onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                      val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:${context.packageName}")
                      }
                      runCatching { allFilesSettingsLauncher.launch(intent) }.onFailure {
                        allFilesSettingsLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                      }
                    } else {
                      storagePermissionLauncher.launch(legacyStoragePermissions)
                    }
                  },
                  modifier = Modifier.testTag("request_legacy_storage_btn"),
                ) {
                  Text("Izinkan")
                }
              }
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
      }

      // Dual-Pane Split View: Left Pane | VerticalDivider | Right Pane
      Row(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
      ) {
        PaneColumn(
          pane = uiState.leftPane,
          isActive = uiState.activeSide == PaneSide.LEFT,
          viewMode = uiState.viewMode,
          selectedIds = if (uiState.activeSide == PaneSide.LEFT) uiState.selectedIds else emptySet(),
          isSelectionMode = uiState.isSelectionMode && uiState.activeSide == PaneSide.LEFT,
          onFocusPane = { viewModel.setActiveSide(PaneSide.LEFT) },
          onGoUp = {
            viewModel.setActiveSide(PaneSide.LEFT)
            viewModel.goUpInPane(PaneSide.LEFT)
          },
          onClickNode = { node ->
            viewModel.setActiveSide(PaneSide.LEFT)
            if (uiState.isSelectionMode && uiState.activeSide == PaneSide.LEFT) {
              viewModel.toggleSelection(PaneSide.LEFT, node)
            } else {
              handleNodeClick(
                side = PaneSide.LEFT,
                node = node,
                paneItems = uiState.leftPane.displayedItems,
                viewModel = viewModel,
                onOpenTextEditor = onOpenTextEditor,
                onOpenHexEditor = onOpenHexEditor,
                onOpenArchive = onOpenArchive,
                onOpenApkStudio = onOpenApkStudio,
                onOpenMediaPlayer = onOpenMediaPlayer,
                onOpenDocumentViewer = onOpenDocumentViewer,
                onOpenImageActions = { imgNode -> contextMenuTarget = PaneSide.LEFT to imgNode },
              )
            }
          },
          onLongClickNode = { node ->
            viewModel.setActiveSide(PaneSide.LEFT)
            contextMenuTarget = PaneSide.LEFT to node
          },
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .testTag("left_pane"),
        )

        VerticalDivider(
          thickness = 1.dp,
          color = MaterialTheme.colorScheme.outlineVariant,
        )

        PaneColumn(
          pane = uiState.rightPane,
          isActive = uiState.activeSide == PaneSide.RIGHT,
          viewMode = uiState.viewMode,
          selectedIds = if (uiState.activeSide == PaneSide.RIGHT) uiState.selectedIds else emptySet(),
          isSelectionMode = uiState.isSelectionMode && uiState.activeSide == PaneSide.RIGHT,
          onFocusPane = { viewModel.setActiveSide(PaneSide.RIGHT) },
          onGoUp = {
            viewModel.setActiveSide(PaneSide.RIGHT)
            viewModel.goUpInPane(PaneSide.RIGHT)
          },
          onClickNode = { node ->
            viewModel.setActiveSide(PaneSide.RIGHT)
            if (uiState.isSelectionMode && uiState.activeSide == PaneSide.RIGHT) {
              viewModel.toggleSelection(PaneSide.RIGHT, node)
            } else {
              handleNodeClick(
                side = PaneSide.RIGHT,
                node = node,
                paneItems = uiState.rightPane.displayedItems,
                viewModel = viewModel,
                onOpenTextEditor = onOpenTextEditor,
                onOpenHexEditor = onOpenHexEditor,
                onOpenArchive = onOpenArchive,
                onOpenApkStudio = onOpenApkStudio,
                onOpenMediaPlayer = onOpenMediaPlayer,
                onOpenDocumentViewer = onOpenDocumentViewer,
                onOpenImageActions = { imgNode -> contextMenuTarget = PaneSide.RIGHT to imgNode },
              )
            }
          },
          onLongClickNode = { node ->
            viewModel.setActiveSide(PaneSide.RIGHT)
            contextMenuTarget = PaneSide.RIGHT to node
          },
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .testTag("right_pane"),
        )
      }
    }
  }

  // Long-Press Context Menu Bottom Sheet
  contextMenuTarget?.let { (side, node) ->
    val otherPaneTitle = if (side == PaneSide.LEFT) uiState.rightPane.title else uiState.leftPane.title
    ModalBottomSheet(onDismissRequest = { contextMenuTarget = null }) {
      Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          FileTypeBadge(node.category, node.extension)
          Spacer(Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(node.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
              if (node.isDirectory) "Folder" else "${FormattingUtils.formatBytes(node.sizeBytes)} • ${node.extension.uppercase().ifBlank { "BIN" }}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider()

        ContextActionRow(Icons.Filled.ContentCopy, "Salin ke Panel Sebelah ($otherPaneTitle)") {
          contextMenuTarget = null
          viewModel.transferNodesToOtherPane(side, listOf(node), isMove = false)
        }
        ContextActionRow(Icons.AutoMirrored.Filled.DriveFileMove, "Pindah ke Panel Sebelah ($otherPaneTitle)") {
          contextMenuTarget = null
          viewModel.transferNodesToOtherPane(side, listOf(node), isMove = true)
        }
        ContextActionRow(Icons.Filled.ContentCopy, "Salin ke Clipboard (Copy)") {
          contextMenuTarget = null
          viewModel.queueClipboard(ClipboardOpType.COPY, listOf(node))
        }
        ContextActionRow(Icons.Filled.ContentCut, "Potong ke Clipboard (Cut)") {
          contextMenuTarget = null
          viewModel.queueClipboard(ClipboardOpType.MOVE, listOf(node))
        }

        if (!node.isDirectory) {
          if (node.category == FileCategory.AUDIO || node.category == FileCategory.VIDEO) {
            ContextActionRow(Icons.Filled.PlayCircleFilled, "Putar di Pemutar Media") {
              contextMenuTarget = null
              val paneItems = if (side == PaneSide.LEFT) uiState.leftPane.displayedItems else uiState.rightPane.displayedItems
              onOpenMediaPlayer(node, paneItems)
            }
          }
          if (node.category in setOf(FileCategory.PDF, FileCategory.DOC_WORD, FileCategory.DOC_EXCEL, FileCategory.DOC_PPT)) {
            ContextActionRow(Icons.Filled.Description, "Buka di Pembaca PDF & Office") {
              contextMenuTarget = null
              onOpenDocumentViewer(node)
            }
          }
          if (node.category == FileCategory.APK) {
            ContextActionRow(Icons.Filled.Android, "Buka di APK Studio (Analyze & Build)") {
              contextMenuTarget = null
              viewModel.recordOpenedFile(node, "APK Studio")
              onOpenApkStudio(node)
            }
          }
          if (node.category == FileCategory.ARCHIVE || node.category == FileCategory.APK) {
            ContextActionRow(Icons.Filled.Archive, "Buka di Manajer Arsip (ZIP)") {
              contextMenuTarget = null
              viewModel.recordOpenedFile(node, "Archive Manager")
              onOpenArchive(node)
            }
          }
          ContextActionRow(Icons.Filled.Code, "Buka di Editor Teks & Kode") {
            contextMenuTarget = null
            viewModel.recordOpenedFile(node, "Text Editor")
            onOpenTextEditor(node)
          }
          ContextActionRow(Icons.Filled.Memory, "Buka di Editor Hex") {
            contextMenuTarget = null
            viewModel.recordOpenedFile(node, "Hex Editor")
            onOpenHexEditor(node)
          }
          if (node.category == FileCategory.IMAGE) {
            ContextActionRow(Icons.Filled.PhotoSizeSelectLarge, "Edit Resolusi / Kompres (.jpg -> /batch)") {
              contextMenuTarget = null
              onOpenImageBatchResizer(listOf(node))
            }
            ContextActionRow(Icons.Filled.AutoFixHigh, "Hapus Latar Belakang (.webp -> /NoBG)") {
              contextMenuTarget = null
              onOpenBgRemover(node)
            }
            ContextActionRow(Icons.Filled.Wallpaper, "Jadikan Gambar Latar Tema") {
              contextMenuTarget = null
              onSetWallpaperFromFile(node)
            }
          }
        } else {
          ContextActionRow(Icons.Filled.Bookmark, "Bookmark Folder Ini") {
            contextMenuTarget = null
            viewModel.bookmarkNode(node)
          }
        }

        ContextActionRow(Icons.Filled.CheckCircle, "Pilih (Multi-select)") {
          contextMenuTarget = null
          viewModel.toggleSelection(side, node)
        }
        ContextActionRow(Icons.Filled.DriveFileRenameOutline, "Ganti Nama") {
          contextMenuTarget = null
          renameTarget = side to node
        }
        ContextActionRow(Icons.Filled.Info, "Properti & SHA-256") {
          contextMenuTarget = null
          viewModel.inspectProperties(node)
        }
        ContextActionRow(Icons.Filled.Delete, "Hapus", tint = MaterialTheme.colorScheme.error) {
          contextMenuTarget = null
          deleteConfirmList = side to listOf(node)
        }
        Spacer(Modifier.height(16.dp))
      }
    }
  }

  // Properties Dialog
  uiState.inspectedProperties?.let { props ->
    FilePropertiesDialog(props = props, onDismiss = { viewModel.dismissProperties() })
  }

  if (showCreateFolderDialog) {
    SingleInputDialog(
      title = "Folder Baru",
      label = "Nama folder",
      initial = "NewFolder",
      onDismiss = { showCreateFolderDialog = false },
      onConfirm = {
        showCreateFolderDialog = false
        viewModel.createFolder(it)
      },
    )
  }

  if (showCreateFileDialog) {
    SingleInputDialog(
      title = "File Baru",
      label = "Nama file (contoh: notes.txt, Script.kt)",
      initial = "new_file.txt",
      onDismiss = { showCreateFileDialog = false },
      onConfirm = {
        showCreateFileDialog = false
        viewModel.createFile(it)
      },
    )
  }

  renameTarget?.let { (side, target) ->
    SingleInputDialog(
      title = "Ganti Nama",
      label = "Nama baru",
      initial = target.name,
      onDismiss = { renameTarget = null },
      onConfirm = {
        renameTarget = null
        viewModel.renameNode(side, target, it)
      },
    )
  }

  if (showZipSelectedDialog) {
    SingleInputDialog(
      title = "Buat Arsip ZIP",
      label = "Nama file arsip",
      initial = "archive_${System.currentTimeMillis() % 10000}.zip",
      onDismiss = { showZipSelectedDialog = false },
      onConfirm = {
        showZipSelectedDialog = false
        viewModel.compressSelectedToZip(it)
      },
    )
  }

  deleteConfirmList?.let { (side, targets) ->
    AlertDialog(
      onDismissRequest = { deleteConfirmList = null },
      title = { Text("Hapus ${targets.size} item?") },
      text = {
        Text(
          "Item akan dihapus permanen: ${targets.take(3).joinToString { it.name }}${if (targets.size > 3) " dan ${targets.size - 3} lainnya" else ""}."
        )
      },
      confirmButton = {
        Button(onClick = {
          deleteConfirmList = null
          viewModel.deleteNodes(side, targets)
        }) { Text("Hapus") }
      },
      dismissButton = {
        TextButton(onClick = { deleteConfirmList = null }) { Text("Batal") }
      },
    )
  }

  if (showSortDialog) {
    var chosenField by remember { mutableStateOf(uiState.sortField) }
    var chosenOrder by remember { mutableStateOf(uiState.sortOrder) }
    AlertDialog(
      onDismissRequest = { showSortDialog = false },
      title = { Text("Menyortir") },
      text = {
        Column {
          SortField.entries.forEach { field ->
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { chosenField = field },
            ) {
              RadioButton(selected = chosenField == field, onClick = { chosenField = field })
              Text(field.label)
            }
          }
          HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .clickable {
                chosenOrder = if (chosenOrder == SortOrder.DESC) SortOrder.ASC else SortOrder.DESC
              },
          ) {
            Checkbox(
              checked = chosenOrder == SortOrder.DESC,
              onCheckedChange = { chosenOrder = if (it) SortOrder.DESC else SortOrder.ASC },
            )
            Text("Urutan menurun (Z -> A)")
          }
        }
      },
      confirmButton = {
        Button(onClick = {
          showSortDialog = false
          viewModel.setSort(chosenField, chosenOrder)
        }) { Text("Terapkan") }
      },
      dismissButton = {
        TextButton(onClick = { showSortDialog = false }) { Text("Batal") }
      },
    )
  }

  if (showFilterDialog) {
    var chosenPreset by remember { mutableStateOf(uiState.filterPreset) }
    var extInput by remember { mutableStateOf(uiState.filterExtension) }
    AlertDialog(
      onDismissRequest = { showFilterDialog = false },
      title = { Text("Saring File") },
      text = {
        Column {
          FileFilterPreset.entries.forEach { preset ->
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { chosenPreset = preset },
            ) {
              RadioButton(selected = chosenPreset == preset, onClick = { chosenPreset = preset })
              Text(preset.label)
            }
          }
          Spacer(Modifier.height(8.dp))
          OutlinedTextField(
            value = extInput,
            onValueChange = { extInput = it },
            label = { Text("Ekstensi / Kata kunci (misal: apk, jpg)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          TextButton(onClick = {
            showFilterDialog = false
            viewModel.clearFilter()
          }) { Text("Reset") }
          Button(onClick = {
            showFilterDialog = false
            viewModel.setFilter(chosenPreset, extInput)
          }) { Text("Terapkan") }
        }
      },
      dismissButton = {
        TextButton(onClick = { showFilterDialog = false }) { Text("Batal") }
      },
    )
  }

  if (showHiddenDialog) {
    AlertDialog(
      onDismissRequest = { showHiddenDialog = false },
      title = { Text("File tersembunyi") },
      text = {
        Column {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .clickable {
                showHiddenDialog = false
                viewModel.setShowHiddenFiles(true)
              },
          ) {
            RadioButton(
              selected = uiState.showHiddenFiles,
              onClick = {
                showHiddenDialog = false
                viewModel.setShowHiddenFiles(true)
              },
            )
            Text("Tampilkan file tersembunyi (.*)")
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .clickable {
                showHiddenDialog = false
                viewModel.setShowHiddenFiles(false)
              },
          ) {
            RadioButton(
              selected = !uiState.showHiddenFiles,
              onClick = {
                showHiddenDialog = false
                viewModel.setShowHiddenFiles(false)
              },
            )
            Text("Sembunyikan file tersembunyi (.*)")
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showHiddenDialog = false }) { Text("Tutup") }
      },
    )
  }

  if (showBookmarksSheet) {
    ModalBottomSheet(onDismissRequest = { showBookmarksSheet = false }) {
      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        item { Text("Bookmark Folder", style = MaterialTheme.typography.titleLarge) }
        if (bookmarks.isEmpty()) {
          item {
            Text("Belum ada bookmark.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        } else {
          items(bookmarks, key = { "bm_${it.id}" }) { bm ->
            Surface(
              onClick = {
                showBookmarksSheet = false
                viewModel.navigateTo(
                  bm.label,
                  bm.pathOrUri,
                  runCatching { StorageSource.valueOf(bm.sourceName) }.getOrDefault(StorageSource.LOCAL_WORKSPACE),
                  bm.treeRootUri,
                )
              },
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.surfaceContainer,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Filled.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(bm.label, style = MaterialTheme.typography.titleSmall)
                  Text(bm.pathOrUri, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { viewModel.removeBookmark(bm.id) }) {
                  Icon(Icons.Filled.Delete, contentDescription = "Hapus bookmark", modifier = Modifier.size(18.dp))
                }
              }
            }
          }
        }

        item {
          Spacer(Modifier.height(6.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Riwayat Direktori", style = MaterialTheme.typography.titleLarge)
            if (dirHistory.isNotEmpty()) {
              TextButton(onClick = { viewModel.clearHistory() }) { Text("Bersihkan") }
            }
          }
        }
        items(dirHistory.take(12), key = { "dh_${it.id}" }) { hist ->
          Surface(
            onClick = {
              showBookmarksSheet = false
              viewModel.navigateTo(
                hist.label,
                hist.pathOrUri,
                runCatching { StorageSource.valueOf(hist.sourceName) }.getOrDefault(StorageSource.LOCAL_WORKSPACE),
                hist.treeRootUri,
              )
            },
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(hist.label, style = MaterialTheme.typography.titleSmall)
                Text(
                  FormattingUtils.formatDate(hist.visitedAt),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        item {
          Spacer(Modifier.height(6.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("File Terakhir Dibuka", style = MaterialTheme.typography.titleLarge)
            if (recentFiles.isNotEmpty()) {
              TextButton(onClick = { viewModel.clearRecentFiles() }) { Text("Bersihkan") }
            }
          }
        }
        items(recentFiles.take(15), key = { "rf_${it.pathOrUri}" }) { rf ->
          Surface(
            onClick = {
              showBookmarksSheet = false
              val node = FileNode(
                id = rf.pathOrUri,
                name = rf.name,
                pathOrUri = rf.pathOrUri,
                isDirectory = false,
                sizeBytes = rf.sizeBytes,
                lastModifiedMillis = rf.openedAt,
                mimeType = "",
                extension = rf.extension,
                category = com.saya.akan.lawan.domain.categorizeExtension(rf.extension, false),
                source = runCatching { StorageSource.valueOf(rf.sourceName) }.getOrDefault(StorageSource.LOCAL_WORKSPACE),
                treeRootUri = rf.treeRootUri,
              )
              handleNodeClick(
                side = uiState.activeSide,
                node = node,
                paneItems = uiState.activePane.displayedItems,
                viewModel = viewModel,
                onOpenTextEditor = onOpenTextEditor,
                onOpenHexEditor = onOpenHexEditor,
                onOpenArchive = onOpenArchive,
                onOpenApkStudio = onOpenApkStudio,
                onOpenMediaPlayer = onOpenMediaPlayer,
                onOpenDocumentViewer = onOpenDocumentViewer,
                onOpenImageActions = { imgNode -> contextMenuTarget = uiState.activeSide to imgNode },
              )
            },
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(rf.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
              MonoTagChip(label = rf.openedInTool)
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PaneColumn(
  pane: PaneState,
  isActive: Boolean,
  viewMode: FileViewMode,
  selectedIds: Set<String>,
  isSelectionMode: Boolean,
  onFocusPane: () -> Unit,
  onGoUp: () -> Unit,
  onClickNode: (FileNode) -> Unit,
  onLongClickNode: (FileNode) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .background(
        if (isActive) MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
        else MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
      )
      .clickable(onClick = onFocusPane),
  ) {
    // Subtle top active-pane bar
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(2.dp)
        .background(if (isActive) AccentCyan else Color.Transparent),
    )

    if (pane.isLoading) {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
    }

    if (viewMode == FileViewMode.LIST) {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 2.dp),
      ) {
        // Parent ".." row matching Screenshot 1
        item(key = "parent_dot_dot_${pane.side}") {
          ParentDotDotRow(enabled = pane.canGoUp, onClick = onGoUp)
        }

        items(pane.displayedItems, key = { "${pane.side}_${it.id}" }) { node ->
          DualPaneListRow(
            node = node,
            isSelected = node.id in selectedIds,
            selectionMode = isSelectionMode,
            onClick = { onClickNode(node) },
            onLongClick = { onLongClickNode(node) },
          )
        }
      }
    } else {
      LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (pane.canGoUp) {
          item {
            Surface(
              onClick = onGoUp,
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
              Column(
                modifier = Modifier.padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Icon(Icons.Filled.Folder, contentDescription = "Parent folder", modifier = Modifier.size(28.dp))
                Text("..", style = MaterialTheme.typography.labelMedium)
              }
            }
          }
        }
        items(pane.displayedItems, key = { "${pane.side}_g_${it.id}" }) { node ->
          val isSelected = node.id in selectedIds
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
            border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
            modifier = Modifier
              .fillMaxWidth()
              .combinedClickable(
                onClick = { onClickNode(node) },
                onLongClick = { onLongClickNode(node) },
              ),
          ) {
            Column(
              modifier = Modifier.padding(8.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              FileTypeBadge(node.category, node.extension, size = 34.dp)
              Spacer(Modifier.height(4.dp))
              Text(node.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ParentDotDotRow(
  enabled: Boolean,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(48.dp)
      .clickable(enabled = enabled, onClick = onClick)
      .padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Surface(
      modifier = Modifier.size(34.dp),
      shape = RoundedCornerShape(7.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Filled.Folder,
          contentDescription = "Folder induk",
          tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
          modifier = Modifier.size(20.dp),
        )
      }
    }
    Spacer(Modifier.width(10.dp))
    Text(
      text = "..",
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
      color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
    )
  }
}

private val compactDateFormatter = SimpleDateFormat("yy-MM-dd HH:mm", Locale.US)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DualPaneListRow(
  node: FileNode,
  isSelected: Boolean,
  selectionMode: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
) {
  val bgColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f) else Color.Transparent
  val dateStr = remember(node.lastModifiedMillis) {
    if (node.lastModifiedMillis > 0L) compactDateFormatter.format(Date(node.lastModifiedMillis)) else "--"
  }
  val subText = if (node.isDirectory) {
    dateStr
  } else {
    "$dateStr  ${FormattingUtils.formatBytes(node.sizeBytes)}"
  }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .background(bgColor)
      .combinedClickable(onClick = onClick, onLongClick = onLongClick)
      .padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    FileTypeBadge(node.category, node.extension, size = 34.dp)
    Spacer(Modifier.width(9.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = node.name,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = subText,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (selectionMode && isSelected) {
      Icon(
        imageVector = Icons.Filled.CheckCircle,
        contentDescription = "Dipilih",
        tint = AccentEmerald,
        modifier = Modifier.size(16.dp),
      )
    }
  }
}

private fun handleNodeClick(
  side: PaneSide,
  node: FileNode,
  paneItems: List<FileNode>,
  viewModel: FileManagerViewModel,
  onOpenTextEditor: (FileNode) -> Unit,
  onOpenHexEditor: (FileNode) -> Unit,
  onOpenArchive: (FileNode) -> Unit,
  onOpenApkStudio: (FileNode) -> Unit,
  onOpenMediaPlayer: (FileNode, List<FileNode>) -> Unit,
  onOpenDocumentViewer: (FileNode) -> Unit,
  onOpenImageActions: (FileNode) -> Unit,
) {
  if (node.isDirectory) {
    viewModel.openDirectoryInPane(side, node)
    return
  }
  when (node.category) {
    FileCategory.AUDIO, FileCategory.VIDEO -> {
      onOpenMediaPlayer(node, paneItems)
    }
    FileCategory.PDF, FileCategory.DOC_WORD, FileCategory.DOC_EXCEL, FileCategory.DOC_PPT -> {
      onOpenDocumentViewer(node)
    }
    FileCategory.IMAGE -> {
      onOpenImageActions(node)
    }
    FileCategory.APK -> {
      viewModel.recordOpenedFile(node, "APK Studio")
      onOpenApkStudio(node)
    }
    FileCategory.ARCHIVE -> {
      viewModel.recordOpenedFile(node, "Archive Manager")
      onOpenArchive(node)
    }
    FileCategory.CODE, FileCategory.SMALI, FileCategory.JSON, FileCategory.TEXT -> {
      viewModel.recordOpenedFile(node, "Text Editor")
      onOpenTextEditor(node)
    }
    FileCategory.XML_ARSC -> {
      if (node.extension.equals("arsc", true)) {
        viewModel.recordOpenedFile(node, "Hex Editor")
        onOpenHexEditor(node)
      } else {
        viewModel.recordOpenedFile(node, "Text Editor")
        onOpenTextEditor(node)
      }
    }
    else -> {
      viewModel.recordOpenedFile(node, "Hex Editor")
      onOpenHexEditor(node)
    }
  }
}

@Composable
private fun ContextActionRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  tint: Color = MaterialTheme.colorScheme.onSurface,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    color = Color.Transparent,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 12.dp, horizontal = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
      Spacer(Modifier.width(14.dp))
      Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
  }
}

@Composable
private fun SingleInputDialog(
  title: String,
  label: String,
  initial: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var value by remember { mutableStateOf(initial) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      OutlinedTextField(
        value = value,
        onValueChange = { value = it },
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
    },
    confirmButton = {
      Button(onClick = { if (value.isNotBlank()) onConfirm(value.trim()) }) { Text("OK") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Batal") }
    },
  )
}

@Composable
private fun FilePropertiesDialog(props: FileProperties, onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Properti File") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PropRow("Nama", props.name)
        PropRow("Ukuran", "${props.formattedSize} (${props.sizeBytes} bytes)")
        PropRow("Diubah", FormattingUtils.formatDate(props.lastModifiedMillis))
        PropRow("MIME", props.mimeType)
        PropRow("Izin", props.permissionsSummary)
        if (props.childCount != null) PropRow("Isi", "${props.childCount} item")
        PropRow("Path / URI", props.pathOrUri)
        if (!props.sha256.isNullOrBlank()) {
          PropRow("SHA-256", props.sha256)
        }
      }
    },
    confirmButton = {
      OutlinedButton(onClick = onDismiss) { Text("Tutup") }
    },
  )
}

@Composable
private fun PropRow(key: String, value: String) {
  Column {
    Text(key, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily))
  }
}
