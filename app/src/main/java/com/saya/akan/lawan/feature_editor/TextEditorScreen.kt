package com.saya.akan.lawan.feature_editor

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatIndentIncrease
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saya.akan.lawan.domain.FileCategory
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.SmaliValidationResult
import com.saya.akan.lawan.domain.StorageSource
import com.saya.akan.lawan.feature_smali.SmaliValidator
import com.saya.akan.lawan.ui.components.MonoTagChip
import com.saya.akan.lawan.ui.theme.AccentAmber
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.LocalCustomThemeConfig
import com.saya.akan.lawan.ui.theme.MonoFontFamily

@Composable
fun TextEditorScreen(
  viewModel: TextEditorViewModel,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val themeConfig = LocalCustomThemeConfig.current
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(uiState.statusMessage) {
    val msg = uiState.statusMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatus()
    }
  }

  val openFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      val name = it.lastPathSegment?.substringAfterLast('/') ?: "document.txt"
      viewModel.openFileNode(
        FileNode(
          id = it.toString(),
          name = name,
          pathOrUri = it.toString(),
          isDirectory = false,
          sizeBytes = 0L,
          lastModifiedMillis = System.currentTimeMillis(),
          mimeType = "text/plain",
          extension = name.substringAfterLast('.', "txt"),
          category = FileCategory.TEXT,
          source = StorageSource.SAF_TREE,
        )
      )
    }
  }

  var showLangMenu by remember { mutableStateOf(false) }
  var smaliValidation by remember { mutableStateOf<SmaliValidationResult?>(null) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = Color.Transparent,
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(horizontal = 10.dp),
    ) {
      // Multi-Tab Strip
      if (uiState.tabs.isNotEmpty()) {
        ScrollableTabRow(
          selectedTabIndex = uiState.activeTabIndex.coerceIn(0, uiState.tabs.lastIndex),
          edgePadding = 0.dp,
          containerColor = MaterialTheme.colorScheme.surface,
        ) {
          uiState.tabs.forEachIndexed { idx, tab ->
            Tab(
              selected = idx == uiState.activeTabIndex,
              onClick = { viewModel.switchTab(idx) },
              text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Text(
                    text = if (tab.isDirty) "* ${tab.title}" else tab.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge,
                  )
                  Spacer(Modifier.width(6.dp))
                  IconButton(onClick = { viewModel.closeTab(idx) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Close ${tab.title}", modifier = Modifier.size(15.dp))
                  }
                }
              },
            )
          }
        }
      }

      Spacer(Modifier.height(6.dp))

      // Editor Toolbar
      val activeTab = uiState.activeTab
      Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            IconButton(
              onClick = { openFileLauncher.launch(arrayOf("text/*", "application/json", "application/xml", "*/*")) },
              modifier = Modifier.testTag("editor_open_file_btn"),
            ) {
              Icon(Icons.Filled.FolderOpen, contentDescription = "Open text file")
            }
            IconButton(
              onClick = { viewModel.saveActiveTab() },
              enabled = activeTab != null && activeTab.isDirty,
              modifier = Modifier.testTag("editor_save_btn"),
            ) {
              Icon(
                Icons.Filled.Save,
                contentDescription = "Save file",
                tint = if (activeTab?.isDirty == true) AccentEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = { viewModel.undo() },
              enabled = activeTab?.undoStack?.isNotEmpty() == true,
            ) {
              Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
            }
            IconButton(
              onClick = { viewModel.redo() },
              enabled = activeTab?.redoStack?.isNotEmpty() == true,
            ) {
              Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
            }
            IconButton(onClick = { viewModel.toggleFindReplace() }) {
              Icon(Icons.Filled.FindReplace, contentDescription = "Find and Replace")
            }
            IconButton(onClick = { viewModel.toggleAutoIndent(!themeConfig.autoIndent) }) {
              Icon(
                Icons.Filled.FormatIndentIncrease,
                contentDescription = "Toggle auto indent",
                tint = if (themeConfig.autoIndent) AccentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(onClick = { viewModel.adjustFontSize(themeConfig.editorFontSizeSp - 1) }) {
              Icon(Icons.Filled.Remove, contentDescription = "Decrease font size")
            }
            Text(
              text = "${themeConfig.editorFontSizeSp}sp",
              style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
            )
            IconButton(onClick = { viewModel.adjustFontSize(themeConfig.editorFontSizeSp + 1) }) {
              Icon(Icons.Filled.Add, contentDescription = "Increase font size")
            }
            if (activeTab?.language == CodeLanguage.SMALI) {
              FilledTonalButton(
                onClick = { smaliValidation = SmaliValidator.validate(activeTab.content) },
              ) {
                Icon(Icons.Filled.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Validate Smali")
              }
            }
          }

          if (activeTab != null) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box {
                Surface(
                  onClick = { showLangMenu = true },
                  shape = MaterialTheme.shapes.extraSmall,
                  color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                  Text(
                    text = "Syntax: ${activeTab.language.label}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
                DropdownMenu(expanded = showLangMenu, onDismissRequest = { showLangMenu = false }) {
                  CodeLanguage.entries.forEach { lang ->
                    DropdownMenuItem(
                      text = { Text(lang.label) },
                      onClick = {
                        showLangMenu = false
                        viewModel.setLanguage(lang)
                      },
                    )
                  }
                }
              }
              MonoTagChip(label = activeTab.encodingName)
              MonoTagChip(label = "${activeTab.content.lines().size} lines")
            }
          }
        }
      }

      // Find & Replace Panel
      AnimatedVisibility(visible = uiState.showFindReplace) {
        Surface(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                label = { Text("Find") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = uiState.replaceQuery,
                onValueChange = viewModel::updateReplaceQuery,
                label = { Text("Replace") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
            }
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
              Button(onClick = { viewModel.replaceAll() }) {
                Text("Replace All")
              }
            }
          }
        }
      }

      Spacer(Modifier.height(6.dp))

      // Code Surface with Synchronized Line Numbers Gutter
      if (activeTab == null) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
          Text("Open any text, XML, JSON, Kotlin, Java, Python, C/C++, or Smali file to start editing.")
        }
      } else {
        val verticalScroll = rememberScrollState()
        val horizontalScroll = rememberScrollState()
        val linesCount = remember(activeTab.content) { activeTab.content.count { it == '\n' } + 1 }
        val fontSize = themeConfig.editorFontSizeSp.sp
        val lineHeight = (themeConfig.editorFontSizeSp * 1.48f).sp
        val textStyle = TextStyle(
          fontFamily = MonoFontFamily,
          fontSize = fontSize,
          lineHeight = lineHeight,
          color = MaterialTheme.colorScheme.onSurface,
        )

        Surface(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(bottom = 10.dp),
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Row(
            modifier = Modifier
              .fillMaxSize()
              .verticalScroll(verticalScroll)
              .padding(vertical = 10.dp),
          ) {
            // Line Number Gutter
            Column(
              modifier = Modifier
                .padding(start = 8.dp, end = 10.dp),
              horizontalAlignment = Alignment.End,
            ) {
              for (lineNum in 1..linesCount) {
                Text(
                  text = lineNum.toString(),
                  style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                )
              }
            }

            // Code Field
            Box(
              modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .horizontalScroll(horizontalScroll)
                .padding(end = 12.dp),
            ) {
              BasicTextField(
                value = activeTab.content,
                onValueChange = { viewModel.updateActiveContent(it, themeConfig.autoIndent) },
                textStyle = textStyle,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                visualTransformation = CodeSyntaxTransformation(
                  language = activeTab.language,
                  isDarkTheme = themeConfig.mode.isDark,
                  searchHighlight = uiState.searchQuery,
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("code_editor_textfield"),
              )
            }
          }
        }
      }
    }
  }

  smaliValidation?.let { res ->
    AlertDialog(
      onDismissRequest = { smaliValidation = null },
      title = { Text(if (res.isValid) "Smali Structure Valid" else "Smali Validation Errors") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          if (res.isValid && res.warnings.isEmpty()) {
            Text("No structural errors detected. Safe to package.")
          }
          res.errors.forEach { err ->
            Text("• $err", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
          }
          res.warnings.forEach { warn ->
            Text("• $warn", style = MaterialTheme.typography.bodySmall, color = AccentAmber)
          }
        }
      },
      confirmButton = {
        Button(onClick = { smaliValidation = null }) { Text("OK") }
      },
    )
  }
}
