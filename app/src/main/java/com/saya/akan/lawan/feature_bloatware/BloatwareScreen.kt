package com.saya.akan.lawan.feature_bloatware

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.platform.LocalContext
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
fun BloatwareScreen(
  viewModel: BloatwareViewModel,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  var pendingConfirmTargets by remember { mutableStateOf<List<InstalledAppItem>?>(null) }

  LaunchedEffect(state.statusMessage) {
    val msg = state.statusMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatusMessage()
    }
  }

  val nonRootUninstallLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult()
  ) {
    viewModel.onNonRootPromptCompleted()
  }

  LaunchedEffect(state.activeNonRootPromptPkg) {
    val target = state.activeNonRootPromptPkg ?: return@LaunchedEffect
    val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${target.packageName}"))
    nonRootUninstallLauncher.launch(intent)
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = Color.Transparent,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    bottomBar = {
      if (state.selectedPackages.isNotEmpty()) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "${state.selectedPackages.size} APK dipilih",
              style = MaterialTheme.typography.titleSmall,
              modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { viewModel.clearSelection() }) {
              Text("Batal")
            }
            Spacer(Modifier.width(6.dp))
            Button(
              onClick = {
                pendingConfirmTargets = state.allApps.filter { it.packageName in state.selectedPackages }
              },
              colors = ButtonDefaults.buttonColors(
                containerColor = if (state.mode == UninstallMode.ROOT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
              ),
              modifier = Modifier.testTag("bloat_batch_uninstall_btn"),
            ) {
              Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(if (state.mode == UninstallMode.ROOT) "Hapus Total (Root)" else "Copot (Non-Root)")
            }
          }
        }
      }
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(horizontal = 12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
      contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
    ) {
      // Mode Selector Header (Non-Root vs Root)
      item {
        MonochromeSectionCard(
          title = "Uninstaller APK Bloatware (2 Mode)",
          subtitle = "Pilih Mode Non-Root (data tetap terjaga) atau Mode Root (hapus total APK, data & folder)",
          icon = Icons.Filled.AdminPanelSettings,
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
              UninstallMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                  selected = state.mode == mode,
                  onClick = { viewModel.setUninstallMode(mode) },
                  shape = SegmentedButtonDefaults.itemShape(index, UninstallMode.entries.size),
                  modifier = Modifier.testTag("mode_btn_${mode.name}"),
                ) {
                  Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
              }
            }

            Surface(
              color = if (state.mode == UninstallMode.ROOT) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
              else AccentCyan.copy(alpha = 0.12f),
              border = BorderStroke(
                1.dp,
                if (state.mode == UninstallMode.ROOT) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                else AccentCyan.copy(alpha = 0.4f),
              ),
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = if (state.mode == UninstallMode.ROOT) Icons.Filled.Warning else Icons.Filled.Shield,
                  contentDescription = null,
                  tint = if (state.mode == UninstallMode.ROOT) MaterialTheme.colorScheme.error else AccentCyan,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(state.mode.summary, style = MaterialTheme.typography.bodySmall)
                  if (state.mode == UninstallMode.ROOT) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                      text = if (state.hasRootAvailable) "Root aktif (uid=0 terverifikasi)" else "Status su: tidak ditemukan / belum diizinkan",
                      style = MaterialTheme.typography.labelSmall,
                      color = if (state.hasRootAvailable) AccentEmerald else MaterialTheme.colorScheme.error,
                    )
                  }
                }
              }
            }

            // Filter chips + Search
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              AppPackageFilter.entries.forEach { filter ->
                FilterChip(
                  selected = state.filter == filter,
                  onClick = { viewModel.setFilter(filter) },
                  label = { Text(filter.label) },
                  modifier = Modifier.testTag("filter_chip_${filter.name}"),
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                placeholder = { Text("Cari nama aplikasi atau package...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                  .weight(1f)
                  .testTag("bloat_search_input"),
              )
              IconButton(
                onClick = { viewModel.refreshInstalledApps() },
                modifier = Modifier.testTag("bloat_refresh_btn"),
              ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Muat ulang daftar APK")
              }
            }
          }
        }
      }

      if (state.isLoading || state.isProcessing) {
        item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
      }

      if (state.operationLogs.isNotEmpty()) {
        item {
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
              Text("Log Eksekusi Terakhir", style = MaterialTheme.typography.labelMedium, color = AccentCyan)
              state.operationLogs.takeLast(4).forEach { log ->
                Text(
                  text = log,
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }

      item {
        Text(
          text = "Menampilkan ${state.displayedApps.size} paket (${state.mode.label})",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
      }

      items(state.displayedApps, key = { it.packageName }) { app ->
        val isSelected = app.packageName in state.selectedPackages
        Surface(
          onClick = { viewModel.togglePackageSelection(app.packageName) },
          color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
          else MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(
            1.dp,
            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
          ),
          shape = MaterialTheme.shapes.small,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("bloat_item_${app.packageName}"),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Checkbox(
                checked = isSelected,
                onCheckedChange = { viewModel.togglePackageSelection(app.packageName) },
              )
              Icon(
                imageVector = Icons.Filled.Android,
                contentDescription = null,
                tint = if (app.isLikelyBloatware) AccentAmber else AccentCyan,
                modifier = Modifier.size(24.dp),
              )
              Spacer(Modifier.width(8.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = app.appName,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "${app.packageName} • v${app.versionName} • ${FormattingUtils.formatBytes(app.apkSizeBytes)}",
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (app.isLikelyBloatware && app.bloatwareReason != null) {
                MonoTagChip(label = app.bloatwareReason, color = AccentAmber)
              } else if (app.isSystemApp) {
                MonoTagChip(label = "Sistem")
              } else {
                MonoTagChip(label = "Pengguna", color = AccentEmerald)
              }

              Spacer(Modifier.weight(1f))

              if (state.mode == UninstallMode.NON_ROOT && !app.isRemovableWithoutRoot) {
                OutlinedButton(
                  onClick = {
                    val infoIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                      data = Uri.parse("package:${app.packageName}")
                    }
                    context.startActivity(infoIntent)
                  },
                  modifier = Modifier.heightIn(min = 48.dp),
                ) {
                  Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Nonaktifkan")
                }
              }

              Button(
                onClick = { pendingConfirmTargets = listOf(app) },
                colors = ButtonDefaults.buttonColors(
                  containerColor = if (state.mode == UninstallMode.ROOT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (state.mode == UninstallMode.ROOT) "Hapus Root" else "Copot")
              }
            }
          }
        }
      }
    }
  }

  pendingConfirmTargets?.let { targets ->
    AlertDialog(
      onDismissRequest = { pendingConfirmTargets = null },
      title = {
        Text(
          if (state.mode == UninstallMode.ROOT) "Hapus Total ${targets.size} APK (Mode Root)?"
          else "Copot ${targets.size} APK (Mode Non-Root)?"
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            if (state.mode == UninstallMode.ROOT) {
              "APK akan dicopot dan seluruh data (/data/data, Android/data, Android/obb) akan dihapus permanen untuk:"
            } else {
              "APK akan dicopot lewat sistem Android dengan menjaga data & folder di storage tetap utuh untuk:"
            }
          )
          HorizontalDivider()
          targets.take(5).forEach {
            Text("• ${it.appName} (${it.packageName})", style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily))
          }
          if (targets.size > 5) {
            Text("... dan ${targets.size - 5} paket lainnya", style = MaterialTheme.typography.labelSmall)
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val execTargets = targets
            pendingConfirmTargets = null
            viewModel.startUninstall(execTargets)
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = if (state.mode == UninstallMode.ROOT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
          ),
        ) {
          Text(if (state.mode == UninstallMode.ROOT) "Hapus Permanen" else "Copot APK")
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingConfirmTargets = null }) { Text("Batal") }
      },
    )
  }
}
