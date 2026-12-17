package com.saya.akan.lawan.feature_optimizer

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.core.SampleWorkspaceSeeder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class JunkCategory(
  val label: String,
  val description: String,
  val defaultSelected: Boolean,
) {
  APP_CACHE("Cache Aplikasi & Render", "Cache internal/eksternal sementara aman dibersihkan", true),
  THUMBNAIL_CACHE("Cache Thumbnail Media", "Berkas pratinjau gambar & video (.thumbnails)", true),
  TEMP_AND_LOGS("File Log & Temp Sisa", "Sisa file .tmp, .log, .bak, .exo, .part", true),
  EMPTY_FOLDERS("Folder Kosong", "Direktori kosong yatim tanpa isi", true),
  APK_LEFTOVERS("Installer APK di Download", "File .apk sisa pemasangan di folder Download (opsional)", false),
}

data class JunkFileItem(
  val path: String,
  val name: String,
  val sizeBytes: Long,
  val category: JunkCategory,
  val isDirectory: Boolean = false,
)

data class RamOptimizationReport(
  val beforeAvailableBytes: Long,
  val afterAvailableBytes: Long,
  val ramFreedBytes: Long,
  val trimmedProcessesCount: Int,
  val trimmedPackagesSample: List<String>,
  val kernelCacheDropped: Boolean,
  val timestampMillis: Long = System.currentTimeMillis(),
)

data class OptimizerUiState(
  val profile: DeviceHardwareProfile? = null,
  val isScanningStorage: Boolean = false,
  val isOptimizingRam: Boolean = false,
  val isCleaningStorage: Boolean = false,
  val useRootBoostIfAvailable: Boolean = true,
  val junkItems: List<JunkFileItem> = emptyList(),
  val selectedCategories: Set<JunkCategory> = JunkCategory.entries.filter { it.defaultSelected }.toSet(),
  val lastRamReport: RamOptimizationReport? = null,
  val lastCleanedBytes: Long = 0L,
  val lastCleanedCount: Int = 0,
  val statusMessage: String? = null,
) {
  val totalJunkBytes: Long
    get() = junkItems.sumOf { it.sizeBytes }

  val selectedJunkBytes: Long
    get() = junkItems.filter { it.category in selectedCategories }.sumOf { it.sizeBytes }
}

class OptimizerViewModel(private val context: Context) : ViewModel() {
  private val _uiState = MutableStateFlow(OptimizerUiState())
  val uiState: StateFlow<OptimizerUiState> = _uiState.asStateFlow()

  private val protectedSystemDirNames = setOf(
    "android", "dcim", "download", "downloads", "pictures", "movies",
    "music", "documents", "alarms", "notifications", "ringtones", "podcasts",
  )

  init {
    refreshHardwareAndScan()
  }

  fun refreshHardwareAndScan() {
    viewModelScope.launch {
      val prof = withContext(Dispatchers.IO) { DeviceHardwareProfiler.inspect(context) }
      _uiState.update { it.copy(profile = prof) }
      scanJunkStorage()
    }
  }

  fun toggleCategory(category: JunkCategory) {
    _uiState.update { state ->
      val next = state.selectedCategories.toMutableSet()
      if (!next.add(category)) next.remove(category)
      state.copy(selectedCategories = next)
    }
  }

  fun setRootBoostEnabled(enabled: Boolean) {
    _uiState.update { it.copy(useRootBoostIfAvailable = enabled) }
  }

