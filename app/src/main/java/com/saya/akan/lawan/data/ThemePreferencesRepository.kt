package com.saya.akan.lawan.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.saya.akan.lawan.ui.theme.CustomThemeConfig
import com.saya.akan.lawan.ui.theme.MonochromeThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.themeDataStore by preferencesDataStore(name = "mk_theme_prefs")

class ThemePreferencesRepository(private val context: Context) {
  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val WALLPAPER_URI = stringPreferencesKey("wallpaper_uri")
    val WALLPAPER_DIM = floatPreferencesKey("wallpaper_dim")
    val SURFACE_OPACITY = floatPreferencesKey("surface_opacity")
    val EDITOR_FONT_SIZE = intPreferencesKey("editor_font_size")
    val AUTO_INDENT = booleanPreferencesKey("auto_indent")
    val SHOW_HIDDEN_FILES = booleanPreferencesKey("show_hidden_files")
    val HOMEPAGE_PATH = stringPreferencesKey("homepage_path")
    val LEFT_HOMEPAGE_PATH = stringPreferencesKey("left_homepage_path")
    val RIGHT_HOMEPAGE_PATH = stringPreferencesKey("right_homepage_path")
  }

  val themeConfig: Flow<CustomThemeConfig> = context.themeDataStore.data.map { prefs ->
    val modeName = prefs[Keys.THEME_MODE] ?: MonochromeThemeMode.NOIR_OLED.name
    val mode = runCatching { MonochromeThemeMode.valueOf(modeName) }
      .getOrDefault(MonochromeThemeMode.NOIR_OLED)
    val legacyHome = prefs[Keys.HOMEPAGE_PATH]
    CustomThemeConfig(
      mode = mode,
      wallpaperUri = prefs[Keys.WALLPAPER_URI],
      wallpaperDim = prefs[Keys.WALLPAPER_DIM] ?: 0.68f,
      surfaceOpacity = prefs[Keys.SURFACE_OPACITY] ?: 0.88f,
      editorFontSizeSp = prefs[Keys.EDITOR_FONT_SIZE] ?: 13,
      autoIndent = prefs[Keys.AUTO_INDENT] ?: true,
      showHiddenFiles = prefs[Keys.SHOW_HIDDEN_FILES] ?: false,
      homepagePath = legacyHome,
      leftHomepagePath = prefs[Keys.LEFT_HOMEPAGE_PATH] ?: legacyHome,
      rightHomepagePath = prefs[Keys.RIGHT_HOMEPAGE_PATH] ?: legacyHome,
    )
  }

  suspend fun setThemeMode(mode: MonochromeThemeMode) {
    context.themeDataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setWallpaperUri(uri: String?) {
    context.themeDataStore.edit { prefs ->
      if (uri.isNullOrBlank()) prefs.remove(Keys.WALLPAPER_URI)
      else prefs[Keys.WALLPAPER_URI] = uri
    }
  }

  suspend fun setWallpaperDim(dim: Float) {
    context.themeDataStore.edit { it[Keys.WALLPAPER_DIM] = dim.coerceIn(0.15f, 0.92f) }
  }

  suspend fun setSurfaceOpacity(opacity: Float) {
    context.themeDataStore.edit { it[Keys.SURFACE_OPACITY] = opacity.coerceIn(0.45f, 0.98f) }
  }

  suspend fun setEditorFontSize(sizeSp: Int) {
    context.themeDataStore.edit { it[Keys.EDITOR_FONT_SIZE] = sizeSp.coerceIn(10, 24) }
  }

  suspend fun setAutoIndent(enabled: Boolean) {
    context.themeDataStore.edit { it[Keys.AUTO_INDENT] = enabled }
  }

  suspend fun setShowHiddenFiles(show: Boolean) {
    context.themeDataStore.edit { it[Keys.SHOW_HIDDEN_FILES] = show }
  }

  suspend fun setHomepagePath(path: String?) {
    context.themeDataStore.edit { prefs ->
      if (path.isNullOrBlank()) {
        prefs.remove(Keys.HOMEPAGE_PATH)
        prefs.remove(Keys.LEFT_HOMEPAGE_PATH)
        prefs.remove(Keys.RIGHT_HOMEPAGE_PATH)
      } else {
        prefs[Keys.HOMEPAGE_PATH] = path
        prefs[Keys.LEFT_HOMEPAGE_PATH] = path
        prefs[Keys.RIGHT_HOMEPAGE_PATH] = path
      }
    }
  }

  suspend fun setLeftHomepagePath(path: String?) {
    context.themeDataStore.edit { prefs ->
      prefs.remove(Keys.HOMEPAGE_PATH)
      if (path.isNullOrBlank()) prefs.remove(Keys.LEFT_HOMEPAGE_PATH)
      else prefs[Keys.LEFT_HOMEPAGE_PATH] = path
    }
  }

  suspend fun setRightHomepagePath(path: String?) {
    context.themeDataStore.edit { prefs ->
      prefs.remove(Keys.HOMEPAGE_PATH)
      if (path.isNullOrBlank()) prefs.remove(Keys.RIGHT_HOMEPAGE_PATH)
      else prefs[Keys.RIGHT_HOMEPAGE_PATH] = path
    }
  }
}
