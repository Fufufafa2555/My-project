package com.saya.akan.lawan.feature_apkanalyzer

import com.saya.akan.lawan.core.FormattingUtils
import com.saya.akan.lawan.domain.ApkAnalysisResult
import com.saya.akan.lawan.domain.ApkEntryInfo
import com.saya.akan.lawan.domain.ApkSignatureInfo
import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipFile

object ApkAnalyzerEngine {

  fun analyzeApkFile(apkFile: File): ApkAnalysisResult {
    require(apkFile.exists() && apkFile.isFile) { "APK file does not exist" }
    val header = ByteArray(4)
    apkFile.inputStream().use { it.read(header) }
    require(header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()) {
      "Invalid APK/ZIP signature (expected PK header)"
    }

    val entries = mutableListOf<ApkEntryInfo>()
    var manifestBytes: ByteArray? = null
    var hasResourcesArsc = false
    val v1CertEntries = mutableListOf<String>()
    var firstCertBytes: ByteArray? = null

    ZipFile(apkFile).use { zip ->
      val enum = zip.entries()
      while (enum.hasMoreElements()) {
        val entry = enum.nextElement()
        val info = ApkEntryInfo(
          path = entry.name,
          compressedSize = entry.compressedSize.coerceAtLeast(0L),
          uncompressedSize = entry.size.coerceAtLeast(0L),
          crc32 = entry.crc,
          method = entry.method,
          isDirectory = entry.isDirectory,
          lastModified = entry.time,
        )
        entries.add(info)

        if (entry.name == "AndroidManifest.xml") {
          manifestBytes = zip.getInputStream(entry).use { it.readBytes() }
        } else if (entry.name == "resources.arsc") {
          hasResourcesArsc = true
        } else if (entry.name.startsWith("META-INF/") &&
          (entry.name.endsWith(".RSA", true) || entry.name.endsWith(".DSA", true) || entry.name.endsWith(".EC", true))
        ) {
          v1CertEntries.add(entry.name)
          if (firstCertBytes == null) {
            firstCertBytes = zip.getInputStream(entry).use { it.readBytes() }
          }
        }
      }
    }

    var manifestParseError: String? = null
    val manifestInfo = if (manifestBytes != null) {
      runCatching { AxmlParser.parseManifest(manifestBytes!!) }
        .onFailure { manifestParseError = it.message }
        .getOrNull()
    } else {
      manifestParseError = "AndroidManifest.xml not found inside APK"
      null
    }

    val hasV2Block = detectApkSigningBlockV2(apkFile)
    val sigInfo = parseSignatureInfo(v1CertEntries, firstCertBytes, hasV2Block)

    val sortedEntries = entries.sortedBy { it.path }
    return ApkAnalysisResult(
      apkName = apkFile.name,
      apkPathOrUri = apkFile.absolutePath,
      fileSizeBytes = apkFile.length(),
      totalUncompressedBytes = sortedEntries.sumOf { it.uncompressedSize },
      manifestInfo = manifestInfo,
      manifestParseError = manifestParseError,
      entries = sortedEntries,
      dexFiles = sortedEntries.filter { !it.isDirectory && it.path.endsWith(".dex", true) },
      nativeLibs = sortedEntries.filter { !it.isDirectory && it.path.startsWith("lib/") && it.path.endsWith(".so", true) },
      resourceEntries = sortedEntries.filter { !it.isDirectory && it.path.startsWith("res/") },
      signatureInfo = sigInfo,
      hasResourcesArsc = hasResourcesArsc,
    )
  }

  private fun detectApkSigningBlockV2(apkFile: File): Boolean {
    return runCatching {
      RandomAccessFile(apkFile, "r").use { raf ->
        val len = raf.length()
        val scanStart = (len - 65560L).coerceAtLeast(0L)
        raf.seek(scanStart)
        val tail = ByteArray((len - scanStart).toInt())
        raf.readFully(tail)
        val marker = "APK Sig Block 42".toByteArray(StandardCharsets.US_ASCII)
        // Search backwards for magic
        for (i in tail.size - marker.size downTo 0) {
          var match = true
          for (j in marker.indices) {
            if (tail[i + j] != marker[j]) {
              match = false
              break
            }
          }
          if (match) return@use true
        }
        false
      }
    }.getOrDefault(false)
  }

  private fun parseSignatureInfo(
    v1Entries: List<String>,
    certBlockBytes: ByteArray?,
    hasV2OrV3: Boolean,
  ): ApkSignatureInfo? {
    if (v1Entries.isEmpty() && !hasV2OrV3) {
      return ApkSignatureInfo(
        hasV1Signature = false,
        hasV2OrV3SigningBlock = false,
        signerEntries = emptyList(),
        subjectDn = "Unsigned APK",
        issuerDn = "-",
        serialNumberHex = "-",
        sigAlgName = "-",
        validFrom = "-",
        validUntil = "-",
        sha1Fingerprint = "-",
        sha256Fingerprint = "-",
        isSignatureValidNote = "APK belum ditandatangani (Unsigned). Android menolak instalasi APK tanpa tanda tangan.",
      )
    }

    if (certBlockBytes != null) {
      val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
      val certs = runCatching {
        val cf = CertificateFactory.getInstance("X.509")
        cf.generateCertificates(ByteArrayInputStream(certBlockBytes))
      }.getOrNull()

      val x509 = certs?.firstOrNull() as? X509Certificate
      if (x509 != null) {
        val encoded = x509.encoded
        return ApkSignatureInfo(
          hasV1Signature = true,
          hasV2OrV3SigningBlock = hasV2OrV3,
          signerEntries = v1Entries,
          subjectDn = x509.subjectX500Principal.name,
          issuerDn = x509.issuerX500Principal.name,
          serialNumberHex = x509.serialNumber.toString(16).uppercase(),
          sigAlgName = x509.sigAlgName,
          validFrom = dateFmt.format(x509.notBefore),
          validUntil = dateFmt.format(x509.notAfter),
          sha1Fingerprint = FormattingUtils.sha1Hex(encoded),
          sha256Fingerprint = FormattingUtils.sha256ColonHex(encoded),
          isSignatureValidNote = "Sertifikat X.509 ditemukan. Perubahan file apa pun di dalam APK akan membuat tanda tangan ini tidak valid.",
        )
      }
    }

    return ApkSignatureInfo(
      hasV1Signature = v1Entries.isNotEmpty(),
      hasV2OrV3SigningBlock = hasV2OrV3,
      signerEntries = v1Entries,
      subjectDn = if (hasV2OrV3) "APK Signature Scheme v2/v3 Block Detected" else "PKCS#7 Block",
      issuerDn = "-",
      serialNumberHex = "-",
      sigAlgName = if (hasV2OrV3) "APK Sig Block 42" else "-",
      validFrom = "-",
      validUntil = "-",
      sha1Fingerprint = "-",
      sha256Fingerprint = "-",
      isSignatureValidNote = "APK memiliki blok tanda tangan. Re-sign wajib dilakukan setelah modifikasi.",
    )
  }
}
