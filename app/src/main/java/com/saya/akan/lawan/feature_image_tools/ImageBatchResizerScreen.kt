package com.saya.akan.lawan.feature_image_tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.ui.components.MonoTagChip
import com.saya.akan.lawan.ui.components.MonochromeSectionCard
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.MonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageBatchResizerScreen(
  viewModel: ImageBatchResizerViewModel,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(uiState.statusMessage) {
    val msg = uiState.statusMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatusMessage()
    }
  }

  val multiPhotoPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
  ) { uris: List<Uri> ->
    viewModel.addFromPickedUris(context, uris)
  }

  val docMultiPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenMultipleDocuments()
  ) { uris: List<Uri> ->
    viewModel.addFromPickedUris(context, uris)
  }

  var customWText by remember(uiState.config.customWidth) { mutableStateOf(uiState.config.customWidth.toString()) }
  var customHText by remember(uiState.config.customHeight) { mutableStateOf(uiState.config.customHeight.toString()) }
  var manualSizeText by remember(uiState.config.manualSizeValue) { mutableStateOf(uiState.config.manualSizeValue) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = Color.Transparent,
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(horizontal = 12.dp),
      contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        MonochromeSectionCard(
          title = "Edit Resolusi & Ukuran Gambar (.jpg)",
          subtitle = "Dukung semua format gambar (JPG, PNG, WEBP, HEIC, AVIF, GIF, BMP). Nama keluaran sama dgn file asli di /Galeri/Pictures/batch.",
          icon = Icons.Filled.PhotoSizeSelectLarge,
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = {
                  multiPhotoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                  )
                },
                modifier = Modifier
                  .weight(1f)
                  .testTag("batch_pick_gallery_btn"),
              ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pilih Galeri (Batch)")
              }
              FilledTonalButton(
                onClick = { docMultiPicker.launch(arrayOf("image/*", "*/*")) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("batch_pick_files_btn"),
              ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pilih Semua Format")
              }
            }

            if (uiState.queue.isNotEmpty()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "Antrean: ${uiState.queue.size} gambar",
                  style = MaterialTheme.typography.titleSmall,
                )
                TextButton(onClick = { viewModel.clearQueue() }) {
                  Text("Bersihkan")
                }
              }

              LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(uiState.queue, key = { idx, it -> "q_${idx}_${it.uri}" }) { idx, item ->
                  val selected = idx == uiState.selectedIndex
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.5.dp, if (selected) AccentCyan else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                      .width(104.dp)
                      .clickable { viewModel.selectQueueItem(idx) },
                  ) {
                    Column(modifier = Modifier.padding(6.dp)) {
                      AsyncImage(
                        model = item.uri,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                          .fillMaxWidth()
                          .height(68.dp)
                          .clip(RoundedCornerShape(6.dp)),
                      )
                      Spacer(Modifier.height(4.dp))
                      Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                          text = item.name,
                          style = MaterialTheme.typography.labelSmall,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                          modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { viewModel.removeQueueItem(idx) }) {
                          Icon(Icons.Filled.Close, contentDescription = "Hapus item", modifier = Modifier.size(14.dp))
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

      item {
        MonochromeSectionCard(
          title = "Pengaturan Resolusi & Ukuran File (.jpg)",
          subtitle = "Nama file hasil sama dengan file asli -> /Galeri/Pictures/batch/<nama_asli>.jpg",
          icon = Icons.Filled.Compress,
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Pilih Resolusi Target", style = MaterialTheme.typography.labelLarge)
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              ResizePreset.entries.forEach { preset ->
                FilterChip(
                  selected = uiState.config.preset == preset,
                  onClick = { viewModel.updateConfig { it.copy(preset = preset) } },
                  label = { Text(preset.label) },
                )
              }
            }

            if (uiState.config.preset == ResizePreset.CUSTOM) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedTextField(
                  value = customWText,
                  onValueChange = { v ->
                    customWText = v
                    v.toIntOrNull()?.let { w -> viewModel.updateConfig { it.copy(customWidth = w) } }
                  },
                  label = { Text("Lebar (px)") },
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  singleLine = true,
                  modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                  value = customHText,
                  onValueChange = { v ->
                    customHText = v
                    v.toIntOrNull()?.let { h -> viewModel.updateConfig { it.copy(customHeight = h) } }
                  },
                  label = { Text("Tinggi (px)") },
                  enabled = !uiState.config.keepAspectRatio,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  singleLine = true,
                  modifier = Modifier.weight(1f),
                )
              }
              Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                  checked = uiState.config.keepAspectRatio,
                  onCheckedChange = { locked -> viewModel.updateConfig { it.copy(keepAspectRatio = locked) } },
                )
                Text("Kunci rasio aspek otomatis", style = MaterialTheme.typography.bodySmall)
              }
            }

            Text(
              text = "Kualitas JPEG: ${uiState.config.jpegQuality}%",
              style = MaterialTheme.typography.labelLarge,
            )
            Slider(
              value = uiState.config.jpegQuality.toFloat(),
              onValueChange = { q -> viewModel.updateConfig { it.copy(jpegQuality = q.toInt()) } },
              valueRange = 10f..100f,
            )

            Text("Batas Ukuran Data Gambar", style = MaterialTheme.typography.labelLarge)
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              val kbPresets = listOf<Int?>(null, 50, 100, 200, 500, 1024, 2048)
              kbPresets.forEach { kb ->
                val bytesTarget = kb?.times(1024)
                val isSelected = !uiState.config.manualSizeEnabled && uiState.config.targetMaxBytes == bytesTarget
                FilterChip(
                  selected = isSelected,
                  onClick = {
                    viewModel.updateConfig {
                      it.copy(manualSizeEnabled = false, targetMaxBytes = bytesTarget)
                    }
                  },
                  label = {
                    Text(
                      when {
                        kb == null -> "Tanpa Batas"
                        kb >= 1024 -> "${kb / 1024} MB"
                        else -> "$kb KB"
                      }
                    )
                  },
                )
              }
              FilterChip(
                selected = uiState.config.manualSizeEnabled,
                onClick = {
                  val computed = ImageBatchResizerEngine.computeTargetMaxBytes(
                    manualSizeText,
                    uiState.config.manualSizeUnit,
                  )
                  viewModel.updateConfig {
                    it.copy(manualSizeEnabled = true, targetMaxBytes = computed)
                  }
                },
                label = { Text("Manual (Tulis Sendiri)") },
                modifier = Modifier.testTag("batch_manual_size_chip"),
              )
            }

            if (uiState.config.manualSizeEnabled) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                OutlinedTextField(
                  value = manualSizeText,
                  onValueChange = { txt ->
                    manualSizeText = txt
                    val bytes = ImageBatchResizerEngine.computeTargetMaxBytes(txt, uiState.config.manualSizeUnit)
                    viewModel.updateConfig {
                      it.copy(manualSizeValue = txt, targetMaxBytes = bytes)
                    }
                  },
                  label = { Text("Angka ukuran (${uiState.config.manualSizeUnit.label})") },
                  placeholder = { Text("Contoh: 150 atau 1.5") },
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                  singleLine = true,
                  modifier = Modifier
                    .weight(1f)
                    .testTag("batch_manual_size_input"),
                )
                TargetSizeUnit.entries.forEach { unit ->
                  FilterChip(
                    selected = uiState.config.manualSizeUnit == unit,
                    onClick = {
                      val bytes = ImageBatchResizerEngine.computeTargetMaxBytes(manualSizeText, unit)
                      viewModel.updateConfig {
                        it.copy(manualSizeUnit = unit, targetMaxBytes = bytes)
                      }
                    },
                    label = { Text(unit.label) },
                    modifier = Modifier.testTag("batch_unit_${unit.label.lowercase()}_chip"),
                  )
                }
              }
              val computedLabel = ImageBatchResizerEngine.computeTargetMaxBytes(
                uiState.config.manualSizeValue,
                uiState.config.manualSizeUnit,
              )?.let { "Target kompresi maksimal: ${FormattingUtils.formatBytes(it.toLong())}" }
                ?: "Masukkan angka > 0 untuk batas ukuran (${uiState.config.manualSizeUnit.label})"
              Text(
                text = computedLabel,
                style = MaterialTheme.typography.labelSmall,
                color = AccentCyan,
              )
            }

            if (uiState.isProcessing) {
              LinearProgressIndicator(
                progress = {
                  if (uiState.progressTotal > 0) uiState.progressCurrent.toFloat() / uiState.progressTotal.toFloat()
                  else 0f
                },
                modifier = Modifier.fillMaxWidth(),
              )
              Text(
                text = "Memproses ${uiState.progressCurrent} / ${uiState.progressTotal} gambar...",
                style = MaterialTheme.typography.labelMedium,
                color = AccentCyan,
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = { viewModel.processSingleSelected(context) },
                enabled = uiState.queue.isNotEmpty() && !uiState.isProcessing,
                modifier = Modifier
                  .weight(1f)
                  .testTag("batch_process_single_btn"),
              ) {
                Text("Ubah 1 Terpilih")
              }
              Button(
                onClick = { viewModel.processAllBatch(context) },
                enabled = uiState.queue.isNotEmpty() && !uiState.isProcessing,
                modifier = Modifier
                  .weight(1f)
                  .testTag("batch_process_all_btn"),
              ) {
                Icon(Icons.Filled.Collections, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Proses Batch (${uiState.queue.size})")
              }
            }
          }
        }
      }

      if (uiState.results.isNotEmpty()) {
        item {
          Text(
            text = "Hasil Tersimpan (.jpg di /Galeri/Pictures/batch)",
            style = MaterialTheme.typography.titleMedium,
          )
        }
        itemsIndexed(uiState.results, key = { idx, res -> "res_${idx}_${res.saved.displayName}" }) { _, res ->
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AccentEmerald, modifier = Modifier.size(20.dp))
              Spacer(Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = res.saved.displayName,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "${res.originalWidth}x${res.originalHeight} -> ${res.outputWidth}x${res.outputHeight} • ${FormattingUtils.formatBytes(res.saved.byteCount.toLong())}",
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = res.saved.displayPath,
                  style = MaterialTheme.typography.labelSmall,
                  color = AccentCyan,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              MonoTagChip(label = "JPG", color = AccentEmerald)
            }
          }
        }
      }
    }
  }
}
