package com.saya.akan.lawan.feature_hex

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.domain.FileCategory
import com.saya.akan.lawan.domain.FileNode
import com.saya.akan.lawan.domain.StorageSource
import com.saya.akan.lawan.ui.components.MonoTagChip
import com.saya.akan.lawan.ui.components.MonochromeSectionCard
import com.saya.akan.lawan.ui.theme.AccentAmber
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.MonoFontFamily

@Composable
fun HexEditorScreen(
  viewModel: HexEditorViewModel,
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

  val openBinaryLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      val name = it.lastPathSegment?.substringAfterLast('/') ?: "binary.bin"
      viewModel.openFileNode(
        FileNode(
          id = it.toString(),
          name = name,
          pathOrUri = it.toString(),
          isDirectory = false,
          sizeBytes = 0L,
          lastModifiedMillis = System.currentTimeMillis(),
          mimeType = "application/octet-stream",
          extension = name.substringAfterLast('.', "bin"),
          category = FileCategory.BINARY,
          source = StorageSource.SAF_TREE,
        )
      )
    }
  }

  var showJumpDialog by remember { mutableStateOf(false) }
  var showSearchDialog by remember { mutableStateOf(false) }
  var editByteOffset by remember { mutableStateOf<Int?>(null) }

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
      MonochromeSectionCard(
        title = uiState.fileName.ifBlank { "Hex Editor" },
        subtitle = "${FormattingUtils.formatBytes(uiState.totalBytes.toLong())} (${uiState.totalBytes} B) • ${uiState.modifiedOffsets.size} modified byte(s)",
        icon = Icons.Filled.Memory,
        trailing = {
          Row {
            IconButton(
              onClick = { openBinaryLauncher.launch(arrayOf("*/*")) },
              modifier = Modifier.testTag("hex_open_btn"),
            ) {
              Icon(Icons.Filled.FolderOpen, contentDescription = "Open binary file")
            }
            IconButton(
              onClick = { viewModel.saveChanges() },
              enabled = uiState.hasUnsavedChanges,
              modifier = Modifier.testTag("hex_save_btn"),
            ) {
              Icon(
                Icons.Filled.Save,
                contentDescription = "Save hex changes",
                tint = if (uiState.hasUnsavedChanges) AccentEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        },
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row {
            IconButton(onClick = { showJumpDialog = true }) {
              Icon(Icons.Filled.MyLocation, contentDescription = "Jump to offset")
            }
            IconButton(onClick = { showSearchDialog = true }) {
              Icon(Icons.Filled.Search, contentDescription = "Search bytes")
            }
            IconButton(
              onClick = { viewModel.undoLastByte() },
              enabled = uiState.undoHistory.isNotEmpty(),
            ) {
              Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo byte edit")
            }
            IconButton(
              onClick = { editByteOffset = uiState.selectedOffset },
              enabled = uiState.selectedOffset != null,
            ) {
              Icon(Icons.Filled.Edit, contentDescription = "Edit selected byte")
            }
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = { viewModel.prevPage() },
              enabled = uiState.pageStartOffset > 0,
            ) {
              Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
            }
            MonoTagChip(
              label = "0x${uiState.pageStartOffset.toString(16).uppercase()}",
            )
            IconButton(
              onClick = { viewModel.nextPage() },
              enabled = uiState.pageStartOffset + uiState.pageSize < uiState.totalBytes,
            ) {
              Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page")
            }
          }
        }
      }

      Spacer(Modifier.height(6.dp))

      // Header Row (8 bytes per line for crisp mobile + tablet alignment)
      val bytesPerRow = 8
      val pageEnd = (uiState.pageStartOffset + uiState.pageSize).coerceAtMost(uiState.bytes.size)
      val rowOffsets = remember(uiState.pageStartOffset, pageEnd) {
        (uiState.pageStartOffset until pageEnd step bytesPerRow).toList()
      }

      Surface(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .padding(bottom = 10.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      ) {
        Column(modifier = Modifier.fillMaxSize()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .background(MaterialTheme.colorScheme.surfaceContainerHigh)
              .padding(horizontal = 10.dp, vertical = 6.dp),
          ) {
            Text(
              text = "OFFSET",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
              modifier = Modifier.width(68.dp),
            )
            Text(
              text = "00 01 02 03 04 05 06 07",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
              modifier = Modifier.weight(1f),
            )
            Text(
              text = "ASCII",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
              modifier = Modifier.width(66.dp),
            )
          }

          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            items(rowOffsets, key = { it }) { rowStart ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = rowStart.toString(16).uppercase().padStart(8, '0'),
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontSize = 10.5.sp),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.width(68.dp),
                )

                Row(
                  modifier = Modifier.weight(1f),
                  horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                  for (col in 0 until bytesPerRow) {
                    val off = rowStart + col
                    if (off < uiState.bytes.size) {
                      val b = uiState.bytes[off].toInt() and 0xFF
                      val isSelected = off == uiState.selectedOffset
                      val isModified = off in uiState.modifiedOffsets
                      val bg = when {
                        isSelected -> AccentCyan.copy(alpha = 0.28f)
                        isModified -> AccentAmber.copy(alpha = 0.22f)
                        else -> Color.Transparent
                      }
                      Box(
                        modifier = Modifier
                          .background(bg, RoundedCornerShape(3.dp))
                          .clickable {
                            viewModel.selectOffset(off)
                            editByteOffset = off
                          }
                          .padding(horizontal = 2.dp, vertical = 2.dp),
                      ) {
                        Text(
                          text = b.toString(16).uppercase().padStart(2, '0'),
                          style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = if (isModified || isSelected) FontWeight.Bold else FontWeight.Normal,
                          ),
                          color = if (isModified) AccentAmber else MaterialTheme.colorScheme.onSurface,
                        )
                      }
                    } else {
                      Text("  ", style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily))
                    }
                  }
                }

                val ascii = buildString {
                  for (col in 0 until bytesPerRow) {
                    val off = rowStart + col
                    if (off < uiState.bytes.size) {
                      val c = uiState.bytes[off].toInt() and 0xFF
                      append(if (c in 0x20..0x7E) c.toChar() else '.')
                    }
                  }
                }
                Text(
                  text = ascii,
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontSize = 11.sp),
                  color = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.width(66.dp),
                )
              }
            }
          }
        }
      }
    }
  }

  if (showJumpDialog) {
    var offText by remember { mutableStateOf("0x0") }
    AlertDialog(
      onDismissRequest = { showJumpDialog = false },
      title = { Text("Jump to Offset") },
      text = {
        OutlinedTextField(
          value = offText,
          onValueChange = { offText = it },
          label = { Text("Hex (e.g. 0x1A0) or Decimal") },
          singleLine = true,
        )
      },
      confirmButton = {
        Button(onClick = {
          showJumpDialog = false
          viewModel.jumpToOffset(offText)
        }) { Text("Jump") }
      },
      dismissButton = {
        TextButton(onClick = { showJumpDialog = false }) { Text("Cancel") }
      },
    )
  }

  if (showSearchDialog) {
    var query by remember { mutableStateOf("") }
    var hexMode by remember { mutableStateOf(true) }
    AlertDialog(
      onDismissRequest = { showSearchDialog = false },
      title = { Text("Search Bytes") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(if (hexMode) "Hex pattern (e.g. 50 4B 03 04)" else "ASCII text") },
            singleLine = true,
          )
          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = hexMode, onCheckedChange = { hexMode = it })
            Text("Hex byte mode (uncheck for UTF-8 text)")
          }
        }
      },
      confirmButton = {
        Button(onClick = {
          showSearchDialog = false
          viewModel.searchBytes(query, hexMode)
        }) { Text("Find Next") }
      },
      dismissButton = {
        TextButton(onClick = { showSearchDialog = false }) { Text("Cancel") }
      },
    )
  }

  editByteOffset?.let { off ->
    val currentVal = uiState.bytes.getOrNull(off)?.let { (it.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0') } ?: "00"
    var hexInput by remember(off) { mutableStateOf(currentVal) }
    AlertDialog(
      onDismissRequest = { editByteOffset = null },
      title = { Text("Edit Byte @ 0x${off.toString(16).uppercase().padStart(8, '0')}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Current: 0x$currentVal (${currentVal.toInt(16)})", style = MaterialTheme.typography.bodySmall)
          OutlinedTextField(
            value = hexInput,
            onValueChange = { if (it.length <= 2) hexInput = it.uppercase() },
            label = { Text("New hex byte (00..FF)") },
            singleLine = true,
          )
        }
      },
      confirmButton = {
        Button(onClick = {
          viewModel.editByte(off, hexInput)
          editByteOffset = null
        }) { Text("Apply") }
      },
      dismissButton = {
        TextButton(onClick = { editByteOffset = null }) { Text("Cancel") }
      },
    )
  }
}
