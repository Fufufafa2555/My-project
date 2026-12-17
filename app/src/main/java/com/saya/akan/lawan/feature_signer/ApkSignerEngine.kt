package com.saya.akan.lawan.feature_signer

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class SigningCredentials(
  val privateKey: PrivateKey,
  val certificate: X509Certificate,
  val label: String,
)

object ApkSignerEngine {

  fun loadKeystoreCredentials(
    keystoreFile: File,
    storePassword: String,
    alias: String,
    keyPassword: String,
  ): SigningCredentials {
    val typesToTry = listOf("PKCS12", "BKS", "JKS")
    var lastError: Throwable? = null
    for (type in typesToTry) {
      val attempt = runCatching {
        val ks = KeyStore.getInstance(type)
        FileInputStream(keystoreFile).use { ks.load(it, storePassword.toCharArray()) }
        val resolvedAlias = if (alias.isNotBlank()) alias else ks.aliases().toList().firstOrNull()
          ?: error("No key alias found in keystore")
        val key = ks.getKey(resolvedAlias, keyPassword.toCharArray()) as? PrivateKey
          ?: error("Alias '$resolvedAlias' does not contain a private key")
        val cert = ks.getCertificate(resolvedAlias) as? X509Certificate
          ?: error("Alias '$resolvedAlias' does not contain an X.509 certificate")
        SigningCredentials(key, cert, "$type:$resolvedAlias")
      }
      if (attempt.isSuccess) return attempt.getOrThrow()
      lastError = attempt.exceptionOrNull()
    }
    throw IllegalArgumentException(
      "Gagal memuat keystore (${lastError?.message ?: "format/password tidak cocok"}). Gunakan PKCS#12 (.p12/.pfx) atau BKS."
    )
  }

  /**
   * Generates a real self-signed RSA-2048 X.509 v3 certificate & saves it as a local PKCS#12 keystore.
   */
  fun generateLocalTestKeystore(
    outputP12: File,
    commonName: String = "MK Manager Local Key",
    password: String = "mkmanager",
  ): SigningCredentials {
    val kpg = KeyPairGenerator.getInstance("RSA")
    kpg.initialize(2048, SecureRandom())
    val keyPair = kpg.generateKeyPair()

    val now = System.currentTimeMillis()
    val notBefore = Date(now - 86_400_000L)
    val notAfter = Date(now + 3650L * 86_400_000L)
    val serial = BigInteger(64, SecureRandom()).abs().max(BigInteger.ONE)

    val tbsCert = buildTbsCertificate(
      serial = serial,
      cn = commonName,
      notBefore = notBefore,
      notAfter = notAfter,
      publicKeySpki = keyPair.public.encoded,
    )
    val sig = Signature.getInstance("SHA256withRSA").apply {
      initSign(keyPair.private)
      update(tbsCert)
    }.sign()

    val fullCertDer = derSequence(
      tbsCert,
      sha256WithRsaAlgId(),
      derBitString(sig),
    )

    val cf = CertificateFactory.getInstance("X.509")
    val x509 = cf.generateCertificate(fullCertDer.inputStream()) as X509Certificate

    outputP12.parentFile?.mkdirs()
    val ks = KeyStore.getInstance("PKCS12")
    ks.load(null, null)
    ks.setKeyEntry("mk_key", keyPair.private, password.toCharArray(), arrayOf(x509))
    FileOutputStream(outputP12).use { ks.store(it, password.toCharArray()) }

    return SigningCredentials(keyPair.private, x509, "PKCS12:mk_key")
  }

