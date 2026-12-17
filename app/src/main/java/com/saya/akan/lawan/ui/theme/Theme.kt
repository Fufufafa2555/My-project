package com.saya.akan.lawan.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class MonochromeThemeMode(val label: String, val isDark: Boolean) {
  NOIR_OLED("OLED Pure Black", true),
  DARK_SLATE("Monochrome Charcoal", true),
  PAPER_LIGHT("Paper White", false),
  HIGH_CONTRAST_BW("Stark Black & White", true),
}

data class CustomThemeConfig(
  val mode: MonochromeThemeMode = MonochromeThemeMode.NOIR_OLED,
  val wallpaperUri: String? = null,
  val wallpaperDim: Float = 0.68f,
  val surfaceOpacity: Float = 0.88f,
  val editorFontSizeSp: Int = 13,
  val autoIndent: Boolean = true,
  val showHiddenFiles: Boolean = false,
  val homepagePath: String? = null,
  val leftHomepagePath: String? = null,
  val rightHomepagePath: String? = null,
)

val LocalCustomThemeConfig = staticCompositionLocalOf { CustomThemeConfig() }

private val NoirColorScheme = darkColorScheme(
  primary = NoirTextPrimary,
  onPrimary = NoirBlack,
  primaryContainer = NoirSurfaceHigh,
  onPrimaryContainer = NoirTextPrimary,
  secondary = Color(0xFFD1D5DB),
  onSecondary = NoirBlack,
  secondaryContainer = NoirSurfaceElevated,
  onSecondaryContainer = NoirTextPrimary,
  tertiary = AccentCyan,
  onTertiary = NoirBlack,
  background = NoirBlack,
  onBackground = NoirTextPrimary,
  surface = NoirSurface,
  onSurface = NoirTextPrimary,
  surfaceVariant = NoirSurfaceElevated,
  onSurfaceVariant = NoirTextSecondary,
  surfaceContainerLowest = NoirBlack,
  surfaceContainerLow = NoirSurface,
  surfaceContainer = NoirSurfaceElevated,
  surfaceContainerHigh = NoirSurfaceHigh,
  outline = NoirOutline,
  outlineVariant = Color(0xFF1F242D),
  error = AccentRose,
  onError = NoirBlack,
)

private val DarkSlateColorScheme = darkColorScheme(
  primary = NoirTextPrimary,
  onPrimary = SlateBackground,
  primaryContainer = SlateSurfaceHigh,
  onPrimaryContainer = NoirTextPrimary,
  secondary = Color(0xFFCBD5E1),
  onSecondary = SlateBackground,
  secondaryContainer = SlateSurface,
  onSecondaryContainer = NoirTextPrimary,
  tertiary = AccentCyan,
  onTertiary = SlateBackground,
  background = SlateBackground,
  onBackground = NoirTextPrimary,
  surface = SlateSurface,
  onSurface = NoirTextPrimary,
  surfaceVariant = SlateSurfaceHigh,
  onSurfaceVariant = NoirTextSecondary,
  surfaceContainerLowest = SlateBackground,
  surfaceContainerLow = SlateSurface,
  surfaceContainer = SlateSurface,
  surfaceContainerHigh = SlateSurfaceHigh,
  outline = SlateOutline,
  outlineVariant = Color(0xFF282E3B),
  error = AccentRose,
  onError = SlateBackground,
)

private val PaperLightColorScheme = lightColorScheme(
  primary = PaperInkPrimary,
  onPrimary = PaperWhite,
  primaryContainer = PaperSurfaceElevated,
  onPrimaryContainer = PaperInkPrimary,
  secondary = Color(0xFF374151),
  onSecondary = PaperWhite,
  secondaryContainer = PaperBackground,
  onSecondaryContainer = PaperInkPrimary,
  tertiary = Color(0xFF0284C7),
  onTertiary = PaperWhite,
  background = PaperBackground,
  onBackground = PaperInkPrimary,
  surface = PaperWhite,
  onSurface = PaperInkPrimary,
  surfaceVariant = PaperSurfaceElevated,
  onSurfaceVariant = PaperInkSecondary,
  surfaceContainerLowest = PaperWhite,
  surfaceContainerLow = PaperBackground,
  surfaceContainer = PaperSurfaceElevated,
  surfaceContainerHigh = Color(0xFFE2E6EC),
  outline = PaperOutline,
  outlineVariant = Color(0xFFE5E7EB),
  error = Color(0xFFDC2626),
  onError = PaperWhite,
)

private val StarkBWColorScheme = darkColorScheme(
  primary = Color.White,
  onPrimary = Color.Black,
  primaryContainer = Color(0xFF181818),
  onPrimaryContainer = Color.White,
  secondary = Color.White,
  onSecondary = Color.Black,
  secondaryContainer = Color(0xFF121212),
  onSecondaryContainer = Color.White,
  tertiary = Color.White,
  onTertiary = Color.Black,
  background = Color.Black,
  onBackground = Color.White,
  surface = Color.Black,
  onSurface = Color.White,
  surfaceVariant = Color(0xFF121212),
  onSurfaceVariant = Color(0xFFE5E5E5),
  surfaceContainerLowest = Color.Black,
  surfaceContainerLow = Color(0xFF0A0A0A),
  surfaceContainer = Color(0xFF121212),
  surfaceContainerHigh = Color(0xFF1C1C1C),
  outline = Color.White,
  outlineVariant = Color(0xFF525252),
  error = Color(0xFFFF6B6B),
  onError = Color.Black,
)

val MkShapes = Shapes(
  extraSmall = RoundedCornerShape(4.dp),
  small = RoundedCornerShape(8.dp),
  medium = RoundedCornerShape(12.dp),
  large = RoundedCornerShape(16.dp),
  extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun MKManagerTheme(
  themeConfig: CustomThemeConfig = CustomThemeConfig(),
  content: @Composable () -> Unit,
) {
  val baseScheme: ColorScheme = when (themeConfig.mode) {
    MonochromeThemeMode.NOIR_OLED -> NoirColorScheme
    MonochromeThemeMode.DARK_SLATE -> DarkSlateColorScheme
    MonochromeThemeMode.PAPER_LIGHT -> PaperLightColorScheme
    MonochromeThemeMode.HIGH_CONTRAST_BW -> StarkBWColorScheme
  }

  // Adjust surface translucency subtly when a custom wallpaper is active so the image shines through cleanly
  val adjustedScheme = if (!themeConfig.wallpaperUri.isNullOrBlank()) {
    val alpha = themeConfig.surfaceOpacity.coerceIn(0.45f, 0.98f)
    baseScheme.copy(
      background = Color.Transparent,
      surface = baseScheme.surface.copy(alpha = alpha),
      surfaceContainerLow = baseScheme.surfaceContainerLow.copy(alpha = alpha),
      surfaceContainer = baseScheme.surfaceContainer.copy(alpha = alpha),
      surfaceContainerHigh = baseScheme.surfaceContainerHigh.copy(alpha = (alpha + 0.06f).coerceAtMost(0.98f)),
    )
  } else {
    baseScheme
  }

  CompositionLocalProvider(LocalCustomThemeConfig provides themeConfig) {
    MaterialTheme(
      colorScheme = adjustedScheme,
      typography = MkTypography,
      shapes = MkShapes,
      content = content,
    )
  }
}
