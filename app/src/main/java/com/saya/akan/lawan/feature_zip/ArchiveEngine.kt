package com.saya.akan.lawan.feature_zip

import com.saya.akan.lawan.domain.ApkEntryInfo
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ArchiveIntegrityReport(
  val totalEntries: Int,
  val passedEntries: Int,
  val failedEntries: List<String>,
  val isIntact: Boolean,
)

object ArchiveEngine {

  fun listEntries(archiveFile: File): List<ApkEntryInfo> {
    val name = archiveFile.name.lowercase()
    return when {
      name.endsWith(".tar.gz") || name.endsWith(".tgz") -> {
        GZIPInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { readTarEntries(it) }
      }
      name.endsWith(".tar") -> {
        BufferedInputStream(FileInputStream(archiveFile)).use { readTarEntries(it) }
      }
      name.endsWith(".gz") -> {
        listOf(
          ApkEntryInfo(
            path = archiveFile.name.removeSuffix(".gz"),
            compressedSize = archiveFile.length(),
            uncompressedSize = archiveFile.length(),
            crc32 = 0L,
            method = 8,
            isDirectory = false,
            lastModified = archiveFile.lastModified(),
          )
        )
      }
      else -> {
        ZipFile(archiveFile).use { zip ->
          val list = mutableListOf<ApkEntryInfo>()
          val en = zip.entries()
          while (en.hasMoreElements()) {
            val e = en.nextElement()
            list.add(
              ApkEntryInfo(
                path = e.name,
                compressedSize = e.compressedSize.coerceAtLeast(0L),
                uncompressedSize = e.size.coerceAtLeast(0L),
                crc32 = e.crc,
                method = e.method,
                isDirectory = e.isDirectory,
                lastModified = e.time,
              )
            )
          }
          list.sortedWith(compareBy<ApkEntryInfo> { !it.isDirectory }.thenBy { it.path })
        }
      }
    }
  }

  fun readEntryBytes(archiveFile: File, entryPath: String): ByteArray {
    val name = archiveFile.name.lowercase()
    return when {
      name.endsWith(".tar.gz") || name.endsWith(".tgz") -> {
        GZIPInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { readTarEntryBytes(it, entryPath) }
      }
      name.endsWith(".tar") -> {
        BufferedInputStream(FileInputStream(archiveFile)).use { readTarEntryBytes(it, entryPath) }
      }
      name.endsWith(".gz") -> {
        GZIPInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { it.readBytes() }
      }
      else -> {
        ZipFile(archiveFile).use { zip ->
          val entry = zip.getEntry(entryPath) ?: throw IllegalArgumentException("Entry not found: $entryPath")
          zip.getInputStream(entry).use { it.readBytes() }
        }
      }
    }
  }

  fun extractSelected(
    archiveFile: File,
    entryPathsOrFolderPrefixes: List<String>,
    destDir: File,
  ): Int {
    if (!destDir.exists()) destDir.mkdirs()
    val destCanonical = destDir.canonicalPath + File.separator
    var extracted = 0

    ZipFile(archiveFile).use { zip ->
      val en = zip.entries()
      while (en.hasMoreElements()) {
        val entry = en.nextElement()
        val matches = entryPathsOrFolderPrefixes.isEmpty() || entryPathsOrFolderPrefixes.any { prefix ->
          entry.name == prefix || entry.name.startsWith(prefix.trimEnd('/') + "/")
        }
        if (!matches) continue

        val outFile = File(destDir, entry.name)
        // Zip Slip guard
        require(outFile.canonicalPath.startsWith(destCanonical) || outFile.canonicalPath == destDir.canonicalPath) {
          "Blocked unsafe Zip Slip path: ${entry.name}"
        }

        if (entry.isDirectory) {
          outFile.mkdirs()
        } else {
          outFile.parentFile?.mkdirs()
          zip.getInputStream(entry).use { input ->
            FileOutputStream(outFile).use { output -> input.copyTo(output) }
          }
          extracted++
        }
      }
    }
    return extracted
  }

  fun createZipArchive(sourceFiles: List<File>, outputZip: File) {
    outputZip.parentFile?.mkdirs()
    val tmp = File(outputZip.parentFile, "${outputZip.name}.tmp")
    ZipOutputStream(FileOutputStream(tmp)).use { zos ->
      for (file in sourceFiles) {
        addFileRecursive(file, file.name, zos)
      }
    }
    if (outputZip.exists()) outputZip.delete()
    tmp.renameTo(outputZip)
  }

  fun addFilesToZip(archiveFile: File, newEntries: Map<String, ByteArray>) {
    val tmp = File(archiveFile.parentFile, "${archiveFile.name}.tmp")
    ZipFile(archiveFile).use { existingZip ->
      ZipOutputStream(FileOutputStream(tmp)).use { zos ->
        val en = existingZip.entries()
        while (en.hasMoreElements()) {
          val e = en.nextElement()
          if (newEntries.containsKey(e.name)) continue
          val copyEntry = ZipEntry(e.name)
          zos.putNextEntry(copyEntry)
          if (!e.isDirectory) {
            existingZip.getInputStream(e).use { it.copyTo(zos) }
          }
          zos.closeEntry()
        }
        for ((path, bytes) in newEntries) {
          val ze = ZipEntry(path)
          zos.putNextEntry(ze)
          zos.write(bytes)
          zos.closeEntry()
        }
      }
    }
    archiveFile.delete()
    tmp.renameTo(archiveFile)
  }