  /**
   * Signs an APK using JAR/APK v1 signing (META-INF/MANIFEST.MF, CERT.SF, CERT.RSA PKCS#7 SignedData).
   */
  fun signApkV1(
    inputApk: File,
    outputSignedApk: File,
    credentials: SigningCredentials,
  ) {
    require(inputApk.exists()) { "Input APK not found: ${inputApk.name}" }
    outputSignedApk.parentFile?.mkdirs()

    val manifestSb = StringBuilder()
    manifestSb.append("Manifest-Version: 1.0\r\n")
    manifestSb.append("Created-By: MK Manager APK Signer\r\n\r\n")

    val sfEntriesSb = StringBuilder()
    val tmpOut = File(outputSignedApk.parentFile, "${outputSignedApk.name}.tmp")

    ZipFile(inputApk).use { zip ->
      ZipOutputStream(FileOutputStream(tmpOut)).use { zos ->
        val entries = zip.entries().toList().sortedBy { it.name }
        for (entry in entries) {
          if (entry.isDirectory) continue
          if (entry.name.startsWith("META-INF/", ignoreCase = true) &&
            (entry.name.endsWith(".SF", true) || entry.name.endsWith(".RSA", true) ||
              entry.name.endsWith(".DSA", true) || entry.name.endsWith(".EC", true) ||
              entry.name.equals("META-INF/MANIFEST.MF", true))
          ) {
            continue
          }

          val bytes = zip.getInputStream(entry).use { it.readBytes() }
          val sha256B64 = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(bytes),
            Base64.NO_WRAP,
          )

          val entryBlock = "Name: ${entry.name}\r\nSHA-256-Digest: $sha256B64\r\n\r\n"
          manifestSb.append(entryBlock)

          val entryBlockDigest = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(entryBlock.toByteArray(StandardCharsets.UTF_8)),
            Base64.NO_WRAP,
          )
          sfEntriesSb.append("Name: ${entry.name}\r\nSHA-256-Digest: $entryBlockDigest\r\n\r\n")

          val outEntry = ZipEntry(entry.name)
          if (entry.name == "resources.arsc" || entry.method == ZipEntry.STORED) {
            outEntry.method = ZipEntry.STORED
            outEntry.size = bytes.size.toLong()
            outEntry.compressedSize = bytes.size.toLong()
            outEntry.crc = java.util.zip.CRC32().apply { update(bytes) }.value
          }
          zos.putNextEntry(outEntry)
          zos.write(bytes)
          zos.closeEntry()
        }

        val manifestBytes = manifestSb.toString().toByteArray(StandardCharsets.UTF_8)
        val manifestSha256 = Base64.encodeToString(
          MessageDigest.getInstance("SHA-256").digest(manifestBytes),
          Base64.NO_WRAP,
        )

        val sfHeader = "Signature-Version: 1.0\r\nCreated-By: MK Manager APK Signer\r\nSHA-256-Digest-Manifest: $manifestSha256\r\n\r\n"
        val sfBytes = (sfHeader + sfEntriesSb.toString()).toByteArray(StandardCharsets.UTF_8)
        val certRsaBytes = buildPkcs7SignedData(sfBytes, credentials.privateKey, credentials.certificate)

        zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
        zos.write(manifestBytes)
        zos.closeEntry()

        zos.putNextEntry(ZipEntry("META-INF/CERT.SF"))
        zos.write(sfBytes)
        zos.closeEntry()

        zos.putNextEntry(ZipEntry("META-INF/CERT.RSA"))
        zos.write(certRsaBytes)
        zos.closeEntry()
      }
    }

    if (outputSignedApk.exists()) outputSignedApk.delete()
    tmpOut.renameTo(outputSignedApk)
  }

  // --- Pure ASN.1 DER X.509 & PKCS#7 CMS SignedData Builders ---

  private fun buildPkcs7SignedData(
    contentBytes: ByteArray,
    privateKey: PrivateKey,
    cert: X509Certificate,
  ): ByteArray {
    val signatureBytes = Signature.getInstance("SHA256withRSA").apply {
      initSign(privateKey)
      update(contentBytes)
    }.sign()

    val sha256AlgId = derSequence(derOid(intArrayOf(2, 16, 840, 1, 101, 3, 4, 2, 1)), derNull())
    val rsaAlgId = derSequence(derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 1)), derNull())

    val signerInfo = derSequence(
      derInteger(BigInteger.ONE), // version
      derSequence(cert.issuerX500Principal.encoded, derInteger(cert.serialNumber)), // IssuerAndSerialNumber
      sha256AlgId,
      rsaAlgId,
      derOctetString(signatureBytes),
    )

    val signedData = derSequence(
      derInteger(BigInteger.ONE), // version
      derSet(sha256AlgId), // digestAlgorithms
      derSequence(derOid(intArrayOf(1, 2, 840, 113549, 1, 7, 1))), // ContentInfo(data) detached
      derContextTag(0, cert.encoded), // certificates [0] IMPLICIT
      derSet(signerInfo), // signerInfos
    )

    return derSequence(
      derOid(intArrayOf(1, 2, 840, 113549, 1, 7, 2)), // signedData OID
      derContextTag(0, signedData),
    )
  }

  private fun buildTbsCertificate(
    serial: BigInteger,
    cn: String,
    notBefore: Date,
    notAfter: Date,
    publicKeySpki: ByteArray,
  ): ByteArray {
    val cnName = derSequence(
      derSet(
        derSequence(
          derOid(intArrayOf(2, 5, 4, 3)), // commonName
          derUtf8String(cn),
        )
      )
    )
    val validity = derSequence(derUtcTime(notBefore), derUtcTime(notAfter))
    return derSequence(
      derContextTag(0, derInteger(BigInteger.valueOf(2))), // v3 = 2
      derInteger(serial),
      sha256WithRsaAlgId(),
      cnName,
      validity,
      cnName,
      publicKeySpki,
    )
  }

  private fun sha256WithRsaAlgId(): ByteArray =
    derSequence(derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)), derNull())

  private fun derSequence(vararg items: ByteArray): ByteArray = wrapTag(0x30, concat(*items))
  private fun derSet(vararg items: ByteArray): ByteArray = wrapTag(0x31, concat(*items))
  private fun derContextTag(tagNum: Int, inner: ByteArray): ByteArray = wrapTag(0xA0 or tagNum, inner)
  private fun derOctetString(data: ByteArray): ByteArray = wrapTag(0x04, data)
  private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)
  private fun derUtf8String(s: String): ByteArray = wrapTag(0x0C, s.toByteArray(StandardCharsets.UTF_8))
  private fun derBitString(data: ByteArray): ByteArray = wrapTag(0x03, byteArrayOf(0x00) + data)
  private fun derInteger(value: BigInteger): ByteArray = wrapTag(0x02, value.toByteArray())

  private fun derUtcTime(date: Date): ByteArray {
    val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
      timeZone = TimeZone.getTimeZone("UTC")
    }
    return wrapTag(0x17, fmt.format(date).toByteArray(StandardCharsets.US_ASCII))
  }

  private fun derOid(arcs: IntArray): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(arcs[0] * 40 + arcs[1])
    for (i in 2 until arcs.size) {
      var v = arcs[i]
      val stack = mutableListOf<Int>()
      stack.add(v and 0x7F)
      v = v ushr 7
      while (v > 0) {
        stack.add((v and 0x7F) or 0x80)
        v = v ushr 7
      }
      for (j in stack.lastIndex downTo 0) out.write(stack[j])
    }
    return wrapTag(0x06, out.toByteArray())
  }

  private fun wrapTag(tag: Int, content: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(tag)
    val len = content.size
    when {
      len < 0x80 -> out.write(len)
      len <= 0xFF -> {
        out.write(0x81)
        out.write(len)
      }
      len <= 0xFFFF -> {
        out.write(0x82)
        out.write((len ushr 8) and 0xFF)
        out.write(len and 0xFF)
      }
      else -> {
        out.write(0x83)
        out.write((len ushr 16) and 0xFF)
        out.write((len ushr 8) and 0xFF)
        out.write(len and 0xFF)
      }
    }
    out.write(content)
    return out.toByteArray()
  }

  private fun concat(vararg chunks: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    for (c in chunks) out.write(c)
    return out.toByteArray()
  }
}
