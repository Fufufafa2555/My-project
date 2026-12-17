package com.saya.akan.lawan.feature_optimizer

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.File

data class DeviceHardwareProfile(
  val manufacturer: String,
  val brand: String,
  val model: String,
  val socVendor: String,
  val socModel: String,
  val boardPlatform: String,
  val cpuCores: Int,
  val maxCpuMhz: Int,
  val curCpuMhz: Int,
  val primaryAbi: String,
  val androidVersion: String,
  val sdkInt: Int,
  val totalRamBytes: Long,
  val availableRamBytes: Long,
  val usedRamBytes: Long,
  val cachedRamBytes: Long,
  val lowMemory: Boolean,
  val totalStorageBytes: Long,
  val availableStorageBytes: Long,
  val usedStorageBytes: Long,
  val hasRootAccess: Boolean,
) {
  val ramUsedPercent: Int
    get() = if (totalRamBytes > 0L) ((usedRamBytes * 100L) / totalRamBytes).toInt().coerceIn(0, 100) else 0

  val storageUsedPercent: Int
    get() = if (totalStorageBytes > 0L) ((usedStorageBytes * 100L) / totalStorageBytes).toInt().coerceIn(0, 100) else 0
}

object DeviceHardwareProfiler {

  fun inspect(context: Context): DeviceHardwareProfile {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    am?.getMemoryInfo(memInfo)

    val procMem = parseProcMemInfo()
    val totalRam = memInfo.totalMem.takeIf { it > 0L } ?: procMem["MemTotal"] ?: 0L
    val availRam = memInfo.availMem.takeIf { it > 0L } ?: procMem["MemAvailable"] ?: procMem["MemFree"] ?: 0L
    val usedRam = (totalRam - availRam).coerceAtLeast(0L)
    val cachedRam = (procMem["Cached"] ?: 0L) + (procMem["Buffers"] ?: 0L)

    val cpuInfo = parseProcCpuInfo()
    val propSocManuf = readSystemProp("ro.soc.manufacturer")
    val propSocModel = readSystemProp("ro.soc.model")
    val propBoardPlat = readSystemProp("ro.board.platform")
    val propChipName = readSystemProp("ro.hardware.chipname").ifBlank { readSystemProp("ro.chipname") }
    val propMtk = readSystemProp("ro.mediatek.platform")
    val propQti = readSystemProp("ro.vendor.qti.soc_name")

    val apiSocManuf = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MANUFACTURER else ""
    val apiSocModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else ""

    val rawSignals = listOf(
      apiSocManuf,
      apiSocModel,
      propSocManuf,
      propSocModel,
      propBoardPlat,
      propChipName,
      propMtk,
      propQti,
      cpuInfo.hardware,
      Build.HARDWARE,
      Build.BOARD,
    ).filter { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }

    val combinedSignal = rawSignals.joinToString(" ").lowercase()
    val detectedVendor = classifyChipsetVendor(combinedSignal, apiSocManuf.ifBlank { propSocManuf })
    val detectedModel = listOf(
      apiSocModel,
      propSocModel,
      propQti,
      propChipName,
      propMtk,
      cpuInfo.hardware,
      propBoardPlat,
      Build.HARDWARE,
    ).firstOrNull { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) } ?: Build.BOARD

    val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val (curMhz, maxMhz) = readCpuFrequencies(cores)

    val storageRoot = File("/storage/emulated/0").takeIf { it.exists() }
      ?: runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
      ?: context.filesDir
    val stat = runCatching { StatFs(storageRoot.absolutePath) }.getOrNull()
    val totalStorage = stat?.totalBytes ?: 0L
    val availStorage = stat?.availableBytes ?: 0L