  fun deleteEntriesFromZip(archiveFile: File, pathsToDelete: Set<String>) {
    val tmp = File(archiveFile.parentFile, "${archiveFile.name}.tmp")
    ZipFile(archiveFile).use { existingZip ->
      ZipOutputStream(FileOutputStream(tmp)).use { zos ->
        val en = existingZip.entries()
        while (en.hasMoreElements()) {
          val e = en.nextElement()
          val shouldSkip = pathsToDelete.any { target ->
            e.name == target || e.name.startsWith(target.trimEnd('/') + "/")
          }
          if (shouldSkip) continue
          zos.putNextEntry(ZipEntry(e.name))
          if (!e.isDirectory) {
            existingZip.getInputStream(e).use { it.copyTo(zos) }
          }
          zos.closeEntry()
        }
      }
    }
    archiveFile.delete()
    tmp.renameTo(archiveFile)
  }

  fun testIntegrity(archiveFile: File): ArchiveIntegrityReport {
    var total = 0
    var passed = 0
    val failed = mutableListOf<String>()
    ZipFile(archiveFile).use { zip ->
      val en = zip.entries()
      val buf = ByteArray(8192)
      while (en.hasMoreElements()) {
        val entry = en.nextElement()
        if (entry.isDirectory) continue
        total++
        runCatching {
          val crc = CRC32()
          zip.getInputStream(entry).use { input ->
            while (true) {
              val read = input.read(buf)
              if (read <= 0) break
              crc.update(buf, 0, read)
            }
          }
          if (entry.crc != -1L && crc.value != entry.crc) {
            failed.add("${entry.name} (CRC mismatch)")
          } else {
            passed++
          }
        }.onFailure {
          failed.add("${entry.name} (${it.message ?: "corrupt"})")
        }
      }
    }
    return ArchiveIntegrityReport(
      totalEntries = total,
      passedEntries = passed,
      failedEntries = failed,
      isIntact = failed.isEmpty(),
    )
  }

  private fun addFileRecursive(file: File, entryName: String, zos: ZipOutputStream) {
    if (file.isDirectory) {
      val dirEntry = entryName.trimEnd('/') + "/"
      zos.putNextEntry(ZipEntry(dirEntry))
      zos.closeEntry()
      file.listFiles()?.forEach { child ->
        addFileRecursive(child, "$dirEntry${child.name}", zos)
      }
    } else {
      zos.putNextEntry(ZipEntry(entryName))
      file.inputStream().use { it.copyTo(zos) }
      zos.closeEntry()
    }
  }

  private fun readTarEntries(stream: InputStream): List<ApkEntryInfo> {
    val entries = mutableListOf<ApkEntryInfo>()
    val header = ByteArray(512)
    while (true) {
      val read = readFullyOrEof(stream, header)
      if (read < 512 || header.all { it == 0.toByte() }) break
      val name = String(header, 0, 100, StandardCharsets.UTF_8).substringBefore('\u0000')
      val sizeOctal = String(header, 124, 12, StandardCharsets.US_ASCII).trim('\u0000', ' ')
      val size = sizeOctal.toLongOrNull(8) ?: 0L
      val typeFlag = header[156].toInt().toChar()
      val isDir = typeFlag == '5' || name.endsWith("/")
      if (name.isNotBlank()) {
        entries.add(ApkEntryInfo(name, size, size, 0L, 0, isDir, 0L))
      }
      val paddedSize = ((size + 511L) / 512L) * 512L
      skipBytes(stream, paddedSize)
    }
    return entries
  }

  private fun readTarEntryBytes(stream: InputStream, targetPath: String): ByteArray {
    val header = ByteArray(512)
    while (true) {
      val read = readFullyOrEof(stream, header)
      if (read < 512 || header.all { it == 0.toByte() }) break
      val name = String(header, 0, 100, StandardCharsets.UTF_8).substringBefore('\u0000')
      val sizeOctal = String(header, 124, 12, StandardCharsets.US_ASCII).trim('\u0000', ' ')
      val size = sizeOctal.toLongOrNull(8) ?: 0L
      val paddedSize = ((size + 511L) / 512L) * 512L
      if (name == targetPath) {
        val out = ByteArray(size.toInt())
        readFullyOrEof(stream, out)
        return out
      }
      skipBytes(stream, paddedSize)
    }
    throw IllegalArgumentException("Entry $targetPath not found in TAR")
  }

  private fun readFullyOrEof(stream: InputStream, buf: ByteArray): Int {
    var total = 0
    while (total < buf.size) {
      val n = stream.read(buf, total, buf.size - total)
      if (n <= 0) break
      total += n
    }
    return total
  }

  private fun skipBytes(stream: InputStream, count: Long) {
    var remaining = count
    val buf = ByteArray(4096)
    while (remaining > 0) {
      val n = stream.read(buf, 0, minOf(remaining, buf.size.toLong()).toInt())
      if (n <= 0) break
      remaining -= n
    }
  }
}
