package com.saya.akan.lawan.feature_apkanalyzer

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saya.akan.lawan.domain.ArscStringEntry
import com.saya.akan.lawan.ui.components.MonoTagChip
import com.saya.akan.lawan.ui.components.MonochromeSectionCard
import com.saya.akan.lawan.ui.theme.AccentAmber
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.MonoFontFamily

@Composable
fun ResourceEditorTab(
  uiState: ApkStudioUiState,
  viewModel: ApkStudioViewModel,
) {
  val arsc = uiState.arscTable
  val analysis = uiState.analysis
  var editStringTarget by remember { mutableStateOf<ArscStringEntry?>(null) }
  var filterQuery by remember { mutableStateOf("") }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    contentPadding = PaddingValues(bottom = 16.dp),
  ) {
    if (arsc != null) {
      item {
        MonochromeSectionCard(
          title = "resources.arsc (${arsc.packageName})",
          subtitle = "Package ID 0x${arsc.packageId.toString(16)} • ${arsc.entries.size} resource IDs • ${arsc.globalStringsCount} global strings",
          trailing = {
            if (uiState.pendingArscEdits.isNotEmpty()) {
              FilledTonalButton(onClick = { viewModel.applyArscEditsToWorkspace() }) {
                Text("Stage (${uiState.pendingArscEdits.size})")
              }
            }
          },
        ) {
          OutlinedTextField(
            value = filterQuery,
            onValueChange = { filterQuery = it },
            placeholder = { Text("Filter resource name, ID (0x7f...), or value...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }

      if (uiState.pendingArscEdits.isNotEmpty()) {
        item {
          MonochromeSectionCard(
            title = "Pending Resource Changes (${uiState.pendingArscEdits.size})",
            subtitle = "Unedited resources stay untouched when rebuilt",
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              uiState.pendingArscEdits.values.forEach { diff ->
                Text(
                  "${diff.resourceIdHex} ${diff.resourceName}: \"${diff.originalValue}\" -> \"${diff.newValue}\"",
                  style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                  color = AccentEmerald,
                )
              }
            }
          }
        }
      }

      val filteredStrings = arsc.editableStrings.filter { s ->
        filterQuery.isBlank() ||
          s.value.contains(filterQuery, true) ||
          s.resourceNames.any { it.contains(filterQuery, true) } ||
          s.resourceIds.any { it.contains(filterQuery, true) }
      }.take(80)

      item {
        Text("Editable String Pool (${filteredStrings.size})", style = MaterialTheme.typography.titleMedium)
      }

      items(filteredStrings, key = { it.poolIndex }) { strEntry ->
        val pending = uiState.pendingArscEdits[strEntry.poolIndex]
        Surface(
          onClick = { editStringTarget = strEntry },
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, if (pending != null) AccentEmerald else MaterialTheme.colorScheme.outlineVariant),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = pending?.newValue ?: strEntry.value,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "#${strEntry.poolIndex} • ${strEntry.resourceIds.firstOrNull() ?: "pool"} ${strEntry.resourceNames.firstOrNull() ?: ""}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Icon(Icons.Filled.Edit, contentDescription = "Edit resource string")
          }
        }
      }

      val nonStringEntries = arsc.entries.filter {
        it.stringPoolIndex == null && (filterQuery.isBlank() || it.entryName.contains(filterQuery, true) || it.resourceIdHex.contains(filterQuery, true))
      }.take(40)
      if (nonStringEntries.isNotEmpty()) {
        item {
          MonochromeSectionCard(title = "Other Resource IDs (${nonStringEntries.size})", subtitle = "Typed ARSC entries") {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
              nonStringEntries.forEach { e ->
                Text(
                  "${e.resourceIdHex} [${e.configLabel}] ${e.typeName}/${e.entryName} = ${e.displayValue}",
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                )
              }
            }
          }
        }
      }
    }

    if (analysis != null && analysis.resourceEntries.isNotEmpty()) {
      item {
        Text("Drawables, Mipmaps & XML Resources (${analysis.resourceEntries.size})", style = MaterialTheme.typography.titleMedium)
      }
      items(analysis.resourceEntries.take(60), key = { it.path }) { resEntry ->
        Surface(
          onClick = { viewModel.previewResourceFile(resEntry.path) },
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(resEntry.path, style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily), modifier = Modifier.weight(1f))
            MonoTagChip(
              label = when {
                resEntry.path.contains("mipmap") -> "MIPMAP"
                resEntry.path.contains("drawable") -> "DRAWABLE"
                resEntry.path.endsWith(".xml") -> "XML"
                else -> "RES"
              },
            )
          }
        }
      }
    }
  }

  editStringTarget?.let { target ->
    val initial = uiState.pendingArscEdits[target.poolIndex]?.newValue ?: target.value
    var value by remember(target) { mutableStateOf(initial) }
    AlertDialog(
      onDismissRequest = { editStringTarget = null },
      title = { Text("Edit Resource String #${target.poolIndex}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(target.resourceNames.joinToString(", ").ifBlank { "Global string" }, style = MaterialTheme.typography.labelSmall)
          OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("Value") })
        }
      },
      confirmButton = {
        Button(onClick = {
          viewModel.stageArscStringEdit(
            poolIndex = target.poolIndex,
            resName = target.resourceNames.firstOrNull() ?: "pool_${target.poolIndex}",
            resIdHex = target.resourceIds.firstOrNull() ?: "0x7f000000",
            original = target.value,
            newValue = value,
          )
          editStringTarget = null
        }) { Text("Save Edit") }
      },
      dismissButton = {
        TextButton(onClick = { editStringTarget = null }) { Text("Cancel") }
      },
    )
  }

  if (uiState.previewedResXmlContent != null || uiState.previewedImageBytes != null) {
    AlertDialog(
      onDismissRequest = { viewModel.dismissResourcePreview() },
      title = { Text(uiState.previewedResXmlPath ?: uiState.previewedImagePath ?: "Resource Preview") },
      text = {
        val imgBytes = uiState.previewedImageBytes
        if (imgBytes != null) {
          val bmp = remember(imgBytes) { BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size) }
          if (bmp != null) {
            Image(bitmap = bmp.asImageBitmap(), contentDescription = "Resource image", modifier = Modifier.size(160.dp))
          } else {
            Text("Image format cannot be decoded as bitmap (${imgBytes.size} B)")
          }
        } else {
          Text(
            text = uiState.previewedResXmlContent.orEmpty(),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
            modifier = Modifier.verticalScroll(rememberScrollState()),
          )
        }
      },
      confirmButton = {
        Button(onClick = { viewModel.dismissResourcePreview() }) { Text("Close") }
      },
    )
  }
}

