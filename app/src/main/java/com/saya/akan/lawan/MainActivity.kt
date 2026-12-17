package com.saya.akan.lawan

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.saya.akan.lawan.data.FileWorkspaceRepository
import com.saya.akan.lawan.data.ThemePreferencesRepository
import com.saya.akan.lawan.feature_apkanalyzer.ApkStudioViewModel
import com.saya.akan.lawan.feature_bloatware.BloatwareViewModel
import com.saya.akan.lawan.feature_docs.DocumentViewerViewModel
import com.saya.akan.lawan.feature_editor.TextEditorViewModel
import com.saya.akan.lawan.feature_filemanager.FileManagerViewModel
import com.saya.akan.lawan.feature_hex.HexEditorViewModel
import com.saya.akan.lawan.feature_image_tools.BackgroundRemoverViewModel
import com.saya.akan.lawan.feature_image_tools.ImageBatchResizerViewModel
import com.saya.akan.lawan.feature_media.MediaPlayerViewModel
import com.saya.akan.lawan.feature_optimizer.OptimizerViewModel
import com.saya.akan.lawan.feature_terminal.TerminalViewModel
import com.saya.akan.lawan.feature_zip.ArchiveManagerViewModel
import com.saya.akan.lawan.navigation.MkNavigationShell
import com.saya.akan.lawan.ui.theme.CustomThemeConfig
import com.saya.akan.lawan.ui.theme.MKManagerTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val appContext = applicationContext
    setContent {
      val themePrefs = remember { ThemePreferencesRepository(appContext) }
      val workspaceRepo = remember { FileWorkspaceRepository(appContext) }
      val themeConfig by themePrefs.themeConfig.collectAsStateWithLifecycle(initialValue = CustomThemeConfig())

      val factory = remember {
        object : ViewModelProvider.Factory {
          @Suppress("UNCHECKED_CAST")
          override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return when {
              modelClass.isAssignableFrom(FileManagerViewModel::class.java) ->
                FileManagerViewModel(workspaceRepo, themePrefs) as T
              modelClass.isAssignableFrom(TextEditorViewModel::class.java) ->
                TextEditorViewModel(workspaceRepo, themePrefs) as T
              modelClass.isAssignableFrom(ArchiveManagerViewModel::class.java) ->
                ArchiveManagerViewModel(workspaceRepo) as T
              modelClass.isAssignableFrom(ApkStudioViewModel::class.java) ->
                ApkStudioViewModel(workspaceRepo) as T
              modelClass.isAssignableFrom(HexEditorViewModel::class.java) ->
                HexEditorViewModel(workspaceRepo) as T
              modelClass.isAssignableFrom(MediaPlayerViewModel::class.java) ->
                MediaPlayerViewModel(workspaceRepo) as T
              modelClass.isAssignableFrom(DocumentViewerViewModel::class.java) ->
                DocumentViewerViewModel(workspaceRepo) as T
              modelClass.isAssignableFrom(ImageBatchResizerViewModel::class.java) ->
                ImageBatchResizerViewModel() as T
              modelClass.isAssignableFrom(BackgroundRemoverViewModel::class.java) ->
                BackgroundRemoverViewModel() as T
              modelClass.isAssignableFrom(OptimizerViewModel::class.java) ->
                OptimizerViewModel(appContext) as T
              modelClass.isAssignableFrom(BloatwareViewModel::class.java) ->
                BloatwareViewModel(appContext) as T
              modelClass.isAssignableFrom(TerminalViewModel::class.java) ->
                TerminalViewModel() as T
              else -> error("Unknown ViewModel: ${modelClass.name}")
            }
          }
        }
      }

      val fileVm: FileManagerViewModel = viewModel(factory = factory)
      val editorVm: TextEditorViewModel = viewModel(factory = factory)
      val archiveVm: ArchiveManagerViewModel = viewModel(factory = factory)
      val apkVm: ApkStudioViewModel = viewModel(factory = factory)
      val hexVm: HexEditorViewModel = viewModel(factory = factory)
      val mediaVm: MediaPlayerViewModel = viewModel(factory = factory)
      val docsVm: DocumentViewerViewModel = viewModel(factory = factory)
      val imageBatchVm: ImageBatchResizerViewModel = viewModel(factory = factory)
      val bgRemoverVm: BackgroundRemoverViewModel = viewModel(factory = factory)
      val optimizerVm: OptimizerViewModel = viewModel(factory = factory)
      val bloatwareVm: BloatwareViewModel = viewModel(factory = factory)
      val terminalVm: TerminalViewModel = viewModel(factory = factory)

      MKManagerTheme(themeConfig = themeConfig) {
        MkNavigationShell(
          fileManagerViewModel = fileVm,
          textEditorViewModel = editorVm,
          archiveManagerViewModel = archiveVm,
          apkStudioViewModel = apkVm,
          hexEditorViewModel = hexVm,
          mediaPlayerViewModel = mediaVm,
          documentViewerViewModel = docsVm,
          imageBatchResizerViewModel = imageBatchVm,
          backgroundRemoverViewModel = bgRemoverVm,
          optimizerViewModel = optimizerVm,
          bloatwareViewModel = bloatwareVm,
          terminalViewModel = terminalVm,
          themePreferences = themePrefs,
        )
      }
    }
  }
}
