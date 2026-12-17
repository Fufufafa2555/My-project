package com.saya.akan.lawan.navigation

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.data.ThemePreferencesRepository
import com.saya.akan.lawan.domain.PaneSide
import com.saya.akan.lawan.feature_apkanalyzer.ApkStudioScreen
import com.saya.akan.lawan.feature_apkanalyzer.ApkStudioTab
import com.saya.akan.lawan.feature_apkanalyzer.ApkStudioViewModel
import com.saya.akan.lawan.feature_bloatware.BloatwareScreen
import com.saya.akan.lawan.feature_bloatware.BloatwareViewModel
import com.saya.akan.lawan.feature_docs.DocumentViewerScreen
import com.saya.akan.lawan.feature_docs.DocumentViewerViewModel
import com.saya.akan.lawan.feature_editor.TextEditorScreen
import com.saya.akan.lawan.feature_editor.TextEditorViewModel
import com.saya.akan.lawan.feature_filemanager.FileManagerScreen
import com.saya.akan.lawan.feature_filemanager.FileManagerUiState
import com.saya.akan.lawan.feature_filemanager.FileManagerViewModel
import com.saya.akan.lawan.feature_hex.HexEditorScreen
import com.saya.akan.lawan.feature_hex.HexEditorViewModel
import com.saya.akan.lawan.feature_image_tools.BackgroundRemoverScreen
import com.saya.akan.lawan.feature_image_tools.BackgroundRemoverViewModel
import com.saya.akan.lawan.feature_image_tools.ImageBatchResizerScreen
import com.saya.akan.lawan.feature_image_tools.ImageBatchResizerViewModel
import com.saya.akan.lawan.feature_media.MediaPlayerScreen
import com.saya.akan.lawan.feature_media.MediaPlayerViewModel
import com.saya.akan.lawan.feature_optimizer.OptimizerScreen
import com.saya.akan.lawan.feature_optimizer.OptimizerViewModel
import com.saya.akan.lawan.feature_terminal.TerminalScreen
import com.saya.akan.lawan.feature_terminal.TerminalViewModel
import com.saya.akan.lawan.feature_zip.ArchiveManagerScreen
import com.saya.akan.lawan.feature_zip.ArchiveManagerViewModel
import com.saya.akan.lawan.ui.components.WallpaperBackdrop
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.LocalCustomThemeConfig
import com.saya.akan.lawan.ui.theme.MonochromeThemeMode
import com.saya.akan.lawan.ui.theme.ThemeSettingsScreen
import kotlinx.coroutines.launch

enum class MkDestination(
  val route: String,
  val title: String,
) {
  FILES("files", "Panel Ganda"),
  EDITOR("editor", "Editor Teks & Kode"),
  ARCHIVE("archive", "Manajer Arsip"),
  APK_STUDIO("apk_studio", "APK Studio"),
  HEX("hex", "Editor Hex"),
  MEDIA("media", "Pemutar Media"),
  DOCS("docs", "Pembaca PDF & Office"),
  IMAGE_BATCH("image_batch", "Edit & Kompres Gambar"),
  BG_REMOVER("bg_remover", "Hapus Latar Gambar"),
  OPTIMIZER("optimizer", "Optimasi RAM & Cache"),
  BLOATWARE("bloatware", "Uninstaller Bloatware"),
  TERMINAL("terminal", "Simulator Terminal"),
  THEME("theme", "Preferensi & Tema"),
}

