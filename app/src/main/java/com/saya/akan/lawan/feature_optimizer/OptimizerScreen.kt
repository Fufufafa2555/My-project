package com.saya.akan.lawan.feature_optimizer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.ui.components.MonoTagChip
import com.saya.akan.lawan.ui.components.MonochromeSectionCard
import com.saya.akan.lawan.ui.theme.AccentAmber
import com.saya.akan.lawan.ui.theme.AccentCyan
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.MonoFontFamily

@Composable
fun OptimizerScreen(
  viewModel: OptimizerViewModel,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(state.statusMessage) {
    val msg = state.statusMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatusMessage()
    }
  }

  val profile = state.profile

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
      verticalArrangement = Arrangement.spacedBy(12.dp),
      contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
    ) {
      // 1. Hardware & Universal Chipset Profile
      item {
        MonochromeSectionCard(
          title = "Profil Perangkat & Chipset Universal",
          subtitle = "Deteksi otomatis Snapdragon, MediaTek, Exynos, Tensor, Kirin & UNISOC",
          icon = Icons.Filled.PhoneAndroid,
        ) {
          if (profile == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${profile.manufacturer} ${profile.model}",
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                  modifier = Modifier.weight(1f),
                )
                MonoTagChip(label = "Android ${profile.androidVersion}")
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                MonoTagChip(label = profile.socVendor, color = AccentCyan)
                MonoTagChip(label = "${profile.cpuCores} Core • ${profile.primaryAbi}")
              }
              Text(
                text = "SoC/Board: ${profile.socModel} (${profile.boardPlatform})" +
                  if (profile.maxCpuMhz > 0) " • Max ${profile.maxCpuMhz} MHz (Cur ${profile.curCpuMhz} MHz)" else "",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = if (profile.hasRootAccess) "Status Root: Terdeteksi (su tersedia)" else "Status Root: Mode Non-Root Standar",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (profile.hasRootAccess) AccentEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                  onClick = { viewModel.refreshHardwareAndScan() },
                  modifier = Modifier.testTag("optimizer_refresh_btn"),
                ) {
                  Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Segarkan")
                }
              }
            }
          }
        }
      }

      // 2. RAM Optimization Section
      item {
        MonochromeSectionCard(
          title = "Optimasi & Pembersihan RAM",
          subtitle = "Bebaskan memori latar belakang, cache proses & page-cache kernel",
          icon = Icons.Filled.Memory,
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (profile != null) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  "Terpakai: ${FormattingUtils.formatBytes(profile.usedRamBytes)} / ${FormattingUtils.formatBytes(profile.totalRamBytes)}",
                  style = MaterialTheme.typography.bodySmall,
                )
                Text(
                  "${profile.ramUsedPercent}%",
                  style = MaterialTheme.typography.labelLarge,
                  color = if (profile.ramUsedPercent > 82) AccentAmber else AccentCyan,
                )
              }
              LinearProgressIndicator(
                progress = { profile.ramUsedPercent / 100f },
                color = if (profile.ramUsedPercent > 82) AccentAmber else AccentCyan,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().height(6.dp),
              )
              Text(
                "Tersedia: ${FormattingUtils.formatBytes(profile.availableRamBytes)} • Page Cache: ${FormattingUtils.formatBytes(profile.cachedRamBytes)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            if (profile?.hasRootAccess == true) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Mode Root Drop-Caches (vm/drop_caches)", style = MaterialTheme.typography.labelLarge)
                  Text("Bersihkan pagecache kernel tambahan jika su aktif", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                  checked = state.useRootBoostIfAvailable,
                  onCheckedChange = viewModel::setRootBoostEnabled,
                )
              }
            }

            Button(
              onClick = { viewModel.optimizeRamNow() },
              enabled = !state.isOptimizingRam,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("optimize_ram_btn"),
            ) {
              Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text(if (state.isOptimizingRam) "Mengoptimalkan RAM..." else "Optimalkan RAM Sekarang")
            }

            state.lastRamReport?.let { report ->
              Surface(
                color = AccentEmerald.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.35f)),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(10.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Text(
                    "Hasil Optimasi Terakhir: ${report.trimmedProcessesCount} proses dibersihkan" +
                      if (report.kernelCacheDropped) " + Kernel PageCache" else "",
                    style = MaterialTheme.typography.labelLarge,
                    color = AccentEmerald,
                  )
                  Text(
                    "RAM Tersedia: ${FormattingUtils.formatBytes(report.beforeAvailableBytes)} -> ${FormattingUtils.formatBytes(report.afterAvailableBytes)}" +
                      if (report.ramFreedBytes > 0L) " (+${FormattingUtils.formatBytes(report.ramFreedBytes)})" else "",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                  )
                }
              }
            }
          }
        }
      }

      // 3. Storage Junk & Cache Cleaner Section
      item {
        MonochromeSectionCard(
          title = "Pembersih Sampah & Cache Storage",
          subtitle = "Pindai cache aplikasi, thumbnail, file temp/log, dan folder kosong",
          icon = Icons.Filled.Storage,
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (profile != null) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  "Storage Terpakai: ${FormattingUtils.formatBytes(profile.usedStorageBytes)} / ${FormattingUtils.formatBytes(profile.totalStorageBytes)}",
                  style = MaterialTheme.typography.bodySmall,
                )
                Text("${profile.storageUsedPercent}%", style = MaterialTheme.typography.labelLarge, color = AccentCyan)
              }
              LinearProgressIndicator(
                progress = { profile.storageUsedPercent / 100f },
                color = AccentCyan,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().height(6.dp),
              )
            }

            if (state.isScanningStorage) {
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
              Text("Memindai sampah cache storage...", style = MaterialTheme.typography.labelSmall)
            }

            JunkCategory.entries.forEach { cat ->
              val catItems = state.junkItems.filter { it.category == cat }
              val catSize = catItems.sumOf { it.sizeBytes }
              val selected = cat in state.selectedCategories
              Surface(
                onClick = { viewModel.toggleCategory(cat) },
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 48.dp)
                  .testTag("junk_cat_${cat.name}"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Checkbox(
                    checked = selected,
                    onCheckedChange = { viewModel.toggleCategory(cat) },
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(cat.label, style = MaterialTheme.typography.titleSmall)
                    Text(
                      cat.description,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = "${catItems.size} (${FormattingUtils.formatBytes(catSize)})",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = if (catSize > 0L) AccentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilledTonalButton(
                onClick = { viewModel.scanJunkStorage() },
                enabled = !state.isScanningStorage && !state.isCleaningStorage,
                modifier = Modifier.weight(1f).testTag("scan_junk_btn"),
              ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pindai Ulang")
              }
              Button(
                onClick = { viewModel.cleanSelectedJunk() },
                enabled = !state.isCleaningStorage && state.junkItems.any { it.category in state.selectedCategories },
                modifier = Modifier.weight(1.3f).testTag("clean_junk_btn"),
              ) {
                Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Bersihkan (${FormattingUtils.formatBytes(state.selectedJunkBytes)})")
              }
            }

            if (state.lastCleanedCount > 0) {
              Text(
                "Terakhir dibersihkan: ${state.lastCleanedCount} item (${FormattingUtils.formatBytes(state.lastCleanedBytes)})",
                style = MaterialTheme.typography.labelSmall,
                color = AccentEmerald,
              )
            }
          }
        }
      }

      if (state.junkItems.isNotEmpty()) {
        item {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              "Rincian Item Sampah Terdeteksi (${state.junkItems.size})",
              style = MaterialTheme.typography.titleSmall,
            )
          }
        }
        items(state.junkItems.take(60), key = { it.path }) { junk ->
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(junk.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(
                    junk.path,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                Spacer(Modifier.width(8.dp))
                MonoTagChip(label = if (junk.isDirectory) "Folder" else FormattingUtils.formatBytes(junk.sizeBytes))
              }
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
          }
        }
      }
    }
  }
}
