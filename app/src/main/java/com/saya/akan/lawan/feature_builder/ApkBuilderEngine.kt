package com.saya.akan.lawan.feature_builder

import com.saya.akan.lawan.domain.BuildLogEntry
import com.saya.akan.lawan.feature_apkanalyzer.AxmlParser
import com.saya.akan.lawan.feature_dex.DexParser
import com.saya.akan.lawan.feature_resources.ArscParser
import com.saya.akan.lawan.feature_signer.ApkSignerEngine
import com.saya.akan.lawan.feature_signer.SigningCredentials
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ApkBuildResult(
  val success: Boolean,
  val outputApk: File?,
  val logs: List<BuildLogEntry>,
  val errorMessage: String? = null,
)

object ApkBuilderEngine {

  fun validateApkStructure(
    sourceApk: File,
    overrideEntries: Map<String, ByteArray>,
  ): List<BuildLogEntry> {
    val logs = mutableListOf<BuildLogEntry>()
    var hasManifest = overrideEntries.containsKey("AndroidManifest.xml")
    var hasDex = overrideEntries.keys.any { it.endsWith(".dex") }
    var arscBytes: ByteArray? = overrideEntries["resources.arsc"]

    ZipFile(sourceApk).use { zip ->
      val en = zip.entries()
      while (en.hasMoreElements()) {
        val e = en.nextElement()
        if (e.name == "AndroidManifest.xml") hasManifest = true
        if (e.name.endsWith(".dex")) hasDex = true
        if (e.name == "resources.arsc" && arscBytes == null) {
          arscBytes = zip.getInputStream(e).use { it.readBytes() }
        }
      }
    }

    if (!hasManifest) {
      logs.add(BuildLogEntry(level = "ERROR", message = "Missing required AndroidManifest.xml"))
    } else {
      val mBytes = overrideEntries["AndroidManifest.xml"] ?: ZipFile(sourceApk).use { z ->
        z.getEntry("AndroidManifest.xml")?.let { z.getInputStream(it).use { s -> s.readBytes() } }
      }
      if (mBytes != null) {
        runCatching { AxmlParser.parseManifest(mBytes) }
          .onSuccess { logs.add(BuildLogEntry(level = "INFO", message = "Manifest valid: ${it.packageName} (${it.versionName})")) }
          .onFailure { logs.add(BuildLogEntry(level = "WARN", message = "Manifest parse note: ${it.message}")) }
      }
    }

    if (!hasDex) {
      logs.add(BuildLogEntry(level = "WARN", message = "No classes*.dex found (resource-only APK)"))
    } else {
      overrideEntries.filterKeys { it.endsWith(".dex") }.forEach { (name, bytes) ->
        runCatching { DexParser.parse(name, bytes) }
          .onSuccess { logs.add(BuildLogEntry(level = "INFO", message = "Patched $name validated (${it.classCount} classes)")) }
          .onFailure { logs.add(BuildLogEntry(level = "ERROR", message = "Invalid $name: ${it.message}")) }
      }
    }

    arscBytes?.let { bytes ->
      runCatching { ArscParser.parse(bytes) }
        .onSuccess { logs.add(BuildLogEntry(level = "INFO", message = "resources.arsc validated (${it.globalStringsCount} strings)")) }
        .onFailure { logs.add(BuildLogEntry(level = "ERROR", message = "Invalid resources.arsc: ${it.message}")) }
    }

    return logs
  }

