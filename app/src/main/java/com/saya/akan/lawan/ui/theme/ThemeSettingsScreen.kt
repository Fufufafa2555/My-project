package com.saya.akan.lawan.ui.theme

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.saya.akan.lawan.data.ThemePreferencesRepository
import com.saya.akan.lawan.ui.components.MonochromeSectionCard
import com.saya.akan.lawan.ui.theme.AccentEmerald
import com.saya.akan.lawan.ui.theme.MonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun ThemeSettingsScreen(
  themePreferences: ThemePreferencesRepository,
  modifier: Modifier = Modifier,
) {
  val config = LocalCustomThemeConfig.current
  val scope = rememberCoroutineScope()
  val context = LocalContext.current

  val galleryPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri: Uri? ->
    uri?.let {
      runCatching {
        context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      scope.launch { themePreferences.setWallpaperUri(it.toString()) }
    }
  }

  val fileManagerImagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri: Uri? ->
    uri?.let {
      runCatching {
        context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      scope.launch { themePreferences.setWallpaperUri(it.toString()) }
    }
  }

  LazyColumn(
    modifier = modifier.fillMaxSize().padding(horizontal = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
  ) {
    item {
      MonochromeSectionCard(
        title = "Monochrome Black & White Theme",
        subtitle = "Pilih gaya hitam-putih kontras tinggi untuk workspace",
        icon = Icons.Filled.Palette,
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          MonochromeThemeMode.entries.forEach { mode ->
            val selected = config.mode == mode
            Surface(
              onClick = { scope.launch { themePreferences.setThemeMode(mode) } },
              shape = MaterialTheme.shapes.small,
              color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
              border = BorderStroke(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
              ),
              modifier = Modifier.fillMaxWidth().testTag("theme_mode_${mode.name}"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(mode.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (selected) {
                  Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = AccentEmerald, modifier = Modifier.size(18.dp))
                }
              }
            }
          }
        }
      }
    }

    item {
      MonochromeSectionCard(
        title = "Custom Background Image",
        subtitle = "Tambahkan gambar latar lewat Galeri atau File Manager (atau langsung dari tap lama gambar di MK Files)",
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = {
                galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
              },
              modifier = Modifier.weight(1f).testTag("pick_wallpaper_gallery_btn"),
            ) {
              Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Gallery")
            }
            FilledTonalButton(
              onClick = { fileManagerImagePicker.launch(arrayOf("image/*")) },
              modifier = Modifier.weight(1f).testTag("pick_wallpaper_file_btn"),
            ) {
              Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("File Manager")
            }
          }

          if (!config.wallpaperUri.isNullOrBlank()) {
            Text(
              "Active: ${config.wallpaperUri}",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              maxLines = 2,
            )
            OutlinedButton(
              onClick = { scope.launch { themePreferences.setWallpaperUri(null) } },
            ) {
              Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text("Clear Background Image")
            }

            Spacer(Modifier.height(4.dp))
            Text("Background Dim Overlay: ${(config.wallpaperDim * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
            Slider(
              value = config.wallpaperDim,
              onValueChange = { scope.launch { themePreferences.setWallpaperDim(it) } },
              valueRange = 0.15f..0.92f,
            )

            Text("Panel Surface Opacity: ${(config.surfaceOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
            Slider(
              value = config.surfaceOpacity,
              onValueChange = { scope.launch { themePreferences.setSurfaceOpacity(it) } },
              valueRange = 0.45f..0.98f,
            )
          }
        }
      }
    }

    item {
      MonochromeSectionCard(
        title = "Preferensi File Manager",
        subtitle = "Atur file tersembunyi (.*) dan lokasi homepage awal",
        icon = Icons.Filled.Tune,
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Tampilkan File Tersembunyi (.*)", style = MaterialTheme.typography.titleSmall)
              Text(
                "Tampilkan folder dan file diawali titik seperti .nomedia atau .git",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
              checked = config.showHiddenFiles,
              onCheckedChange = { enabled ->
                scope.launch { themePreferences.setShowHiddenFiles(enabled) }
              },
              modifier = Modifier.testTag("pref_show_hidden_switch"),
            )
          }

          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Homepage Panel Kiri", style = MaterialTheme.typography.titleSmall)
            Text(
              text = config.leftHomepagePath?.takeIf { it.isNotBlank() } ?: "/storage/emulated/0",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!config.leftHomepagePath.isNullOrBlank()) {
              OutlinedButton(
                onClick = { scope.launch { themePreferences.setLeftHomepagePath(null) } },
                modifier = Modifier.testTag("pref_reset_left_homepage_btn"),
              ) {
                Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reset Panel Kiri ke /storage/emulated/0")
              }
            }
          }

          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Homepage Panel Kanan", style = MaterialTheme.typography.titleSmall)
            Text(
              text = config.rightHomepagePath?.takeIf { it.isNotBlank() } ?: "/storage/emulated/0",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!config.rightHomepagePath.isNullOrBlank()) {
              OutlinedButton(
                onClick = { scope.launch { themePreferences.setRightHomepagePath(null) } },
                modifier = Modifier.testTag("pref_reset_right_homepage_btn"),
              ) {
                Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reset Panel Kanan ke /storage/emulated/0")
              }
            }
          }
        }
      }
    }

    item {
      MonochromeSectionCard(
        title = "Local Security & Privacy Guarantees",
        subtitle = "KM Manager files (com.saya.akan.lawan)",
        icon = Icons.Filled.Shield,
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("• Seluruh operasi file, ARSC, DEX, ELF, HEX, Build, dan Signer berjalan 100% lokal di perangkat.", style = MaterialTheme.typography.bodySmall)
          Text("• Tidak mengeksekusi APK yang dianalisis dan menjaga kredensial signing tetap di perangkat.", style = MaterialTheme.typography.bodySmall)
          Text("• Mendukung akses langsung internal & eksternal storage via izin penyimpanan klasik Android 10 ke bawah (READ/WRITE_EXTERNAL_STORAGE + Legacy External Storage).", style = MaterialTheme.typography.bodySmall)
        }
      }
    }
  }
}
