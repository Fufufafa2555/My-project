package com.saya.akan.lawan.feature_image_tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.ui.components.MonoTagChip
import com.saya.akan.lawan.ui.components.MonochromeSectionCard
import com.saya.akan.lawan.ui.theme.AccentAmber
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.MonoFontFamily

private enum class PreviewBackdropStyle(val label: String) {
  CHECKERBOARD("Transparan"),
  BLACK("Hitam"),
  WHITE("Putih"),
  GREEN("Layar Hijau"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackgroundRemoverScreen(
  viewModel: BackgroundRemoverViewModel,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  var previewBackdrop by remember { mutableStateOf(PreviewBackdropStyle.CHECKERBOARD) }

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
          title = "Hapus Latar Belakang (.webp)",
          subtitle = "Pilih mode Online / Offline, proses 1 gambar atau Batch. Nama file hasil sama dengan file asli di /Galeri/Pictures/NoBG.",
          icon = Icons.Filled.AutoFixHigh,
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
                  .testTag("nobg_pick_gallery_btn"),
              ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pilih Galeri (Batch)")
              }
              FilledTonalButton(
                onClick = { docMultiPicker.launch(arrayOf("image/*", "*/*")) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("nobg_pick_file_btn"),
              ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pilih File")
              }
            }

            // 2-Way Engine Selector: Offline vs Online
            Text("Pilih Metode Pemrosesan (2 Cara)", style = MaterialTheme.typography.labelLarge)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilterChip(
                selected = uiState.channel == BgProcessingChannel.OFFLINE,
                onClick = { viewModel.selectChannel(context, BgProcessingChannel.OFFLINE) },
                leadingIcon = { Icon(Icons.Filled.OfflineBolt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Offline (Tanpa Kuota)") },
                modifier = Modifier
                  .weight(1f)
                  .testTag("nobg_channel_offline"),
              )
              FilterChip(
                selected = uiState.channel == BgProcessingChannel.ONLINE,
                onClick = { viewModel.selectChannel(context, BgProcessingChannel.ONLINE) },
                leadingIcon = { Icon(Icons.Filled.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Online (Cloud AI)") },
                modifier = Modifier
                  .weight(1f)
                  .testTag("nobg_channel_online"),
              )
            }

            // Detailed sub-modes under chosen channel
            val channelModes = BgRemovalMode.entries.filter { it.channel == uiState.channel }
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              channelModes.forEach { m ->
                FilterChip(
                  selected = uiState.mode == m,
                  onClick = { viewModel.setMode(context, m) },
                  label = { Text(m.label) },
                )
              }
            }

            if (uiState.mode == BgRemovalMode.ONLINE_REMOVE_BG_API) {
              OutlinedTextField(
                value = uiState.removeBgApiKey,
                onValueChange = viewModel::updateRemoveBgApiKey,
                label = { Text("Remove.bg API Key (Opsional)") },
                placeholder = { Text("Kosongkan untuk pakai Cloud AI gratis Play Services") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
            }

            if (uiState.queue.isNotEmpty()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text("Antrean: ${uiState.queue.size} gambar", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { viewModel.clearQueue() }) { Text("Bersihkan") }
              }

              LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(uiState.queue, key = { idx, it -> "bgq_${idx}_${it.uri}" }) { idx, item ->
                  val selected = idx == uiState.selectedIndex
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.5.dp, if (selected) AccentCyan else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                      .width(102.dp)
                      .clickable { viewModel.selectQueueItem(context, idx) },
                  ) {
                    Column(modifier = Modifier.padding(6.dp)) {
                      AsyncImage(
                        model = item.uri,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                          .fillMaxWidth()
                          .height(64.dp)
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
                        IconButton(onClick = { viewModel.removeQueueItem(context, idx) }) {
                          Icon(Icons.Filled.Close, contentDescription = "Hapus item", modifier = Modifier.size(14.dp))
                        }
                      }
                    }
                  }
                }
              }
            }

            uiState.maskData?.let { mask ->
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                MonoTagChip(label = mask.usedEngineLabel, color = AccentCyan)
                MonoTagChip(label = "${mask.width}x${mask.height}", color = AccentAmber)
              }
            }

            if (uiState.isProcessing) {
              if (uiState.progressTotal > 1) {
                LinearProgressIndicator(
                  progress = { uiState.progressCurrent.toFloat() / uiState.progressTotal.toFloat() },
                  modifier = Modifier.fillMaxWidth(),
                )
                Text(
                  text = "Memproses batch ${uiState.progressCurrent} / ${uiState.progressTotal}...",
                  style = MaterialTheme.typography.labelMedium,
                  color = AccentCyan,
                )
              } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
              }
            }
          }
        }
      }

      if (uiState.sourceBitmap != null) {
        item {
          Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = uiState.sourceName,
                  style = MaterialTheme.typography.titleSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                  onClick = { viewModel.toggleOriginalPreview(!uiState.showOriginalPreview) },
                ) {
                  Icon(Icons.Filled.Compare, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text(if (uiState.showOriginalPreview) "Lihat Hasil" else "Lihat Asli")
                }
              }

              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .aspectRatio(1f)
                  .clip(RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
              ) {
                when (previewBackdrop) {
                  PreviewBackdropStyle.CHECKERBOARD -> {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                      val cell = 24f
                      val cols = (size.width / cell).toInt() + 1
                      val rows = (size.height / cell).toInt() + 1
                      for (r in 0 until rows) {
                        for (c in 0 until cols) {
                          val isLight = (r + c) % 2 == 0
                          drawRect(
                            color = if (isLight) Color(0xFFDADDE2) else Color(0xFF9EA4AE),
                            topLeft = Offset(c * cell, r * cell),
                            size = Size(cell, cell),
                          )
                        }
                      }
                    }
                  }
                  PreviewBackdropStyle.BLACK -> Box(Modifier.fillMaxSize().background(Color.Black))
                  PreviewBackdropStyle.WHITE -> Box(Modifier.fillMaxSize().background(Color.White))
                  PreviewBackdropStyle.GREEN -> Box(Modifier.fillMaxSize().background(Color(0xFF00B140)))
                }

                val shownBmp = if (uiState.showOriginalPreview) uiState.sourceBitmap else uiState.previewBitmap
                shownBmp?.let { bmp ->
                  Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Pratinjau hapus latar belakang",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                      .fillMaxSize()
                      .testTag("nobg_preview_image"),
                  )
                }
              }

              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                PreviewBackdropStyle.entries.forEach { bg ->
                  FilterChip(
                    selected = previewBackdrop == bg,
                    onClick = { previewBackdrop = bg },
                    label = { Text(bg.label) },
                  )
                }
              }
            }
          }
        }
      }

      if (uiState.queue.isNotEmpty()) {
        item {
          MonochromeSectionCard(
            title = "Pengaturan Persentase & Simpan (.webp)",
            subtitle = "Berlaku untuk 1 gambar maupun Batch -> /Galeri/Pictures/NoBG/<nama_asli>.webp",
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text(
                text = "Tingkat Sensitivitas Potong: ${uiState.thresholdPercent}%",
                style = MaterialTheme.typography.labelLarge,
              )
              Text(
                text = "Lebih rendah = objek lebih utuh • Lebih tinggi = latar dihapus lebih agresif",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Slider(
                value = uiState.thresholdPercent.toFloat(),
                onValueChange = { viewModel.updateThresholdPercent(it.toInt()) },
                valueRange = 5f..95f,
                modifier = Modifier.testTag("nobg_threshold_slider"),
              )

              Text(
                text = "Kehalusan Tepi (Feather): ${uiState.featherPercent}%",
                style = MaterialTheme.typography.labelLarge,
              )
              Slider(
                value = uiState.featherPercent.toFloat(),
                onValueChange = { viewModel.updateFeatherPercent(it.toInt()) },
                valueRange = 0f..100f,
                modifier = Modifier.testTag("nobg_feather_slider"),
              )

              Text(
                text = "Kualitas WebP: ${uiState.webpQuality}%",
                style = MaterialTheme.typography.labelLarge,
              )
              Slider(
                value = uiState.webpQuality.toFloat(),
                onValueChange = { viewModel.updateWebpQuality(it.toInt()) },
                valueRange = 20f..100f,
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedButton(
                  onClick = { viewModel.saveToNoBgGallery(context) },
                  enabled = uiState.previewBitmap != null && !uiState.isProcessing,
                  modifier = Modifier
                    .weight(1f)
                    .testTag("nobg_save_webp_btn"),
                ) {
                  Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Simpan 1 Terpilih")
                }
                Button(
                  onClick = { viewModel.processAllBatchToNoBgGallery(context) },
                  enabled = uiState.queue.isNotEmpty() && !uiState.isProcessing,
                  modifier = Modifier
                    .weight(1f)
                    .testTag("nobg_batch_save_btn"),
                ) {
                  Icon(Icons.Filled.Collections, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Proses Batch (${uiState.queue.size})")
                }
              }
            }
          }
        }
      }

      if (uiState.batchResults.isNotEmpty()) {
        item {
          Text(
            text = "Hasil Tersimpan (.webp di /Galeri/Pictures/NoBG)",
            style = MaterialTheme.typography.titleMedium,
          )
        }
        itemsIndexed(uiState.batchResults, key = { idx, item -> "bgr_${idx}_${item.saved.displayName}" }) { _, res ->
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.55f)),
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
                  text = "${res.engineLabel} • ${FormattingUtils.formatBytes(res.saved.byteCount.toLong())}",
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
              MonoTagChip(label = "WEBP", color = AccentEmerald)
            }
          }
        }
      }
    }
  }
}