@Composable
fun MkNavigationShell(
  fileManagerViewModel: FileManagerViewModel,
  textEditorViewModel: TextEditorViewModel,
  archiveManagerViewModel: ArchiveManagerViewModel,
  apkStudioViewModel: ApkStudioViewModel,
  hexEditorViewModel: HexEditorViewModel,
  mediaPlayerViewModel: MediaPlayerViewModel,
  documentViewerViewModel: DocumentViewerViewModel,
  imageBatchResizerViewModel: ImageBatchResizerViewModel,
  backgroundRemoverViewModel: BackgroundRemoverViewModel,
  optimizerViewModel: OptimizerViewModel,
  bloatwareViewModel: BloatwareViewModel,
  terminalViewModel: TerminalViewModel,
  themePreferences: ThemePreferencesRepository,
) {
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: MkDestination.FILES.route
  val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val themeConfig = LocalCustomThemeConfig.current
  val fileState by fileManagerViewModel.uiState.collectAsStateWithLifecycle()

  var showHistorySheetRequested by remember { mutableStateOf(false) }

  val galleryWallpaperPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri: Uri? ->
    uri?.let {
      runCatching {
        context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      scope.launch {
        themePreferences.setWallpaperUri(it.toString())
        drawerState.close()
      }
    }
  }

  fun navigateTo(dest: MkDestination) {
    navController.navigate(dest.route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
    scope.launch { drawerState.close() }
  }

  BackHandler(enabled = drawerState.isOpen) {
    scope.launch { drawerState.close() }
  }

  WallpaperBackdrop {
    ModalNavigationDrawer(
      drawerState = drawerState,
      drawerContent = {
        MkDrawerContent(
          fileState = fileState,
          isDarkTheme = themeConfig.mode.isDark,
          onToggleDarkLight = {
            scope.launch {
              val nextMode = if (themeConfig.mode.isDark) MonochromeThemeMode.PAPER_LIGHT else MonochromeThemeMode.NOIR_OLED
              themePreferences.setThemeMode(nextMode)
            }
          },
          onOpenThemeSettings = { navigateTo(MkDestination.THEME) },
          onPickGalleryWallpaper = {
            galleryWallpaperPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
          },
          onOpenVolume = { vol ->
            fileManagerViewModel.openStorageVolume(vol, fileState.activeSide)
            navigateTo(MkDestination.FILES)
          },
          onOpenFiles = { navigateTo(MkDestination.FILES) },
          onOpenApkStudio = { tab ->
            apkStudioViewModel.selectTab(tab)
            navigateTo(MkDestination.APK_STUDIO)
          },
          onOpenArchive = { navigateTo(MkDestination.ARCHIVE) },
          onOpenTextEditor = { navigateTo(MkDestination.EDITOR) },
          onOpenHexEditor = { navigateTo(MkDestination.HEX) },
          onOpenMediaPlayer = { navigateTo(MkDestination.MEDIA) },
          onOpenDocumentViewer = { navigateTo(MkDestination.DOCS) },
          onOpenImageBatch = { navigateTo(MkDestination.IMAGE_BATCH) },
          onOpenBgRemover = { navigateTo(MkDestination.BG_REMOVER) },
          onOpenOptimizer = { navigateTo(MkDestination.OPTIMIZER) },
          onOpenBloatware = { navigateTo(MkDestination.BLOATWARE) },
          onOpenTerminal = {
            terminalViewModel.openInDirectory(fileState.activePane.currentPathOrUri)
            navigateTo(MkDestination.TERMINAL)
          },
          onOpenHistorySheet = {
            showHistorySheetRequested = true
            navigateTo(MkDestination.FILES)
          },
        )
      },
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .windowInsetsPadding(WindowInsets.statusBars),
      ) {
        if (currentRoute != MkDestination.FILES.route) {
          val activeDest = MkDestination.entries.firstOrNull { it.route == currentRoute } ?: MkDestination.FILES
          Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                  Icon(Icons.Filled.Menu, contentDescription = "Buka menu laci")
                }
                IconButton(onClick = { navigateTo(MkDestination.FILES) }) {
                  Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali ke panel file")
                }
                Text(
                  text = activeDest.title,
                  style = MaterialTheme.typography.titleMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
              }
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          NavHost(
            navController = navController,
            startDestination = MkDestination.FILES.route,
            modifier = Modifier.fillMaxSize(),
          ) {
            composable(MkDestination.FILES.route) {
              FileManagerScreen(
                viewModel = fileManagerViewModel,
                onOpenDrawer = { scope.launch { drawerState.open() } },
                onOpenTextEditor = { node ->
                  textEditorViewModel.openFileNode(node)
                  navigateTo(MkDestination.EDITOR)
                },
                onOpenHexEditor = { node ->
                  hexEditorViewModel.openFileNode(node)
                  navigateTo(MkDestination.HEX)
                },
                onOpenArchive = { node ->
                  archiveManagerViewModel.openFileNode(node)
                  navigateTo(MkDestination.ARCHIVE)
                },
                onOpenApkStudio = { node ->
                  apkStudioViewModel.openApkNode(node)
                  navigateTo(MkDestination.APK_STUDIO)
                },
                onOpenMediaPlayer = { node, siblings ->
                  mediaPlayerViewModel.openMediaNode(node, siblings)
                  navigateTo(MkDestination.MEDIA)
                },
                onOpenDocumentViewer = { node ->
                  documentViewerViewModel.openFileNode(node)
                  navigateTo(MkDestination.DOCS)
                },
                onOpenImageBatchResizer = { nodes ->
                  imageBatchResizerViewModel.addFromFileNodes(nodes)
                  navigateTo(MkDestination.IMAGE_BATCH)
                },
                onOpenBgRemover = { node ->
                  backgroundRemoverViewModel.openFromFileNode(context, node)
                  navigateTo(MkDestination.BG_REMOVER)
                },
                onOpenBgRemoverBatch = { nodes ->
                  backgroundRemoverViewModel.openFromFileNodes(context, nodes)
                  navigateTo(MkDestination.BG_REMOVER)
                },
                onSetWallpaperFromFile = { node ->
                  scope.launch {
                    themePreferences.setWallpaperUri(node.pathOrUri)
                    navigateTo(MkDestination.THEME)
                  }
                },
                onOpenTerminal = { dirPath ->
                  terminalViewModel.openInDirectory(dirPath)
                  navigateTo(MkDestination.TERMINAL)
                },
                onOpenPreferences = { navigateTo(MkDestination.THEME) },
                onExitApp = { (context as? Activity)?.finishAffinity() },
                showHistorySheetExternal = showHistorySheetRequested,
                onDismissExternalHistorySheet = { showHistorySheetRequested = false },
              )
            }
            composable(MkDestination.EDITOR.route) {
              TextEditorScreen(
                viewModel = textEditorViewModel,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
            composable(MkDestination.ARCHIVE.route) {
              ArchiveManagerScreen(
                viewModel = archiveManagerViewModel,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
            composable(MkDestination.APK_STUDIO.route) {
              ApkStudioScreen(
                viewModel = apkStudioViewModel,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
            composable(MkDestination.HEX.route) {
              HexEditorScreen(
                viewModel = hexEditorViewModel,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
            composable(MkDestination.MEDIA.route) {
              MediaPlayerScreen(
                viewModel = mediaPlayerViewModel,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
            composable(MkDestination.DOCS.route) {
              DocumentViewerScreen(
                viewModel = documentViewerViewModel,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
            composable(MkDestination.IMAGE_BATCH.route) {
              ImageBatchResizerScreen(
                viewModel = imageBatchResizerViewModel,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
            composable(MkDestination.BG_REMOVER.route) {
              BackgroundRemoverScreen(
                viewModel = backgroundRemoverViewModel,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
            composable(MkDestination.OPTIMIZER.route) {
              OptimizerScreen(
                viewModel = optimizerViewModel,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
            composable(MkDestination.BLOATWARE.route) {
              BloatwareScreen(
                viewModel = bloatwareViewModel,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
            composable(MkDestination.TERMINAL.route) {
              TerminalScreen(
                viewModel = terminalViewModel,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
            composable(MkDestination.THEME.route) {
              ThemeSettingsScreen(
                themePreferences = themePreferences,
                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MkDrawerContent(
  fileState: FileManagerUiState,
  isDarkTheme: Boolean,
  onToggleDarkLight: () -> Unit,
  onOpenThemeSettings: () -> Unit,
  onPickGalleryWallpaper: () -> Unit,
  onOpenVolume: (com.saya.akan.lawan.domain.StorageStatsInfo) -> Unit,
  onOpenFiles: () -> Unit,
  onOpenApkStudio: (ApkStudioTab) -> Unit,
  onOpenArchive: () -> Unit,
  onOpenTextEditor: () -> Unit,
  onOpenHexEditor: () -> Unit,
  onOpenMediaPlayer: () -> Unit,
  onOpenDocumentViewer: () -> Unit,
  onOpenImageBatch: () -> Unit,
  onOpenBgRemover: () -> Unit,
  onOpenOptimizer: () -> Unit,
  onOpenBloatware: () -> Unit,
  onOpenTerminal: () -> Unit,
  onOpenHistorySheet: () -> Unit,
) {
  var lokalExpanded by remember { mutableStateOf(true) }
  var bgExpanded by remember { mutableStateOf(false) }
  var toolsExpanded by remember { mutableStateOf(true) }

  ModalDrawerSheet(
    drawerContainerColor = MaterialTheme.colorScheme.surface,
    modifier = Modifier.width(305.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxHeight()
        .verticalScroll(rememberScrollState())
        .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
      // Drawer Header matching Screenshot 2
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Filled.Android,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(34.dp),
          )
          Spacer(Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "KM Manager files",
              style = MaterialTheme.typography.titleLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "com.saya.akan.lawan",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(
            onClick = onToggleDarkLight,
            modifier = Modifier.testTag("drawer_theme_toggle_btn"),
          ) {
            Icon(
              imageVector = if (isDarkTheme) Icons.Filled.WbSunny else Icons.Filled.NightsStay,
              contentDescription = "Ganti mode terang atau gelap",
            )
          }
          IconButton(
            onClick = onOpenThemeSettings,
            modifier = Modifier.testTag("drawer_theme_settings_btn"),
          ) {
            Icon(Icons.Filled.Palette, contentDescription = "Pengaturan tema dan latar")
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Section 1: Lokal (Volumes & SAF Mounts)
      DrawerSectionHeader(
        title = "Lokal",
        expanded = lokalExpanded,
        onToggle = { lokalExpanded = !lokalExpanded },
      )
      AnimatedVisibility(visible = lokalExpanded) {
        Column {
          fileState.storageVolumes.forEachIndexed { idx, vol ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenVolume(vol) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              DrawerCircleIcon(if (idx == 0) Icons.Filled.Smartphone else Icons.Filled.SdStorage)
              Spacer(Modifier.width(14.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(vol.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (vol.volumeUuid != null && vol.volumeUuid != "primary") {
                  Text(
                    text = vol.pathOrUri,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                  LinearProgressIndicator(
                    progress = { vol.usedPercent / 100f },
                    color = AccentCyan,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f).height(3.dp),
                  )
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = "${vol.usedPercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentCyan,
                  )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                  text = "${FormattingUtils.formatBytes(vol.usedBytes)} digunakan, ${FormattingUtils.formatBytes(vol.availableBytes)} tersedia",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Section 2: Latar belakang (Wallpaper & Bookmarks)
      DrawerSectionHeader(
        title = "Latar belakang",
        expanded = bgExpanded,
        onToggle = { bgExpanded = !bgExpanded },
      )
      AnimatedVisibility(visible = bgExpanded) {
        Column {
          DrawerToolRow(
            icon = Icons.Filled.Palette,
            label = "Tema Hitam Putih & Transparansi",
            onClick = onOpenThemeSettings,
          )
          DrawerToolRow(
            icon = Icons.Filled.PhotoLibrary,
            label = "Pilih Gambar Latar dari Galeri",
            onClick = onPickGalleryWallpaper,
          )
          DrawerToolRow(
            icon = Icons.Filled.Bookmark,
            label = "Bookmark & Riwayat Folder",
            onClick = onOpenHistorySheet,
          )
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Section 3: Peralatan (All Real Modules)
      DrawerSectionHeader(
        title = "Peralatan",
        expanded = toolsExpanded,
        onToggle = { toolsExpanded = !toolsExpanded },
      )
      AnimatedVisibility(visible = toolsExpanded) {
        Column {
          DrawerToolRow(
            icon = Icons.Filled.Folder,
            label = "Panel Ganda File Manager",
            onClick = onOpenFiles,
            testTag = "drawer_files_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.Key,
            label = "Kunci Tanda Tangan & Builder",
            onClick = { onOpenApkStudio(ApkStudioTab.BUILDER_SIGNER) },
            testTag = "drawer_signer_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.Layers,
            label = "APK Analyzer & Manifest",
            onClick = { onOpenApkStudio(ApkStudioTab.OVERVIEW) },
            testTag = "drawer_apk_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.Tune,
            label = "Editor DEX, ELF .so & Smali",
            onClick = { onOpenApkStudio(ApkStudioTab.DEX_SMALI) },
            testTag = "drawer_dex_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.AddCircleOutline,
            label = "Editor Resource (.arsc)",
            onClick = { onOpenApkStudio(ApkStudioTab.RESOURCES) },
            testTag = "drawer_arsc_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.Archive,
            label = "Manajer Arsip (ZIP/TAR/GZ)",
            onClick = onOpenArchive,
            testTag = "drawer_zip_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.Code,
            label = "Editor Teks & Kode",
            onClick = onOpenTextEditor,
            testTag = "drawer_editor_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.Memory,
            label = "Editor Hex Biner",
            onClick = onOpenHexEditor,
            testTag = "drawer_hex_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.PlayCircleFilled,
            label = "Pemutar Media (Audio & Video)",
            onClick = onOpenMediaPlayer,
            testTag = "drawer_media_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.Description,
            label = "Pembaca PDF & Office",
            onClick = onOpenDocumentViewer,
            testTag = "drawer_docs_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.PhotoSizeSelectLarge,
            label = "Edit & Kompres Gambar (.jpg)",
            onClick = onOpenImageBatch,
            testTag = "drawer_image_batch_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.AutoFixHigh,
            label = "Hapus Latar Gambar (.webp)",
            onClick = onOpenBgRemover,
            testTag = "drawer_bg_remover_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.CleaningServices,
            label = "Optimasi RAM & Cache Storage",
            onClick = onOpenOptimizer,
            testTag = "drawer_optimizer_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.DeleteForever,
            label = "Uninstaller Bloatware (Root / Non-Root)",
            onClick = onOpenBloatware,
            testTag = "drawer_bloatware_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.Terminal,
            label = "Simulator Terminal",
            onClick = onOpenTerminal,
            testTag = "drawer_terminal_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.History,
            label = "Catatan Aktivitas & Riwayat",
            onClick = onOpenHistorySheet,
            testTag = "drawer_history_btn",
          )
          DrawerToolRow(
            icon = Icons.Filled.Settings,
            label = "Preferensi",
            onClick = onOpenThemeSettings,
            testTag = "drawer_preferences_btn",
          )
        }
      }

      Spacer(Modifier.height(16.dp))
    }
  }
}

@Composable
private fun DrawerSectionHeader(
  title: String,
  expanded: Boolean,
  onToggle: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onToggle)
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.weight(1f),
    )
    Icon(
      imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
      contentDescription = if (expanded) "Ciutkan $title" else "Bentangkan $title",
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun DrawerCircleIcon(icon: ImageVector) {
  Box(
    modifier = Modifier
      .size(34.dp)
      .clip(CircleShape)
      .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.size(18.dp),
    )
  }
}

@Composable
private fun DrawerToolRow(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  testTag: String? = null,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
      .clickable(onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    DrawerCircleIcon(icon)
    Spacer(Modifier.width(14.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.5.sp),
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