@Composable
fun ApkBuilderAndSignerTab(
  uiState: ApkStudioUiState,
  viewModel: ApkStudioViewModel,
) {
  var showKeystoreDialog by remember { mutableStateOf(false) }
  var pendingKeystoreUri by remember { mutableStateOf<Uri?>(null) }

  val keystorePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      pendingKeystoreUri = it
      showKeystoreDialog = true
    }
  }

  val exportApkLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
  ) { uri: Uri? ->
    uri?.let { viewModel.exportBuiltApkToUri(it) }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    contentPadding = PaddingValues(bottom = 16.dp),
  ) {
    item {
      Surface(
        shape = MaterialTheme.shapes.medium,
        color = AccentAmber.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.5f)),
      ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.Warning, contentDescription = null, tint = AccentAmber)
          Spacer(Modifier.width(10.dp))
          Text(
            "APK sumber tidak pernah diubah. Semua hasil disimpan sebagai APK baru di workspace terisolasi. Mengedit konten APK membatalkan tanda tangan asli—tanda tangani ulang sebelum dipasang.",
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    }

    item {
      MonochromeSectionCard(
        title = "Workspace & Pending Edits",
        subtitle = "Source: ${uiState.sourceApkFile?.name ?: "None"} • ${uiState.pendingFileOverrides.size} file override(s), ${uiState.pendingArscEdits.size} ARSC edit(s)",
        icon = Icons.Filled.Build,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(onClick = { viewModel.buildAndOptionallySignApk(signOutput = false) }) {
            Text("Build Unsigned")
          }
          Button(onClick = { viewModel.buildAndOptionallySignApk(signOutput = true) }) {
            Text("Build & Sign")
          }
        }
      }
    }

    item {
      MonochromeSectionCard(
        title = "APK Signer (v1 JAR / PKCS#7)",
        subtitle = uiState.activeCredentials?.label ?: "No signing key loaded",
        icon = Icons.Filled.Key,
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { keystorePicker.launch(arrayOf("*/*")) }) {
              Text("Load Keystore (.p12/.bks)")
            }
            FilledTonalButton(onClick = { viewModel.generateLocalSigningKey() }) {
              Text("Generate Local Key")
            }
          }
          Text(
            "Catatan: Signer bawaan membuat tanda tangan APK v1 (JAR/CMS SHA256withRSA) secara lokal.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    uiState.builtApkFile?.let { built ->
      item {
        MonochromeSectionCard(
          title = "Built Output Ready",
          subtitle = "${built.name} (${built.length()} bytes)",
        ) {
          Button(
            onClick = { exportApkLauncher.launch(built.name) },
          ) {
            Icon(Icons.Filled.FileDownload, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Save APK to Chosen Directory")
          }
        }
      }
    }

    if (uiState.buildLogs.isNotEmpty()) {
      item {
        MonochromeSectionCard(title = "Build Logs (${uiState.buildLogs.size})", subtitle = "Validation & packaging trace") {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            uiState.buildLogs.forEach { log ->
              val color = when (log.level) {
                "ERROR" -> MaterialTheme.colorScheme.error
                "WARN" -> AccentAmber
                "SUCCESS" -> AccentEmerald
                else -> AccentCyan
              }
              Text(
                "[${log.level}] ${log.message}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Medium),
                color = color,
              )
            }
          }
        }
      }
    }
  }

  if (showKeystoreDialog && pendingKeystoreUri != null) {
    var storePass by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var keyPass by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showKeystoreDialog = false },
      title = { Text("Unlock Keystore") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = storePass, onValueChange = { storePass = it }, label = { Text("Store password") })
          OutlinedTextField(value = alias, onValueChange = { alias = it }, label = { Text("Key alias (optional for first)") })
          OutlinedTextField(value = keyPass, onValueChange = { keyPass = it }, label = { Text("Key password") })
        }
      },
      confirmButton = {
        Button(onClick = {
          val u = pendingKeystoreUri!!
          showKeystoreDialog = false
          viewModel.loadUserKeystoreUri(u, storePass, alias, keyPass.ifBlank { storePass })
        }) { Text("Load") }
      },
      dismissButton = {
        TextButton(onClick = { showKeystoreDialog = false }) { Text("Cancel") }
      },
    )
  }
}
