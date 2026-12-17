package com.saya.akan.lawan.feature_bloatware

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.feature_optimizer.DeviceHardwareProfiler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

enum class UninstallMode(val label: String, val summary: String) {
  NON_ROOT(
    label = "Mode Non-Root",
    summary = "Mencopot APK saja via installer Android — data & folder aplikasi di root storage tetap terjaga.",
  ),
  ROOT(
    label = "Mode Root",
    summary = "Mencopot APK beserta menghapus bersih seluruh data dan foldernya di root storage (/data/data, Android/data, OBB).",
  ),
}

enum class AppPackageFilter(val label: String) {
  BLOATWARE("Bloatware"),
  SYSTEM("Sistem"),
  USER("Pengguna"),
  ALL("Semua"),
}

data class InstalledAppItem(
  val packageName: String,
  val appName: String,
  val versionName: String,
  val apkPath: String,
  val apkSizeBytes: Long,
  val isSystemApp: Boolean,
  val isUpdatedSystemApp: Boolean,
  val isLikelyBloatware: Boolean,
  val bloatwareReason: String?,
  val dataPaths: List<String>,
) {
  val isRemovableWithoutRoot: Boolean
    get() = !isSystemApp || isUpdatedSystemApp
}

data class ShellCommandOutput(
  val exitCode: Int,
  val stdout: String,
  val stderr: String,
)

interface RootCommandRunner {
  fun isRootAvailable(): Boolean
  fun runAsRoot(command: String): ShellCommandOutput
}

class DefaultRootCommandRunner : RootCommandRunner {
  override fun isRootAvailable(): Boolean = DeviceHardwareProfiler.verifyLiveRootUidZero()

  override fun runAsRoot(command: String): ShellCommandOutput {
    return runCatching {
      val proc = ProcessBuilder("su", "-c", command).start()
      val finished = proc.waitFor(15, TimeUnit.SECONDS)
      if (!finished) {
        proc.destroyForcibly()
        ShellCommandOutput(-1, "", "Timeout menjalankan perintah root")
      } else {
        ShellCommandOutput(
          exitCode = proc.exitValue(),
          stdout = proc.inputStream.bufferedReader().use { it.readText() },
          stderr = proc.errorStream.bufferedReader().use { it.readText() },
        )
      }
    }.getOrElse { ex ->
      ShellCommandOutput(-1, "", ex.message ?: "Gagal menjalankan su")
    }
  }
}

data class BloatwareUiState(
  val mode: UninstallMode = UninstallMode.NON_ROOT,
  val filter: AppPackageFilter = AppPackageFilter.BLOATWARE,
  val searchQuery: String = "",
  val allApps: List<InstalledAppItem> = emptyList(),
  val displayedApps: List<InstalledAppItem> = emptyList(),
  val selectedPackages: Set<String> = emptySet(),
  val isLoading: Boolean = false,
  val isProcessing: Boolean = false,
  val hasRootAvailable: Boolean = false,
  val nonRootQueue: List<InstalledAppItem> = emptyList(),
  val activeNonRootPromptPkg: InstalledAppItem? = null,
  val operationLogs: List<String> = emptyList(),
  val statusMessage: String? = null,
)

