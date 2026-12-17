package com.saya.akan.lawan.feature_zip

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.domain.FileCategory
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.StorageSource
import com.saya.akan.lawan.domain.categorizeExtension
import com.saya.akan.lawan.ui.components.FileTypeBadge
import com.saya.akan.lawan.ui.components.MonoTagChip
import com.saya.akan.lawan.ui.components.MonochromeSectionCard
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.MonoFontFamily

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArchiveManagerScreen(
  viewModel: ArchiveManagerViewModel,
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

  val openArchivePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      viewModel.openFileNode(
        FileNode(
          id = it.toString(),
          name = it.lastPathSegment?.substringAfterLast('/') ?: "archive.zip",
          pathOrUri = it.toString(),
          isDirectory = false,
          sizeBytes = 0L,
          lastModifiedMillis = System.currentTimeMillis(),
          mimeType = "application/zip",
          extension = "zip",
          category = FileCategory.ARCHIVE,
          source = StorageSource.SAF_TREE,
        )
      )
    }
  }

  var showAddEntryDialog by remember { mutableStateOf(false) }

  BackHandler(enabled = uiState.currentFolderPrefix.isNotEmpty()) {
    viewModel.navigateUp()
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
      MonochromeSectionCard(
        title = uiState.archiveDisplayName.ifBlank { "Archive Manager" },
        subtitle = if (uiState.archiveFile != null) {
          val totalUncomp = uiState.allEntries.sumOf { it.uncompressedSize }
          val totalComp = uiState.allEntries.sumOf { it.compressedSize }
          "${uiState.allEntries.size} entries • Raw ${FormattingUtils.formatBytes(totalUncomp)} • Packed ${FormattingUtils.formatBytes(totalComp)}"
        } else {
          "Open ZIP, JAR, AAR, APK, TAR, or GZIP archives"
        },
        icon = Icons.Filled.Archive,
        trailing = {
          IconButton(
            onClick = { openArchivePicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
            modifier = Modifier.testTag("pick_archive_btn"),
          ) {
            Icon(Icons.Filled.FolderOpen, contentDescription = "Open archive from device")
          }
        },
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilledTonalButton(
            onClick = {
              val targets = if (uiState.selectedEntries.isEmpty()) emptyList() else uiState.selectedEntries.toList()
              viewModel.extractAllOrSelected(targets)
            },
            enabled = uiState.archiveFile != null,
          ) {
            Icon(Icons.Filled.Unarchive, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (uiState.selectedEntries.isEmpty()) "Extract All" else "Extract (${uiState.selectedEntries.size})")
          }
          FilledTonalButton(
            onClick = { viewModel.testIntegrity() },
            enabled = uiState.isZipEditable,
          ) {
            Icon(Icons.Filled.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Test CRC")
          }
          if (uiState.isZipEditable) {
            IconButton(onClick = { showAddEntryDialog = true }) {
              Icon(Icons.Filled.Add, contentDescription = "Add entry to ZIP")
            }
          }
          if (uiState.isZipEditable && uiState.selectedEntries.isNotEmpty()) {
            IconButton(onClick = { viewModel.deleteSelectedEntries() }) {
              Icon(Icons.Filled.Delete, contentDescription = "Delete selected entries", tint = MaterialTheme.colorScheme.error)
            }
          }
        }
      }

      Spacer(Modifier.height(8.dp))

      if (uiState.currentFolderPrefix.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = { viewModel.navigateUp() }) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back up in archive")
          }
          Text(
            text = "/${uiState.currentFolderPrefix}",
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (uiState.isLoading) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
      }

      LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
      ) {
        items(uiState.visibleItems, key = { it.path }) { entry ->
          val isSelected = entry.path in uiState.selectedEntries
          val shortName = entry.path.removePrefix(uiState.currentFolderPrefix).trimEnd('/')
          val ext = if (entry.isDirectory) "" else shortName.substringAfterLast('.', "")
          val category = categorizeExtension(ext, entry.isDirectory)

          Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            border = BorderStroke(
              width = if (isSelected) 1.5.dp else 1.dp,
              color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .combinedClickable(
                onClick = {
                  if (uiState.selectedEntries.isNotEmpty()) {
                    viewModel.toggleSelect(entry.path)
                  } else if (entry.isDirectory) {
                    viewModel.enterDirectory(entry.path)
                  } else {
                    viewModel.toggleSelect(entry.path)
                  }
                },
                onLongClick = { viewModel.toggleSelect(entry.path) },
              ),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              FileTypeBadge(category, ext, size = 36.dp)
              Spacer(Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(shortName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!entry.isDirectory) {
                  Text(
                    text = "${FormattingUtils.formatBytes(entry.uncompressedSize)} -> ${FormattingUtils.formatBytes(entry.compressedSize)} (${entry.compressionRatioPercent}% saved) • CRC ${entry.crc32.toString(16).uppercase()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              if (isSelected) {
                Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = AccentEmerald)
              }
            }
          }
        }
      }
    }
  }

  uiState.integrityReport?.let { report ->
    AlertDialog(
      onDismissRequest = { viewModel.dismissIntegrityReport() },
      title = { Text(if (report.isIntact) "Archive Integrity Passed" else "Corrupted Entries Found") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          MonoTagChip(
            label = "${report.passedEntries} / ${report.totalEntries} CRC32 verified",
            color = if (report.isIntact) AccentEmerald else MaterialTheme.colorScheme.error,
          )
          if (report.failedEntries.isNotEmpty()) {
            report.failedEntries.take(8).forEach {
              Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
          }
        }
      },
      confirmButton = {
        Button(onClick = { viewModel.dismissIntegrityReport() }) { Text("OK") }
      },
    )
  }

  if (showAddEntryDialog) {
    var entryName by remember { mutableStateOf("custom_note.txt") }
    var entryBody by remember { mutableStateOf("Added via MK Manager Archive Engine") }
    AlertDialog(
      onDismissRequest = { showAddEntryDialog = false },
      title = { Text("Add Entry to ZIP") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = entryName,
            onValueChange = { entryName = it },
            label = { Text("Entry filename") },
            singleLine = true,
          )
          OutlinedTextField(
            value = entryBody,
            onValueChange = { entryBody = it },
            label = { Text("Content") },
            minLines = 3,
          )
        }
      },
      confirmButton = {
        Button(onClick = {
          showAddEntryDialog = false
          viewModel.addEntryFromText(entryName, entryBody)
        }) { Text("Add") }
      },
      dismissButton = {
        TextButton(onClick = { showAddEntryDialog = false }) { Text("Cancel") }
      },
    )
  }
}