  fun optimizeRamNow() {
    if (_uiState.value.isOptimizingRam) return
    viewModelScope.launch {
      _uiState.update { it.copy(isOptimizingRam = true) }
      val report = withContext(Dispatchers.IO) {
        val beforeProf = DeviceHardwareProfiler.inspect(context)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val pm = context.packageManager
        val myPkg = context.packageName
        val killedPkgs = mutableSetOf<String>()

        // 1. Kill safe background processes reported by ActivityManager
        runCatching {
          am?.runningAppProcesses.orEmpty().forEach { proc ->
            proc.pkgList?.forEach { pkg ->
              if (pkg != myPkg && !isCriticalOsPackage(pkg)) {
                runCatching {
                  am?.killBackgroundProcesses(pkg)
                  killedPkgs.add(pkg)
                }
              }
            }
          }
        }

        // 2. Trim cached third-party app processes
        runCatching {
          val apps = pm.getInstalledApplications(0)
          for (app in apps) {
            val isSys = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!isSys && app.packageName != myPkg && app.packageName !in killedPkgs) {
              runCatching {
                am?.killBackgroundProcesses(app.packageName)
                killedPkgs.add(app.packageName)
              }
            }
          }
        }

        // 3. Reclaim Dalvik/ART managed buffers
        runCatching {
          System.runFinalization()
          Runtime.getRuntime().gc()
        }

        // 4. Optional Kernel PageCache/Slab release if user enabled Root Boost & su works
        var droppedKernel = false
        if (_uiState.value.useRootBoostIfAvailable && DeviceHardwareProfiler.verifyLiveRootUidZero()) {
          droppedKernel = runCatching {
            val p = ProcessBuilder("su", "-c", "sync && echo 3 > /proc/sys/vm/drop_caches").start()
            p.waitFor() == 0
          }.getOrDefault(false)
        }

        val afterProf = DeviceHardwareProfiler.inspect(context)
        val freed = (afterProf.availableRamBytes - beforeProf.availableRamBytes).coerceAtLeast(0L)
        RamOptimizationReport(
          beforeAvailableBytes = beforeProf.availableRamBytes,
          afterAvailableBytes = afterProf.availableRamBytes,
          ramFreedBytes = freed,
          trimmedProcessesCount = killedPkgs.size,
          trimmedPackagesSample = killedPkgs.take(8).toList(),
          kernelCacheDropped = droppedKernel,
        )
      }

      val refreshedProfile = withContext(Dispatchers.IO) { DeviceHardwareProfiler.inspect(context) }
      _uiState.update {
        it.copy(
          profile = refreshedProfile,
          isOptimizingRam = false,
          lastRamReport = report,
          statusMessage = "RAM dioptimalkan: ${report.trimmedProcessesCount} proses latar dibersihkan" +
            if (report.ramFreedBytes > 0L) " (+${FormattingUtils.formatBytes(report.ramFreedBytes)} tersedia)" else "",
        )
      }
    }
  }

  fun scanJunkStorage() {
    if (_uiState.value.isScanningStorage) return
    viewModelScope.launch {
      _uiState.update { it.copy(isScanningStorage = true) }
      val found = withContext(Dispatchers.IO) {
        performRealJunkScan()
      }
      val prof = withContext(Dispatchers.IO) { DeviceHardwareProfiler.inspect(context) }
      _uiState.update {
        it.copy(
          profile = prof,
          isScanningStorage = false,
          junkItems = found,
        )
      }
    }
  }

  fun cleanSelectedJunk() {
    if (_uiState.value.isCleaningStorage) return
    val selectedCats = _uiState.value.selectedCategories
    val targets = _uiState.value.junkItems.filter { it.category in selectedCats }
    if (targets.isEmpty()) {
      setStatus("Pilih kategori sampah atau pindai ulang terlebih dahulu")
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(isCleaningStorage = true) }
      var freed = 0L
      var deletedCount = 0
      withContext(Dispatchers.IO) {
        for (item in targets) {
          val file = File(item.path)
          val ok = runCatching {
            if (!file.exists()) {
              false
            } else if (file.isDirectory) {
              file.deleteRecursively() && !file.exists()
            } else {
              file.delete() && !file.exists()
            }
          }.getOrDefault(false)
          if (ok) {
            freed += item.sizeBytes
            deletedCount++
          }
        }
      }
      val remaining = withContext(Dispatchers.IO) { performRealJunkScan() }
      val prof = withContext(Dispatchers.IO) { DeviceHardwareProfiler.inspect(context) }
      _uiState.update {
        it.copy(
          profile = prof,
          isCleaningStorage = false,
          junkItems = remaining,
          lastCleanedBytes = freed,
          lastCleanedCount = deletedCount,
          statusMessage = "Membersihkan $deletedCount item (${FormattingUtils.formatBytes(freed)} dibebaskan)",
        )
      }
    }
  }

  fun clearStatusMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }

  private fun setStatus(msg: String) {
    _uiState.update { it.copy(statusMessage = msg) }
  }

  private fun performRealJunkScan(): List<JunkFileItem> {
    val found = mutableListOf<JunkFileItem>()
    val seenPaths = mutableSetOf<String>()

    fun addItem(file: File, cat: JunkCategory, overrideSize: Long? = null) {
      val path = file.absolutePath
      if (!seenPaths.add(path)) return
      val sz = overrideSize ?: if (file.isDirectory) computeDirSize(file) else file.length()
      found.add(
        JunkFileItem(
          path = path,
          name = file.name.ifBlank { path },
          sizeBytes = sz.coerceAtLeast(0L),
          category = cat,
          isDirectory = file.isDirectory,
        )
      )
    }

    // 1. App Cache (internal & external cache, saf_bridge, thumbnails cache, etc.)
    listOfNotNull(
      context.cacheDir,
      context.externalCacheDir,
      File(SampleWorkspaceSeeder.getWorkspaceRoot(context), "temp"),
    ).filter { it.exists() && it.canRead() }.forEach { rootCache ->
      rootCache.listFiles()?.forEach { child ->
        val nameLower = child.name.lowercase()
        // Keep active database lock/journal files untouched
        if (!nameLower.endsWith(".db") && !nameLower.contains("webview")) {
          addItem(child, JunkCategory.APP_CACHE)
        }
      }
    }

    val storageBases = buildList {
      File("/storage/emulated/0").takeIf { it.exists() && it.canRead() }?.let { add(it) }
      runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        ?.takeIf { it.exists() && it.canRead() }
        ?.let { ext -> if (none { it.absolutePath == ext.absolutePath }) add(ext) }
      SampleWorkspaceSeeder.getWorkspaceRoot(context)
        .takeIf { it.exists() && it.canRead() }
        ?.let { ws -> if (none { it.absolutePath == ws.absolutePath }) add(ws) }
    }

    val junkExts = setOf("tmp", "temp", "log", "bak", "exo", "part", "dmp")
    for (base in storageBases) {
      // 2. Thumbnail caches
      listOf("DCIM/.thumbnails", "Pictures/.thumbnails", "Movies/.thumbnails", ".thumbnails").forEach { thumbRel ->
        val thumbDir = File(base, thumbRel)
        if (thumbDir.exists() && thumbDir.isDirectory && thumbDir.canRead()) {
          thumbDir.listFiles()?.forEach { child -> addItem(child, JunkCategory.THUMBNAIL_CACHE) }
        }
      }

      // 3. Residual temp/log files & 4. Safe empty folders (bounded depth = 3 for speed)
      scanDirectoryBounded(base, depth = 0, maxDepth = 3) { file ->
        val nameLower = file.name.lowercase()
        if (file.isDirectory) {
          if (nameLower == "android" || nameLower.startsWith(".")) return@scanDirectoryBounded
          val children = file.listFiles()
          if (children != null && children.isEmpty() && nameLower !in protectedSystemDirNames) {
            addItem(file, JunkCategory.EMPTY_FOLDERS, 0L)
          }
        } else {
          val ext = file.extension.lowercase()
          if (ext in junkExts || nameLower.endsWith("~")) {
            addItem(file, JunkCategory.TEMP_AND_LOGS)
          } else if (ext == "apk" && file.parentFile?.name.equals("Download", ignoreCase = true)) {
            addItem(file, JunkCategory.APK_LEFTOVERS)
          }
        }
      }
    }

    return found.sortedByDescending { it.sizeBytes }.take(300)
  }

  private fun scanDirectoryBounded(
    dir: File,
    depth: Int,
    maxDepth: Int,
    visitor: (File) -> Unit,
  ) {
    if (depth > maxDepth || !dir.exists() || !dir.isDirectory || !dir.canRead()) return
    val files = dir.listFiles() ?: return
    for (child in files) {
      visitor(child)
      if (child.isDirectory && !child.name.equals("Android", ignoreCase = true)) {
        scanDirectoryBounded(child, depth + 1, maxDepth, visitor)
      }
    }
  }

  private fun computeDirSize(dir: File, depth: Int = 0): Long {
    if (depth > 5 || !dir.exists()) return 0L
    if (!dir.isDirectory) return dir.length()
    var sum = 0L
    dir.listFiles()?.forEach { child ->
      sum += if (child.isDirectory) computeDirSize(child, depth + 1) else child.length()
    }
    return sum
  }

  private fun isCriticalOsPackage(pkg: String): Boolean {
    return pkg == "android" ||
      pkg.startsWith("com.android.systemui") ||
      pkg.startsWith("com.android.phone") ||
      pkg.startsWith("com.android.providers.") ||
      pkg.startsWith("com.google.android.gms")
  }
}