class BloatwareViewModel(
  private val context: Context,
  private val rootRunner: RootCommandRunner = DefaultRootCommandRunner(),
) : ViewModel() {

  private val _uiState = MutableStateFlow(BloatwareUiState())
  val uiState: StateFlow<BloatwareUiState> = _uiState.asStateFlow()

  init {
    refreshInstalledApps()
  }

  fun refreshInstalledApps() {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true) }
      val (apps, rootReady) = withContext(Dispatchers.IO) {
        val loaded = scanInstalledApps()
        val hasRoot = rootRunner.isRootAvailable()
        loaded to hasRoot
      }
      _uiState.update { state ->
        val filtered = filterAndSearch(apps, state.filter, state.searchQuery)
        val validSelection = state.selectedPackages.intersect(apps.map { it.packageName }.toSet())
        state.copy(
          isLoading = false,
          hasRootAvailable = rootReady,
          allApps = apps,
          displayedApps = filtered,
          selectedPackages = validSelection,
        )
      }
    }
  }

  fun setUninstallMode(mode: UninstallMode) {
    _uiState.update {
      it.copy(
        mode = mode,
        statusMessage = if (mode == UninstallMode.ROOT && !it.hasRootAvailable) {
          "Mode Root dipilih (memerlukan akses Superuser 'su' saat eksekusi)"
        } else {
          mode.label + " aktif"
        },
      )
    }
  }

  fun setFilter(filter: AppPackageFilter) {
    _uiState.update { state ->
      state.copy(
        filter = filter,
        displayedApps = filterAndSearch(state.allApps, filter, state.searchQuery),
      )
    }
  }

  fun updateSearchQuery(query: String) {
    _uiState.update { state ->
      state.copy(
        searchQuery = query,
        displayedApps = filterAndSearch(state.allApps, state.filter, query),
      )
    }
  }

  fun togglePackageSelection(packageName: String) {
    _uiState.update { state ->
      val next = state.selectedPackages.toMutableSet()
      if (!next.add(packageName)) next.remove(packageName)
      state.copy(selectedPackages = next)
    }
  }

  fun clearSelection() {
    _uiState.update { it.copy(selectedPackages = emptySet()) }
  }

  fun startUninstallForSelected() {
    val selected = _uiState.value.allApps.filter { it.packageName in _uiState.value.selectedPackages }
    if (selected.isEmpty()) return
    startUninstall(selected)
  }

  fun startUninstall(targets: List<InstalledAppItem>) {
    if (targets.isEmpty() || _uiState.value.isProcessing) return
    when (_uiState.value.mode) {
      UninstallMode.NON_ROOT -> enqueueNonRootUninstalls(targets)
      UninstallMode.ROOT -> executeRootPurgeUninstalls(targets)
    }
  }

  private fun enqueueNonRootUninstalls(targets: List<InstalledAppItem>) {
    val next = targets.first()
    val rest = targets.drop(1)
    _uiState.update { state ->
      state.copy(
        nonRootQueue = rest,
        activeNonRootPromptPkg = next,
        operationLogs = state.operationLogs + "[Non-Root] Meminta pencopotan ${next.appName} (${next.packageName}) — data tetap terjaga di storage.",
      )
    }
  }

  fun onNonRootPromptCompleted() {
    val finished = _uiState.value.activeNonRootPromptPkg ?: return
    val stillInstalled = isPackageInstalled(finished.packageName)
    val logEntry = if (!stillInstalled) {
      "[Non-Root] Berhasil mencopot '${finished.appName}' (${finished.packageName}). Data folder tetap dijaga utuh."
    } else if (!finished.isRemovableWithoutRoot) {
      "[Non-Root] '${finished.appName}' adalah aplikasi sistem terkunci. Gunakan Info Aplikasi (Nonaktifkan) atau beralih ke Mode Root."
    } else {
      "[Non-Root] Pencopotan '${finished.appName}' dibatalkan atau membutuhkan konfirmasi sistem."
    }

    val remaining = _uiState.value.nonRootQueue
    val next = remaining.firstOrNull()
    val nextRest = if (remaining.isNotEmpty()) remaining.drop(1) else emptyList()

    _uiState.update { state ->
      state.copy(
        activeNonRootPromptPkg = next,
        nonRootQueue = nextRest,
        selectedPackages = state.selectedPackages - finished.packageName,
        operationLogs = (state.operationLogs + logEntry).takeLast(120),
        statusMessage = if (next == null) logEntry else null,
      )
    }

    if (next == null) {
      refreshInstalledApps()
    }
  }

  private fun executeRootPurgeUninstalls(targets: List<InstalledAppItem>) {
    viewModelScope.launch {
      _uiState.update { it.copy(isProcessing = true) }
      val logs = mutableListOf<String>()
      var purgedCount = 0

      val rootOk = withContext(Dispatchers.IO) { rootRunner.isRootAvailable() }
      if (!rootOk) {
        val msg = "[Root] Akses root (su) tidak tersedia atau ditolak Superuser. Gunakan Mode Non-Root untuk mencopot aplikasi biasa."
        _uiState.update {
          it.copy(
            isProcessing = false,
            hasRootAvailable = false,
            operationLogs = (it.operationLogs + msg).takeLast(120),
            statusMessage = msg,
          )
        }
        return@launch
      }

      withContext(Dispatchers.IO) {
        for (app in targets) {
          val pkg = app.packageName
          if (!isValidPackageName(pkg)) {
            logs.add("[Root] Dilewati nama paket tidak valid: $pkg")
            continue
          }

          rootRunner.runAsRoot("am force-stop \"$pkg\"")
          val uninstallOut = rootRunner.runAsRoot("pm uninstall --user 0 \"$pkg\"")
          val fallbackOut = if (uninstallOut.exitCode != 0) {
            rootRunner.runAsRoot("pm uninstall \"$pkg\"")
          } else null
          val disableOut = if (uninstallOut.exitCode != 0 && fallbackOut?.exitCode != 0) {
            rootRunner.runAsRoot("pm disable-user --user 0 \"$pkg\"")
          } else null

          // Purge ALL app data and folders in root storage and shared Android storage
          val pathsToPurge = buildRootDataPurgePaths(pkg, app.apkPath, app.isSystemApp)
          val rmCmd = pathsToPurge.joinToString(" && ") { path -> "rm -rf \"$path\"" }
          val purgeOut = rootRunner.runAsRoot(rmCmd)

          // Also clear readable external Android/data or OBB folders locally if present
          listOf(
            "/storage/emulated/0/Android/data/$pkg",
            "/storage/emulated/0/Android/obb/$pkg",
            "/storage/emulated/0/Android/media/$pkg",
          ).forEach { extPath ->
            runCatching { File(extPath).takeIf { it.exists() }?.deleteRecursively() }
          }

          val apkRemoved = (uninstallOut.exitCode == 0) || (fallbackOut?.exitCode == 0)
          val disabledOk = disableOut?.exitCode == 0
          if (apkRemoved || disabledOk || purgeOut.exitCode == 0) {
            purgedCount++
            val statusWord = when {
              apkRemoved -> "Dihapus total + data"
              disabledOk -> "Dinonaktifkan + data dihapus"
              else -> "Data root dibersihkan"
            }
            logs.add("[Root] $statusWord: ${app.appName} ($pkg) [${pathsToPurge.size} folder root/data dibersihkan]")
          } else {
            val err = uninstallOut.stderr.ifBlank { fallbackOut?.stderr.orEmpty() }.ifBlank { purgeOut.stderr }
            logs.add("[Root] Gagal memproses $pkg: ${err.ifBlank { "Exit code ${uninstallOut.exitCode}" }}")
          }
        }
      }

      _uiState.update {
        it.copy(
          isProcessing = false,
          hasRootAvailable = true,
          selectedPackages = emptySet(),
          operationLogs = (it.operationLogs + logs).takeLast(120),
          statusMessage = "Mode Root selesai: $purgedCount/${targets.size} bloatware & data foldernya dibersihkan.",
        )
      }
      refreshInstalledApps()
    }
  }

  fun clearStatusMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }

  internal fun buildRootDataPurgePaths(pkg: String, apkPath: String, isSystemApp: Boolean): List<String> {
    val extZero = runCatching { Environment.getExternalStorageDirectory()?.absolutePath }.getOrNull()
      ?.takeIf { it.isNotBlank() } ?: "/storage/emulated/0"
    val paths = linkedSetOf(
      "/data/data/$pkg",
      "/data/user/0/$pkg",
      "/data/user_de/0/$pkg",
      "/storage/emulated/0/Android/data/$pkg",
      "/storage/emulated/0/Android/obb/$pkg",
      "/storage/emulated/0/Android/media/$pkg",
      "$extZero/Android/data/$pkg",
      "$extZero/Android/obb/$pkg",
      "$extZero/Android/media/$pkg",
    )
    if (!isSystemApp && apkPath.startsWith("/data/app/")) {
      val apkParent = File(apkPath).parentFile?.absolutePath
      if (!apkParent.isNullOrBlank() && apkParent != "/data/app") {
        paths.add(apkParent)
      }
    }
    return paths.toList()
  }

  private fun isPackageInstalled(pkg: String): Boolean {
    return runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
      } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(pkg, 0)
      }
      true
    }.getOrDefault(false)
  }

  private fun scanInstalledApps(): List<InstalledAppItem> {
    val pm = context.packageManager
    val myPkg = context.packageName
    val packages: List<PackageInfo> = runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
      } else {
        @Suppress("DEPRECATION")
        pm.getInstalledPackages(0)
      }
    }.getOrDefault(emptyList())

    return packages.mapNotNull { info ->
      val appInfo = info.applicationInfo ?: return@mapNotNull null
      val pkg = info.packageName
      if (pkg == myPkg || isCoreProtectedFramework(pkg)) return@mapNotNull null

      val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
      val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
      val label = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(pkg).ifBlank { pkg }
      val apkPath = appInfo.sourceDir ?: ""
      val apkSize = if (apkPath.isNotBlank()) runCatching { File(apkPath).length() }.getOrDefault(0L) else 0L
      val bloatReason = detectBloatwareReason(pkg, isSystem)
      val dataPaths = listOfNotNull(
        appInfo.dataDir,
        "/storage/emulated/0/Android/data/$pkg",
        "/storage/emulated/0/Android/obb/$pkg",
      ).distinct()

      InstalledAppItem(
        packageName = pkg,
        appName = label,
        versionName = info.versionName ?: "1.0",
        apkPath = apkPath,
        apkSizeBytes = apkSize,
        isSystemApp = isSystem,
        isUpdatedSystemApp = isUpdatedSystem,
        isLikelyBloatware = bloatReason != null,
        bloatwareReason = bloatReason,
        dataPaths = dataPaths,
      )
    }.sortedWith(
      compareByDescending<InstalledAppItem> { it.isLikelyBloatware }
        .thenBy { it.appName.lowercase() }
    )
  }

  internal fun detectBloatwareReason(pkg: String, isSystem: Boolean): String? {
    val p = pkg.lowercase()
    return when {
      p.contains("facebook") || p.contains("instagram") || p.contains("tiktok") || p.contains("netflix") && isSystem ->
        "Preload Media/Sosial"
      p.startsWith("com.miui.") || p.startsWith("com.xiaomi.") ->
        if (p.contains("analytics") || p.contains("msa") || p.contains("daemon") || p.contains("joyose") ||
          p.contains("yellowpage") || p.contains("mipicks") || p.contains("glgm") || p.contains("gamecenter")
        ) "MIUI / HyperOS Bloatware" else null
      p.startsWith("com.samsung.") || p.startsWith("com.sec.") ->
        if (p.contains("bixby") || p.contains("arzone") || p.contains("gamehome") || p.contains("scloud") ||
          p.contains("spay") || p.contains("kids") || p.contains("samsungpass") || p.contains("appcloud")
        ) "Samsung OneUI Bloatware" else null
      p.startsWith("com.coloros.") || p.startsWith("com.oppo.") || p.startsWith("com.heytap.") || p.startsWith("com.realme.") ->
        if (p.contains("market") || p.contains("browser") || p.contains("games") || p.contains("music") ||
          p.contains("MCS") || p.contains("lockscreen") || p.contains("globalSearch")
        ) "OPPO / Realme Bloatware" else null
      p.startsWith("com.vivo.") || p.startsWith("com.bbk.") || p.startsWith("com.iqoo.") ->
        if (p.contains("appstore") || p.contains("browser") || p.contains("game") || p.contains("assistant"))
          "Vivo / iQOO Bloatware" else null
      p.startsWith("com.huawei.") || p.startsWith("com.hihonor.") ->
        if (p.contains("appmarket") || p.contains("himovie") || p.contains("gamebox") || p.contains("wallet"))
          "Huawei / Honor Bloatware" else null
      p.contains("telemetry") || p.contains("analytics") || p.contains("adservice") || p.contains("partnerbookmarks") ->
        "Telemetri / Iklan Sistem"
      isSystem && (p.contains("demo") || p.contains("retail") || p.contains("carrier") || p.contains("preinstall")) ->
        "Preinstall Pabrikan / Operator"
      else -> null
    }
  }

  private fun filterAndSearch(
    apps: List<InstalledAppItem>,
    filter: AppPackageFilter,
    query: String,
  ): List<InstalledAppItem> {
    val byCat = when (filter) {
      AppPackageFilter.BLOATWARE -> apps.filter { it.isLikelyBloatware || it.isSystemApp }
      AppPackageFilter.SYSTEM -> apps.filter { it.isSystemApp }
      AppPackageFilter.USER -> apps.filter { !it.isSystemApp }
      AppPackageFilter.ALL -> apps
    }
    val q = query.trim()
    return if (q.isBlank()) byCat else byCat.filter {
      it.appName.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
    }
  }

  private fun isCoreProtectedFramework(pkg: String): Boolean {
    return pkg == "android" ||
      pkg == "com.android.systemui" ||
      pkg == "com.android.settings" ||
      pkg == "com.android.phone" ||
      pkg == "com.android.shell" ||
      pkg == "com.android.providers.settings"
  }

  private fun isValidPackageName(pkg: String): Boolean {
    return Regex("^[a-zA-Z0-9_.]+$").matches(pkg)
  }
}