  fun buildNewApk(
    sourceApk: File,
    workspaceDir: File,
    overrideEntries: Map<String, ByteArray>,
    removedEntries: Set<String> = emptySet(),
    signingCredentials: SigningCredentials? = null,
    outputFileName: String = "${sourceApk.nameWithoutExtension}_mod.apk",
  ): ApkBuildResult {
    val logs = mutableListOf<BuildLogEntry>()
    logs.add(BuildLogEntry(level = "INFO", message = "Starting isolated workspace build from ${sourceApk.name}"))
    logs.add(BuildLogEntry(level = "INFO", message = "Source APK will NOT be modified."))

    if (!sourceApk.exists()) {
      logs.add(BuildLogEntry(level = "ERROR", message = "Source APK not found"))
      return ApkBuildResult(false, null, logs, "Source APK missing")
    }

    val validationLogs = validateApkStructure(sourceApk, overrideEntries)
    logs.addAll(validationLogs)
    val firstError = validationLogs.firstOrNull { it.level == "ERROR" }
    if (firstError != null) {
      return ApkBuildResult(false, null, logs, firstError.message)
    }

    workspaceDir.mkdirs()
    val unsignedApk = File(workspaceDir, "unsigned_${System.currentTimeMillis()}.apk")
    val finalApk = File(workspaceDir, outputFileName)

    return try {
      ZipFile(sourceApk).use { zip ->
        ZipOutputStream(FileOutputStream(unsignedApk)).use { zos ->
          val written = mutableSetOf<String>()
          val en = zip.entries()
          while (en.hasMoreElements()) {
            val e = en.nextElement()
            if (e.isDirectory) continue
            if (e.name in removedEntries) {
              logs.add(BuildLogEntry(level = "INFO", message = "Removed entry: ${e.name}"))
              continue
            }
            // Strip old signatures when modifications exist
            if (overrideEntries.isNotEmpty() && e.name.startsWith("META-INF/", true) &&
              (e.name.endsWith(".SF", true) || e.name.endsWith(".RSA", true) ||
                e.name.endsWith(".DSA", true) || e.name.endsWith(".EC", true) ||
                e.name.equals("META-INF/MANIFEST.MF", true))
            ) {
              continue
            }

            val bytes = overrideEntries[e.name] ?: zip.getInputStream(e).use { it.readBytes() }
            writeApkEntry(zos, e.name, bytes)
            written.add(e.name)
            if (overrideEntries.containsKey(e.name)) {
              logs.add(BuildLogEntry(level = "INFO", message = "Applied override: ${e.name} (${bytes.size} B)"))
            }
          }

          for ((path, bytes) in overrideEntries) {
            if (path !in written) {
              writeApkEntry(zos, path, bytes)
              logs.add(BuildLogEntry(level = "INFO", message = "Added new entry: $path (${bytes.size} B)"))
            }
          }
        }
      }

      if (overrideEntries.isNotEmpty() && signingCredentials == null) {
        logs.add(
          BuildLogEntry(
            level = "WARN",
            message = "Peringatan: Tanda tangan APK asli dihapus karena konten dimodifikasi. APK hasil belum ditandatangani (Unsigned).",
          )
        )
      }

      if (signingCredentials != null) {
        logs.add(BuildLogEntry(level = "INFO", message = "Signing APK (v1 JAR/CMS) using ${signingCredentials.label}..."))
        ApkSignerEngine.signApkV1(unsignedApk, finalApk, signingCredentials)
        unsignedApk.delete()
        logs.add(BuildLogEntry(level = "SUCCESS", message = "Build & Sign succeeded: ${finalApk.name} (${finalApk.length()} B)"))
      } else {
        if (finalApk.exists()) finalApk.delete()
        unsignedApk.renameTo(finalApk)
        logs.add(BuildLogEntry(level = "SUCCESS", message = "Unsigned APK built: ${finalApk.name} (${finalApk.length()} B)"))
      }

      ApkBuildResult(true, finalApk, logs)
    } catch (t: Throwable) {
      logs.add(BuildLogEntry(level = "ERROR", message = "Build failed: ${t.message}"))
      ApkBuildResult(false, null, logs, t.message)
    }
  }

  private fun writeApkEntry(zos: ZipOutputStream, name: String, bytes: ByteArray) {
    val ze = ZipEntry(name)
    // Android 11+ requires resources.arsc to be stored uncompressed
    if (name == "resources.arsc") {
      ze.method = ZipEntry.STORED
      ze.size = bytes.size.toLong()
      ze.compressedSize = bytes.size.toLong()
      ze.crc = CRC32().apply { update(bytes) }.value
    }
    zos.putNextEntry(ze)
    zos.write(bytes)
    zos.closeEntry()
  }
}
