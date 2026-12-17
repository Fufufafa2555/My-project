package com.saya.akan.lawan.feature_apkanalyzer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saya.akan.lawan.domain.FileCategory
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.StorageSource

@Composable
fun ApkStudioScreen(
  viewModel: ApkStudioViewModel,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(uiState.statusMessage) {
    val msg = uiState.statusMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatus()
    }
  }

  val pickApkLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      val name = it.lastPathSegment?.substringAfterLast('/') ?: "selected.apk"
      viewModel.openApkNode(
        FileNode(
          id = it.toString(),
          name = name,
          pathOrUri = it.toString(),
          isDirectory = false,
          sizeBytes = 0L,
          lastModifiedMillis = System.currentTimeMillis(),
          mimeType = "application/vnd.android.package-archive",
          extension = "apk",
          category = FileCategory.APK,
          source = StorageSource.SAF_TREE,
        )
      )
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = Color.Transparent,
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(horizontal = 12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = uiState.sourceApkFile?.name ?: "APK Studio",
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "Analyzer • DEX/Smali • ELF .so • ARSC • Builder & Signer",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
          onClick = { pickApkLauncher.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*")) },
          modifier = Modifier.testTag("pick_apk_btn"),
        ) {
          Icon(Icons.Filled.FolderOpen, contentDescription = "Open APK file")
        }
      }

      ScrollableTabRow(
        selectedTabIndex = ApkStudioTab.entries.indexOf(uiState.activeTab),
        edgePadding = 0.dp,
        containerColor = MaterialTheme.colorScheme.surface,
      ) {
        ApkStudioTab.entries.forEach { tab ->
          Tab(
            selected = uiState.activeTab == tab,
            onClick = { viewModel.selectTab(tab) },
            text = { Text(tab.label, style = MaterialTheme.typography.labelLarge) },
          )
        }
      }

      Spacer(Modifier.height(8.dp))

      if (uiState.isLoading) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
      }

      Column(modifier = Modifier.weight(1f)) {
        when (uiState.activeTab) {
          ApkStudioTab.OVERVIEW -> ApkOverviewAndManifestTab(uiState = uiState, showManifestXml = false)
          ApkStudioTab.MANIFEST -> ApkOverviewAndManifestTab(uiState = uiState, showManifestXml = true)
          ApkStudioTab.DEX_SMALI -> DexAndSmaliTab(uiState = uiState, viewModel = viewModel)
          ApkStudioTab.ELF_SO -> ElfSoTab(uiState = uiState, viewModel = viewModel)
          ApkStudioTab.RESOURCES -> ResourceEditorTab(uiState = uiState, viewModel = viewModel)
          ApkStudioTab.BUILDER_SIGNER -> ApkBuilderAndSignerTab(uiState = uiState, viewModel = viewModel)
        }
      }
    }
  }
}
