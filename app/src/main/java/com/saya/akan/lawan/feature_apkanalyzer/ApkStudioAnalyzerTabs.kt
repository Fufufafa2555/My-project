package com.saya.akan.lawan.feature_apkanalyzer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.domain.ElfStringEntry
import com.saya.akan.lawan.ui.components.MonoTagChip
import com.saya.akan.lawan.ui.components.MonochromeSectionCard
import com.saya.akan.lawan.ui.theme.AccentAmber
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.MonoFontFamily

@Composable
fun ApkOverviewAndManifestTab(
  uiState: ApkStudioUiState,
  showManifestXml: Boolean,
) {
  val analysis = uiState.analysis
  if (analysis == null) {
    Text("Select an APK file to analyze.", style = MaterialTheme.typography.bodyMedium)
    return
  }

  if (showManifestXml) {
    val xmlText = analysis.manifestInfo?.rawDecodedXml ?: analysis.manifestParseError ?: "Manifest unavailable"
    Surface(
      modifier = Modifier.fillMaxSize().padding(bottom = 12.dp),
      shape = MaterialTheme.shapes.medium,
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
      Text(
        text = xmlText,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
        modifier = Modifier
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .horizontalScroll(rememberScrollState())
          .padding(12.dp),
      )
    }
    return
  }

  val m = analysis.manifestInfo
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    contentPadding = PaddingValues(bottom = 16.dp),
  ) {
    item {
      MonochromeSectionCard(
        title = m?.packageName ?: analysis.apkName,
        subtitle = "Version ${m?.versionName ?: "?"} (code ${m?.versionCode ?: 0}) • minSdk ${m?.minSdkVersion ?: "?"} / targetSdk ${m?.targetSdkVersion ?: "?"}",
        icon = Icons.Filled.Android,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          MonoTagChip("APK ${FormattingUtils.formatBytes(analysis.fileSizeBytes)}")
          MonoTagChip("${analysis.entries.size} entries")
          MonoTagChip("${analysis.dexFiles.size} DEX", AccentCyan)
          MonoTagChip("${analysis.nativeLibs.size} .so", AccentAmber)
          if (analysis.hasResourcesArsc) MonoTagChip("ARSC", AccentEmerald)
        }
      }
    }

    item {
      val sig = analysis.signatureInfo
      MonochromeSectionCard(
        title = "Certificate & Signature",
        subtitle = sig?.subjectDn ?: "No signature info",
        icon = Icons.Filled.Security,
      ) {
        if (sig != null) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              MonoTagChip(if (sig.hasV1Signature) "v1 JAR" else "No v1", if (sig.hasV1Signature) AccentEmerald else AccentAmber)
              MonoTagChip(if (sig.hasV2OrV3SigningBlock) "v2/v3 SigBlock" else "No v2/v3")
            }
            Text("Issuer: ${sig.issuerDn}", style = MaterialTheme.typography.bodySmall)
            Text("Algorithm: ${sig.sigAlgName} • Valid: ${sig.validFrom} → ${sig.validUntil}", style = MaterialTheme.typography.bodySmall)
            Text("SHA-256: ${sig.sha256Fingerprint}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily))
            Text(sig.isSignatureValidNote, style = MaterialTheme.typography.bodySmall, color = AccentAmber)
          }
        }
      }
    }

    if (m != null) {
      item {
        MonochromeSectionCard(
          title = "Permissions (${m.permissions.size})",
          subtitle = "Declared uses-permission entries",
        ) {
          if (m.permissions.isEmpty()) {
            Text("None declared", style = MaterialTheme.typography.bodySmall)
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
              m.permissions.forEach { p ->
                Text("• $p", style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily))
              }
            }
          }
        }
      }

      item {
        MonochromeSectionCard(
          title = "Components",
          subtitle = "${m.activities.size} Activities • ${m.services.size} Services • ${m.receivers.size} Receivers",
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (m.activities + m.services + m.receivers + m.providers).forEach { comp ->
              Row(verticalAlignment = Alignment.CenterVertically) {
                MonoTagChip(comp.type.uppercase(), AccentCyan)
                Spacer(Modifier.width(8.dp))
                Text(comp.name, style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily), maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
      }
    }

    item {
      MonochromeSectionCard(
        title = "DEX & Native Structure",
        subtitle = "Uncompressed total: ${FormattingUtils.formatBytes(analysis.totalUncompressedBytes)}",
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          analysis.dexFiles.forEach { d ->
            Text("DEX: ${d.path} (${FormattingUtils.formatBytes(d.uncompressedSize)})", style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily))
          }
          analysis.nativeLibs.forEach { lib ->
            Text("LIB: ${lib.path} (${FormattingUtils.formatBytes(lib.uncompressedSize)})", style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily))
          }
          Text("Top Archive Entries:", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
          analysis.entries.take(30).forEach { e ->
            Text("${e.path}  (${FormattingUtils.formatBytes(e.uncompressedSize)})", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily), color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    }
  }
}

@Composable
fun DexAndSmaliTab(
  uiState: ApkStudioUiState,
  viewModel: ApkStudioViewModel,
) {
  val analysis = uiState.analysis
  val dex = uiState.dexInfo
  var showPatchStringDialog by remember { mutableStateOf(false) }

  Column(modifier = Modifier.fillMaxSize()) {
    if (analysis != null && analysis.dexFiles.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        analysis.dexFiles.forEach { entry ->
          FilledTonalButton(onClick = { viewModel.loadDexEntry(entry.path) }) {
            Text(entry.path, style = MaterialTheme.typography.labelMedium)
          }
        }
      }
      Spacer(Modifier.height(6.dp))
    }

    if (dex == null) {
      Text("No DEX file parsed in this APK.", style = MaterialTheme.typography.bodyMedium)
      return
    }

    MonochromeSectionCard(
      title = "${dex.fileName} (DEX v${dex.version})",
      subtitle = "${dex.classCount} Classes • ${dex.methodCount} Methods • ${dex.fieldCount} Fields • ${dex.stringCount} Strings",
      icon = Icons.Filled.Memory,
      trailing = {
        IconButton(onClick = { showPatchStringDialog = true }) {
          Icon(Icons.Filled.Edit, contentDescription = "Patch DEX string constant")
        }
      },
    ) {
      Text(
        "Adler32: ${dex.checksumHex} • SHA1: ${dex.signatureSha1Hex.take(16)}...",
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
      )
      Spacer(Modifier.height(6.dp))
      OutlinedTextField(
        value = uiState.dexSearchQuery,
        onValueChange = viewModel::updateDexSearch,
        placeholder = { Text("Search class or method...") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
    }

    Spacer(Modifier.height(8.dp))

    val filteredClasses = remember(dex, uiState.dexSearchQuery) {
      val q = uiState.dexSearchQuery.trim()
      if (q.isBlank()) dex.classes.take(80)
      else dex.classes.filter { cls ->
        cls.className.contains(q, true) || cls.methods.any { it.name.contains(q, true) }
      }.take(80)
    }

    LazyColumn(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      contentPadding = PaddingValues(bottom = 16.dp),
    ) {
      items(filteredClasses, key = { it.descriptor }) { cls ->
        val isSelected = uiState.selectedDexClass?.descriptor == cls.descriptor
        Surface(
          onClick = { viewModel.selectDexClass(cls) },
          shape = MaterialTheme.shapes.medium,
          color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            Text(cls.className, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            Text(
              "${cls.accessFlagsText} • ${cls.fields.size} fields • ${cls.methods.size} methods",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isSelected) {
              Spacer(Modifier.height(6.dp))
              cls.fields.forEach { f ->
                Text("FIELD: ${f.accessFlagsText} ${f.name}: ${f.typeDescriptor}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily))
              }
              cls.methods.forEach { m ->
                Surface(
                  onClick = { viewModel.selectDexMethod(m) },
                  shape = MaterialTheme.shapes.small,
                  color = if (uiState.selectedDexMethod?.methodIndex == m.methodIndex) AccentCyan.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow,
                  modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                ) {
                  Text(
                    "METHOD: ${m.name}(${m.parameters.joinToString(",")})${m.returnType}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    modifier = Modifier.padding(6.dp),
                  )
                }
              }
            }
          }
        }
      }

      if (uiState.smaliEditorText.isNotBlank()) {
        item {
          MonochromeSectionCard(
            title = "Smali Disassembly & Editor",
            subtitle = "Validate Smali structure before saving to workspace",
            trailing = {
              FilledTonalButton(onClick = { viewModel.validateAndSaveSmaliToWorkspace() }) {
                Icon(Icons.Filled.Verified, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Validate & Save")
              }
            },
          ) {
            OutlinedTextField(
              value = uiState.smaliEditorText,
              onValueChange = viewModel::updateSmaliText,
              textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
              minLines = 8,
              modifier = Modifier.fillMaxWidth(),
            )
            uiState.smaliValidation?.let { v ->
              Spacer(Modifier.height(6.dp))
              Text(
                text = if (v.isValid) "Smali validation passed (${v.warnings.size} warnings)" else v.errors.joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                color = if (v.isValid) AccentEmerald else MaterialTheme.colorScheme.error,
              )
            }
          }
        }
      }
    }
  }

  if (showPatchStringDialog) {
    var oldStr by remember { mutableStateOf(dex?.strings?.firstOrNull { !it.startsWith("L") && !it.startsWith("(") } ?: "") }
    var newStr by remember { mutableStateOf(oldStr) }
    AlertDialog(
      onDismissRequest = { showPatchStringDialog = false },
      title = { Text("Patch DEX String Constant") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            "Updates string in DEX pool safely (new UTF-8 length <= original) & recalculates SHA-1 + Adler32 header checksums.",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(value = oldStr, onValueChange = { oldStr = it }, label = { Text("Original string") })
          OutlinedTextField(value = newStr, onValueChange = { newStr = it }, label = { Text("New string (<= original bytes)") })
        }
      },
      confirmButton = {
        Button(onClick = {
          showPatchStringDialog = false
          viewModel.patchDexStringConstant(oldStr, newStr)
        }) { Text("Patch DEX") }
      },
      dismissButton = {
        TextButton(onClick = { showPatchStringDialog = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
fun ElfSoTab(
  uiState: ApkStudioUiState,
  viewModel: ApkStudioViewModel,
) {
  val analysis = uiState.analysis
  val elf = uiState.elfInfo
  var editStringTarget by remember { mutableStateOf<ElfStringEntry?>(null) }

  Column(modifier = Modifier.fillMaxSize()) {
    if (analysis != null && analysis.nativeLibs.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        analysis.nativeLibs.forEach { lib ->
          FilledTonalButton(onClick = { viewModel.loadElfEntry(lib.path) }) {
            Text(lib.path, style = MaterialTheme.typography.labelMedium)
          }
        }
      }
      Spacer(Modifier.height(6.dp))
    }

    if (elf == null) {
      Text("No ELF .so native libraries found in this APK.", style = MaterialTheme.typography.bodyMedium)
      return
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.spacedBy(10.dp),
      contentPadding = PaddingValues(bottom = 16.dp),
    ) {
      item {
        MonochromeSectionCard(
          title = elf.fileName,
          subtitle = "${if (elf.is64Bit) "ELF64" else "ELF32"} • ${elf.machineArch} • ${elf.endianness}",
        ) {
          Text("Type: ${elf.elfType} • Entry: ${elf.entryPointHex} • Sections: ${elf.sectionHeaderCount}", style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily))
          Spacer(Modifier.height(6.dp))
          Text(
            "Tata Cara Edit ELF .so:\n1. Section .rodata menyimpan teks/konstanta read-only; aman diedit selama panjang byte baru <= panjang slot asli.\n2. Section .text berisi opcode ARM64/ARM; ubah hanya via Hex Editor dengan ukuran instruksi identik.\n3. Mengubah nama simbol JNI di .dynstr dapat memutus koneksi dengan kode Java/Kotlin.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      item {
        MonochromeSectionCard(title = "ELF Sections (${elf.sections.size})", subtitle = "Terjemahan fungsi setiap section") {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            elf.sections.forEach { sec ->
              Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Text(sec.name, style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily))
                  Spacer(Modifier.width(8.dp))
                  MonoTagChip("${sec.typeName} [${sec.flagsText}]")
                }
                Text("Offset 0x${sec.offset.toString(16)} • Size ${sec.size} B", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily))
                Text(sec.indonesianExplanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
          }
        }
      }

      item {
        MonochromeSectionCard(title = "Editable .rodata / .dynstr Strings (${elf.editableStrings.size})", subtitle = "Tap untuk edit panjang tetap (safe offset)") {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            elf.editableStrings.forEach { entry ->
              Surface(
                onClick = { editStringTarget = entry },
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(entry.value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily))
                    Text("${entry.sectionName} @ 0x${entry.fileOffset.toString(16)} (max ${entry.maxByteLength} B)", style = MaterialTheme.typography.labelSmall)
                  }
                  Icon(Icons.Filled.Edit, contentDescription = "Edit ELF string")
                }
              }
            }
          }
        }
      }
    }
  }

  editStringTarget?.let { target ->
    var newText by remember(target) { mutableStateOf(target.value) }
    AlertDialog(
      onDismissRequest = { editStringTarget = null },
      title = { Text("Edit ELF String (${target.sectionName})") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Max safe length: ${target.maxByteLength} UTF-8 bytes", style = MaterialTheme.typography.bodySmall)
          OutlinedTextField(value = newText, onValueChange = { newText = it }, label = { Text("New text") })
        }
      },
      confirmButton = {
        Button(onClick = {
          viewModel.patchElfString(target.fileOffset, target.maxByteLength, newText)
          editStringTarget = null
        }) { Text("Patch ELF") }
      },
      dismissButton = {
        TextButton(onClick = { editStringTarget = null }) { Text("Cancel") }
      },
    )
  }
}
