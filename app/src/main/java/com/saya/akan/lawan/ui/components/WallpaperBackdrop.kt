package com.saya.akan.lawan.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.saya.akan.lawan.ui.theme.LocalCustomThemeConfig
import java.io.File

@Composable
fun WallpaperBackdrop(
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val config = LocalCustomThemeConfig.current
  val isDark = config.mode.isDark
  val baseFallbackColor = if (isDark) Color(0xFF000000) else Color(0xFFF7F8FA)

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(baseFallbackColor)
  ) {
    val wallpaper = config.wallpaperUri
    if (!wallpaper.isNullOrBlank()) {
      val model: Any = if (wallpaper.startsWith("/")) File(wallpaper) else Uri.parse(wallpaper)
      AsyncImage(
        model = model,
        contentDescription = "Custom workspace wallpaper",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      val scrimColor = if (isDark) Color.Black else Color.White
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(scrimColor.copy(alpha = config.wallpaperDim.coerceIn(0.15f, 0.92f)))
      )
    } else {
      // Subtle architectural monochrome gradient sheen
      val topColor = if (isDark) Color(0xFF0D1016) else Color(0xFFFFFFFF)
      val bottomColor = if (isDark) Color(0xFF000000) else Color(0xFFECEFF4)
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
      )
    }

    content()
  }
}