    return DeviceHardwareProfile(
      manufacturer = Build.MANUFACTURER.ifBlank { "Android" },
      brand = Build.BRAND.ifBlank { Build.MANUFACTURER },
      model = Build.MODEL.ifBlank { Build.DEVICE },
      socVendor = detectedVendor,
      socModel = detectedModel,
      boardPlatform = propBoardPlat.ifBlank { Build.BOARD },
      cpuCores = cores,
      maxCpuMhz = maxMhz,
      curCpuMhz = curMhz,
      primaryAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a",
      androidVersion = Build.VERSION.RELEASE ?: "14",
      sdkInt = Build.VERSION.SDK_INT,
      totalRamBytes = totalRam,
      availableRamBytes = availRam,
      usedRamBytes = usedRam,
      cachedRamBytes = cachedRam,
      lowMemory = memInfo.lowMemory,
      totalStorageBytes = totalStorage,
      availableStorageBytes = availStorage,
      usedStorageBytes = (totalStorage - availStorage).coerceAtLeast(0L),
      hasRootAccess = isSuBinaryAvailable(),
    )
  }

  internal fun classifyChipsetVendor(signalLower: String, explicitVendor: String = ""): String {
    return when {
      signalLower.contains("qualcomm") || signalLower.contains("snapdragon") ||
        signalLower.contains("qcom") || signalLower.contains("lahaina") ||
        signalLower.contains("taro") || signalLower.contains("kalama") ||
        signalLower.contains("pineapple") || Regex("\\b(sm|sdm|msm|apq)\\d+").containsMatchIn(signalLower) ->
        "Qualcomm Snapdragon"
      signalLower.contains("mediatek") || signalLower.contains("dimensity") ||
        signalLower.contains("helio") || Regex("\\bmt\\d{4}").containsMatchIn(signalLower) ->
        "MediaTek Dimensity / Helio"
      signalLower.contains("exynos") || signalLower.contains("s5e") ||
        signalLower.contains("universal") || (signalLower.contains("samsung") && !signalLower.contains("qcom")) ->
        "Samsung Exynos"
      signalLower.contains("tensor") || signalLower.contains("gs101") ||
        signalLower.contains("gs201") || signalLower.contains("zuma") ||
        signalLower.contains("komodo") || signalLower.contains("caiman") ->
        "Google Tensor"
      signalLower.contains("kirin") || signalLower.contains("hisilicon") ||
        Regex("\\bhi\\d{4}").containsMatchIn(signalLower) ->
        "HiSilicon Kirin"
      signalLower.contains("unisoc") || signalLower.contains("sprd") ||
        signalLower.contains("spreadtrum") || Regex("\\b(ums|sc|t)\\d{3,4}").containsMatchIn(signalLower) ->
        "UNISOC / Spreadtrum"
      signalLower.contains("x86") || signalLower.contains("intel") || signalLower.contains("amd") ->
        "x86_64 Architecture"
      explicitVendor.isNotBlank() && !explicitVendor.equals("unknown", true) -> explicitVendor
      else -> "ARM64 Multi-Core SoC"
    }
  }

  fun isSuBinaryAvailable(): Boolean {
    val paths = arrayOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/vendor/bin/su")
    return paths.any { runCatching { File(it).exists() }.getOrDefault(false) }
  }

  fun verifyLiveRootUidZero(): Boolean {
    if (!isSuBinaryAvailable()) return false
    return runCatching {
      val p = ProcessBuilder("su", "-c", "id").start()
      val out = p.inputStream.bufferedReader().use { it.readText() }
      p.waitFor() == 0 && out.contains("uid=0")
    }.getOrDefault(false)
  }

  private fun parseProcMemInfo(): Map<String, Long> {
    val map = mutableMapOf<String, Long>()
    runCatching {
      File("/proc/meminfo").forEachLine { line ->
        val parts = line.split(':', limit = 2)
        if (parts.size == 2) {
          val key = parts[0].trim()
          val numKb = parts[1].trim().substringBefore(' ').toLongOrNull() ?: 0L
          map[key] = numKb * 1024L
        }
      }
    }
    return map
  }

  private data class CpuInfoParsed(val hardware: String)

  private fun parseProcCpuInfo(): CpuInfoParsed {
    var hardware = ""
    runCatching {
      File("/proc/cpuinfo").forEachLine { line ->
        val idx = line.indexOf(':')
        if (idx > 0) {
          val k = line.substring(0, idx).trim()
          val v = line.substring(idx + 1).trim()
          if (hardware.isBlank() && (k.equals("Hardware", true) || k.equals("model name", true) || k.equals("Processor", true))) {
            hardware = v
          }
        }
      }
    }
    return CpuInfoParsed(hardware)
  }

  private fun readCpuFrequencies(cores: Int): Pair<Int, Int> {
    var curMax = 0
    var maxFreq = 0
    for (i in 0 until cores.coerceAtMost(16)) {
      val cur = runCatching {
        File("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq").readText().trim().toInt()
      }.getOrDefault(0)
      val max = runCatching {
        File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toInt()
      }.getOrDefault(0)
      if (cur > curMax) curMax = cur
      if (max > maxFreq) maxFreq = max
    }
    return (curMax / 1000) to (maxFreq / 1000)
  }

  private fun readSystemProp(key: String): String {
    return runCatching {
      val cls = Class.forName("android.os.SystemProperties")
      val getMethod = cls.getMethod("get", String::class.java, String::class.java)
      (getMethod.invoke(null, key, "") as? String).orEmpty()
    }.getOrDefault("")
  }
}
