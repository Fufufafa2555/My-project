package com.saya.akan.lawan.core

import android.content.Context
import com.saya.akan.lawan.feature_dex.DexParser
import com.saya.akan.lawan.feature_signer.ApkSignerEngine
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Seeds MK_Workspace with authentic sample code files, a ZIP archive, and a structurally valid
 * sample_demo.apk (with binary AXML AndroidManifest, resources.arsc, classes.dex, ELF64 .so, and v1 signature)
 * so every MK Manager module can be inspected and tested immediately without external permissions.
 */
object SampleWorkspaceSeeder {

  fun getWorkspaceRoot(context: Context): File {
    return File(context.filesDir, "MK_Workspace").apply { mkdirs() }
  }

  fun ensureSeeded(context: Context): File {
    val root = getWorkspaceRoot(context)
    val samplesDir = File(root, "Samples").apply { mkdirs() }
    val projectsDir = File(root, "Projects").apply { mkdirs() }
    File(root, "Backups").mkdirs()

    val ktSample = File(projectsDir, "HelloMK.kt")
    if (!ktSample.exists()) {
      ktSample.writeText(
        """
        package com.mk.sample

        data class BuildInfo(val name: String, val version: Int)

        fun main() {
            val info = BuildInfo("MK Manager Demo", 1)
            println("Initialized: " + info.name)
        }
        """.trimIndent()
      )
    }

    val smaliSample = File(projectsDir, "MainActivity.smali")
    if (!smaliSample.exists()) {
      smaliSample.writeText(
        """
        .class public Lcom/mk/sample/MainActivity;
        .super Ljava/lang/Object;

        .method public constructor <init>()V
            .locals 1
            invoke-direct {p0}, Ljava/lang/Object;-><init>()V
            return-void
        .end method

        .method public getGreeting()Ljava/lang/String;
            .locals 1
            const-string v0, "Hello from MK Manager!"
            return-object v0
        .end method
        """.trimIndent()
      )
    }

    val jsonSample = File(projectsDir, "config.json")
    if (!jsonSample.exists()) {
      jsonSample.writeText(
        """
        {
          "appName": "KM Manager files",
          "package": "com.saya.akan.lawan",
          "monochromeMode": "NOIR_OLED",
          "features": ["file_manager", "code_editor", "media_player", "doc_viewer", "zip", "apk_analyzer", "dex_elf_smali", "arsc", "builder", "hex"]
        }
        """.trimIndent()
      )
    }

    val sampleZip = File(samplesDir, "sample_bundle.zip")
    if (!sampleZip.exists()) {
      ZipOutputStream(FileOutputStream(sampleZip)).use { zos ->
        val readme = "MK Manager Sample Archive\nContains source & config examples.\n".toByteArray()
        zos.putNextEntry(ZipEntry("README.txt"))
        zos.write(readme)
        zos.closeEntry()

        zos.putNextEntry(ZipEntry("scripts/build.py"))
        zos.write("def run():\n    print('MK Build OK')\n".toByteArray())
        zos.closeEntry()
      }
    }

    val sampleApk = File(samplesDir, "sample_demo.apk")
    if (!sampleApk.exists()) {
      runCatching {
        val unsigned = File(samplesDir, ".tmp_unsigned_sample.apk")
        buildMinimalValidApk(unsigned)
        val keystoreFile = File(root, "mk_demo_debug.p12")
        val creds = ApkSignerEngine.generateLocalTestKeystore(keystoreFile, "MK Sample Debug", "mkmanager")
        ApkSignerEngine.signApkV1(unsigned, sampleApk, creds)
        unsigned.delete()
      }
    }

    return root
  }

  fun buildMinimalValidApk(destApk: File) {
    val manifestAxml = buildBinaryManifestAxml()
    val arscBytes = buildMinimalResourcesArsc()
    val dexBytes = buildMinimalValidDex()
    val elf64Bytes = buildMinimalElf64()
    val layoutXml = buildSimpleLayoutAxml()

    ZipOutputStream(FileOutputStream(destApk)).use { zos ->
      zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
      zos.write(manifestAxml)
      zos.closeEntry()

      val arscEntry = ZipEntry("resources.arsc").apply {
        method = ZipEntry.STORED
        size = arscBytes.size.toLong()
        compressedSize = arscBytes.size.toLong()
        crc = CRC32().apply { update(arscBytes) }.value
      }
      zos.putNextEntry(arscEntry)
      zos.write(arscBytes)
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("classes.dex"))
      zos.write(dexBytes)
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("lib/arm64-v8a/libmkdemo.so"))
      zos.write(elf64Bytes)
      zos.closeEntry()

      zos.putNextEntry(ZipEntry("res/layout/activity_main.xml"))
      zos.write(layoutXml)
      zos.closeEntry()

      // Minimal 1x1 PNG icon in mipmap
      val tinyPng = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x02, 0x00, 0x00, 0x00, 0x90.toByte(), 0x77, 0x53, 0xDE.toByte(),
        0x00, 0x00, 0x00, 0x0C, 0x49, 0x44, 0x41, 0x54,
        0x08, 0xD7.toByte(), 0x63, 0xF8.toByte(), 0xCF.toByte(), 0xC0.toByte(), 0x00, 0x00, 0x03, 0x01, 0x01, 0x00,
        0x18, 0xDD.toByte(), 0x8D.toByte(), 0xB0.toByte(),
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        0xAE.toByte(), 0x42, 0x60, 0x82.toByte(),
      )
      zos.putNextEntry(ZipEntry("res/mipmap-xxxhdpi/ic_launcher.png"))
      zos.write(tinyPng)
      zos.closeEntry()
    }
  }

  private fun buildStringPoolChunk(strings: List<String>): ByteArray {
    val dataOut = ByteArrayOutputStream()
    val offsets = IntArray(strings.size)
    for ((idx, s) in strings.withIndex()) {
      offsets[idx] = dataOut.size()
      val utf8 = s.toByteArray(StandardCharsets.UTF_8)
      dataOut.write(s.length and 0x7F)
      dataOut.write(utf8.size and 0x7F)
      dataOut.write(utf8)
      dataOut.write(0)
    }
    while (dataOut.size() % 4 != 0) dataOut.write(0)
    val strData = dataOut.toByteArray()

    val headerSize = 28
    val stringsStart = headerSize + strings.size * 4
    val chunkSize = stringsStart + strData.size
    val chunk = ByteArray(chunkSize)
    BinaryReader.writeShortLE(chunk, 0, 0x0001)
    BinaryReader.writeShortLE(chunk, 2, headerSize)
    BinaryReader.writeIntLE(chunk, 4, chunkSize)
    BinaryReader.writeIntLE(chunk, 8, strings.size)
    BinaryReader.writeIntLE(chunk, 12, 0) // styleCount
    BinaryReader.writeIntLE(chunk, 16, 1 shl 8) // UTF8_FLAG
    BinaryReader.writeIntLE(chunk, 20, stringsStart)
    BinaryReader.writeIntLE(chunk, 24, 0) // stylesStart
    for (i in offsets.indices) {
      BinaryReader.writeIntLE(chunk, headerSize + i * 4, offsets[i])
    }
    System.arraycopy(strData, 0, chunk, stringsStart, strData.size)
    return chunk
  }

  private fun buildBinaryManifestAxml(): ByteArray {
    val strings = listOf(
      "android",
      "http://schemas.android.com/apk/res/android",
      "manifest",
      "package",
      "com.mk.sample",
      "versionCode",
      "versionName",
      "1.2.0",
      "uses-sdk",
      "minSdkVersion",
      "targetSdkVersion",
      "uses-permission",
      "name",
      "android.permission.INTERNET",
      "application",
      "label",
      "MK Sample Demo",
      "activity",
      "com.mk.sample.MainActivity",
      "exported",
      "service",
      "com.mk.sample.SyncService",
      "receiver",
      "com.mk.sample.BootReceiver",
    )
    fun idx(s: String) = strings.indexOf(s)
    val chunks = ByteArrayOutputStream()
    chunks.write(buildStringPoolChunk(strings))

    // START_NAMESPACE
    chunks.write(axmlNsChunk(0x0100, idx("android"), idx("http://schemas.android.com/apk/res/android")))
    // <manifest>
    chunks.write(
      axmlStartTag(
        ns = -1,
        name = idx("manifest"),
        attrs = listOf(
          Triple(-1, idx("package"), Pair(0x03, idx("com.mk.sample"))),
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("versionCode"), Pair(0x10, 12)),
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("versionName"), Pair(0x03, idx("1.2.0"))),
        )
      )
    )
    // <uses-sdk />
    chunks.write(
      axmlStartTag(
        ns = -1,
        name = idx("uses-sdk"),
        attrs = listOf(
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("minSdkVersion"), Pair(0x10, 24)),
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("targetSdkVersion"), Pair(0x10, 35)),
        )
      )
    )
    chunks.write(axmlEndTag(-1, idx("uses-sdk")))
    // <uses-permission />
    chunks.write(
      axmlStartTag(
        ns = -1,
        name = idx("uses-permission"),
        attrs = listOf(
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("name"), Pair(0x03, idx("android.permission.INTERNET"))),
        )
      )
    )
    chunks.write(axmlEndTag(-1, idx("uses-permission")))
    // <application>
    chunks.write(
      axmlStartTag(
        ns = -1,
        name = idx("application"),
        attrs = listOf(
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("label"), Pair(0x03, idx("MK Sample Demo"))),
        )
      )
    )
    // <activity />
    chunks.write(
      axmlStartTag(
        ns = -1,
        name = idx("activity"),
        attrs = listOf(
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("name"), Pair(0x03, idx("com.mk.sample.MainActivity"))),
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("exported"), Pair(0x12, -1)),
        )
      )
    )
    chunks.write(axmlEndTag(-1, idx("activity")))
    // <service />
    chunks.write(
      axmlStartTag(
        ns = -1,
        name = idx("service"),
        attrs = listOf(
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("name"), Pair(0x03, idx("com.mk.sample.SyncService"))),
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("exported"), Pair(0x12, 0)),
        )
      )
    )
    chunks.write(axmlEndTag(-1, idx("service")))
    // <receiver />
    chunks.write(
      axmlStartTag(
        ns = -1,
        name = idx("receiver"),
        attrs = listOf(
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("name"), Pair(0x03, idx("com.mk.sample.BootReceiver"))),
          Triple(idx("http://schemas.android.com/apk/res/android"), idx("exported"), Pair(0x12, 0)),
        )
      )
    )
    chunks.write(axmlEndTag(-1, idx("receiver")))
    chunks.write(axmlEndTag(-1, idx("application")))
    chunks.write(axmlEndTag(-1, idx("manifest")))
    chunks.write(axmlNsChunk(0x0101, idx("android"), idx("http://schemas.android.com/apk/res/android")))

    val body = chunks.toByteArray()
    val total = 8 + body.size
    val out = ByteArray(total)
    BinaryReader.writeShortLE(out, 0, 0x0003)
    BinaryReader.writeShortLE(out, 2, 8)
    BinaryReader.writeIntLE(out, 4, total)
    System.arraycopy(body, 0, out, 8, body.size)
    return out
  }

  private fun buildSimpleLayoutAxml(): ByteArray {
    val strings = listOf("LinearLayout", "TextView", "text", "MK Demo Layout")
    val chunks = ByteArrayOutputStream()
    chunks.write(buildStringPoolChunk(strings))
    chunks.write(axmlStartTag(-1, 0, emptyList()))
    chunks.write(axmlStartTag(-1, 1, listOf(Triple(-1, 2, Pair(0x03, 3)))))
    chunks.write(axmlEndTag(-1, 1))
    chunks.write(axmlEndTag(-1, 0))
    val body = chunks.toByteArray()
    val out = ByteArray(8 + body.size)
    BinaryReader.writeShortLE(out, 0, 0x0003)
    BinaryReader.writeShortLE(out, 2, 8)
    BinaryReader.writeIntLE(out, 4, out.size)
    System.arraycopy(body, 0, out, 8, body.size)
    return out
  }

  private fun axmlNsChunk(type: Int, prefixIdx: Int, uriIdx: Int): ByteArray {
    val buf = ByteArray(24)
    BinaryReader.writeShortLE(buf, 0, type)
    BinaryReader.writeShortLE(buf, 2, 16)
    BinaryReader.writeIntLE(buf, 4, 24)
    BinaryReader.writeIntLE(buf, 8, 1)
    BinaryReader.writeIntLE(buf, 12, -1)
    BinaryReader.writeIntLE(buf, 16, prefixIdx)
    BinaryReader.writeIntLE(buf, 20, uriIdx)
    return buf
  }

  private fun axmlStartTag(
    ns: Int,
    name: Int,
    attrs: List<Triple<Int, Int, Pair<Int, Int>>>,
  ): ByteArray {
    val size = 36 + attrs.size * 20
    val buf = ByteArray(size)
    BinaryReader.writeShortLE(buf, 0, 0x0102)
    BinaryReader.writeShortLE(buf, 2, 16)
    BinaryReader.writeIntLE(buf, 4, size)
    BinaryReader.writeIntLE(buf, 8, 1)
    BinaryReader.writeIntLE(buf, 12, -1)
    BinaryReader.writeIntLE(buf, 16, ns)
    BinaryReader.writeIntLE(buf, 20, name)
    BinaryReader.writeShortLE(buf, 24, 20)
    BinaryReader.writeShortLE(buf, 26, 20)
    BinaryReader.writeShortLE(buf, 28, attrs.size)
    for ((i, attr) in attrs.withIndex()) {
      val off = 36 + i * 20
      val (aNs, aName, tv) = attr
      val (dataType, dataVal) = tv
      BinaryReader.writeIntLE(buf, off, aNs)
      BinaryReader.writeIntLE(buf, off + 4, aName)
      BinaryReader.writeIntLE(buf, off + 8, if (dataType == 0x03) dataVal else -1)
      BinaryReader.writeShortLE(buf, off + 12, 8)
      buf[off + 14] = 0
      buf[off + 15] = dataType.toByte()
      BinaryReader.writeIntLE(buf, off + 16, dataVal)
    }
    return buf
  }

  private fun axmlEndTag(ns: Int, name: Int): ByteArray {
    val buf = ByteArray(24)
    BinaryReader.writeShortLE(buf, 0, 0x0103)
    BinaryReader.writeShortLE(buf, 2, 16)
    BinaryReader.writeIntLE(buf, 4, 24)
    BinaryReader.writeIntLE(buf, 8, 1)
    BinaryReader.writeIntLE(buf, 12, -1)
    BinaryReader.writeIntLE(buf, 16, ns)
    BinaryReader.writeIntLE(buf, 20, name)
    return buf
  }

  private fun buildMinimalResourcesArsc(): ByteArray {
    val globalPool = buildStringPoolChunk(listOf("MK Sample Demo", "Welcome to MK Sandbox"))
    val typePool = buildStringPoolChunk(listOf("string"))
    val keyPool = buildStringPoolChunk(listOf("app_name", "welcome_msg"))

    // Build ResTable_type chunk (typeId=1, 2 entries)
    val typeHdrSize = 76 // 20 + 56 config bytes
    val entrySize = 16 // 8 entry + 8 Res_value
    val entriesStart = typeHdrSize + 2 * 4
    val typeChunkSize = entriesStart + 2 * entrySize
    val typeChunk = ByteArray(typeChunkSize)
    BinaryReader.writeShortLE(typeChunk, 0, 0x0201)
    BinaryReader.writeShortLE(typeChunk, 2, typeHdrSize)
    BinaryReader.writeIntLE(typeChunk, 4, typeChunkSize)
    typeChunk[8] = 1 // typeId = 1 (string)
    BinaryReader.writeIntLE(typeChunk, 12, 2) // entryCount = 2
    BinaryReader.writeIntLE(typeChunk, 16, entriesStart)
    BinaryReader.writeIntLE(typeChunk, 20, 56) // config size
    // offsets
    BinaryReader.writeIntLE(typeChunk, typeHdrSize, 0)
    BinaryReader.writeIntLE(typeChunk, typeHdrSize + 4, entrySize)
    // entry 0 -> global string 0
    BinaryReader.writeShortLE(typeChunk, entriesStart, 8)
    BinaryReader.writeShortLE(typeChunk, entriesStart + 2, 0)
    BinaryReader.writeIntLE(typeChunk, entriesStart + 4, 0) // keyIdx 0 (app_name)
    BinaryReader.writeShortLE(typeChunk, entriesStart + 8, 8)
    typeChunk[entriesStart + 11] = 0x03 // TYPE_STRING
    BinaryReader.writeIntLE(typeChunk, entriesStart + 12, 0)
    // entry 1 -> global string 1
    val e1 = entriesStart + entrySize
    BinaryReader.writeShortLE(typeChunk, e1, 8)
    BinaryReader.writeShortLE(typeChunk, e1 + 2, 0)
    BinaryReader.writeIntLE(typeChunk, e1 + 4, 1) // keyIdx 1 (welcome_msg)
    BinaryReader.writeShortLE(typeChunk, e1 + 8, 8)
    typeChunk[e1 + 11] = 0x03 // TYPE_STRING
    BinaryReader.writeIntLE(typeChunk, e1 + 12, 1)

    // Package header (288 bytes)
    val pkgHdrSize = 288
    val typeStringsOff = pkgHdrSize
    val keyStringsOff = typeStringsOff + typePool.size
    val pkgChunkSize = pkgHdrSize + typePool.size + keyPool.size + typeChunk.size
    val pkgChunk = ByteArray(pkgChunkSize)
    BinaryReader.writeShortLE(pkgChunk, 0, 0x0200)
    BinaryReader.writeShortLE(pkgChunk, 2, pkgHdrSize)
    BinaryReader.writeIntLE(pkgChunk, 4, pkgChunkSize)
    BinaryReader.writeIntLE(pkgChunk, 8, 0x7F)
    val nameUtf16 = "com.mk.sample".toByteArray(StandardCharsets.UTF_16LE)
    System.arraycopy(nameUtf16, 0, pkgChunk, 12, nameUtf16.size)
    BinaryReader.writeIntLE(pkgChunk, 268, typeStringsOff)
    BinaryReader.writeIntLE(pkgChunk, 272, 1)
    BinaryReader.writeIntLE(pkgChunk, 276, keyStringsOff)
    BinaryReader.writeIntLE(pkgChunk, 280, 2)
    System.arraycopy(typePool, 0, pkgChunk, typeStringsOff, typePool.size)
    System.arraycopy(keyPool, 0, pkgChunk, keyStringsOff, keyPool.size)
    System.arraycopy(typeChunk, 0, pkgChunk, keyStringsOff + keyPool.size, typeChunk.size)

    val totalSize = 12 + globalPool.size + pkgChunk.size
    val arsc = ByteArray(totalSize)
    BinaryReader.writeShortLE(arsc, 0, 0x0002)
    BinaryReader.writeShortLE(arsc, 2, 12)
    BinaryReader.writeIntLE(arsc, 4, totalSize)
    BinaryReader.writeIntLE(arsc, 8, 1) // packageCount
    System.arraycopy(globalPool, 0, arsc, 12, globalPool.size)
    System.arraycopy(pkgChunk, 0, arsc, 12 + globalPool.size, pkgChunk.size)
    return arsc
  }

  private fun buildMinimalValidDex(): ByteArray {
    // Strings sorted lexicographically:
    // 0: "()Ljava/lang/String;"
    // 1: "Lcom/mk/sample/Hello;"
    // 2: "Ljava/lang/Object;"
    // 3: "Ljava/lang/String;"
    // 4: "MK Manager Demo"
    // 5: "getLabel"
    val strings = listOf(
      "()Ljava/lang/String;",
      "Lcom/mk/sample/Hello;",
      "Ljava/lang/Object;",
      "Ljava/lang/String;",
      "MK Manager Demo",
      "getLabel",
    )
    val stringDataStream = ByteArrayOutputStream()
    val stringOffsets = IntArray(strings.size)
    val dataSectionBase = 112 + (strings.size * 4) + (3 * 4) + (1 * 12) + (1 * 8) + (1 * 32)
    for ((i, s) in strings.withIndex()) {
      stringOffsets[i] = dataSectionBase + stringDataStream.size()
      val utf8 = s.toByteArray(StandardCharsets.UTF_8)
      stringDataStream.write(s.length and 0x7F)
      stringDataStream.write(utf8)
      stringDataStream.write(0)
    }
    while (stringDataStream.size() % 4 != 0) stringDataStream.write(0)

    // code_item for getLabel(): const-string v0, "MK Manager Demo"; return-object v0
    val codeOff = dataSectionBase + stringDataStream.size()
    val codeItem = ByteArray(16 + 6)
    BinaryReader.writeShortLE(codeItem, 0, 1) // registers_size = 1
    BinaryReader.writeShortLE(codeItem, 2, 1) // ins_size = 1 (this)
    BinaryReader.writeShortLE(codeItem, 4, 0) // outs_size
    BinaryReader.writeShortLE(codeItem, 6, 0) // tries_size
    BinaryReader.writeIntLE(codeItem, 8, 0) // debug_info_off
    BinaryReader.writeIntLE(codeItem, 12, 3) // insns_size = 3 (16-bit code units)
    BinaryReader.writeShortLE(codeItem, 16, 0x001A) // const-string v0
    BinaryReader.writeShortLE(codeItem, 18, 4) // string idx 4 ("MK Manager Demo")
    BinaryReader.writeShortLE(codeItem, 20, 0x0011) // return-object v0
    stringDataStream.write(codeItem)
    while (stringDataStream.size() % 4 != 0) stringDataStream.write(0)

    // class_data_item: 0 static fields, 0 instance fields, 0 direct methods, 1 virtual method (methodIdx=0, public=1, codeOff)
    val classDataOff = dataSectionBase + stringDataStream.size()
    stringDataStream.write(0) // static_fields_size
    stringDataStream.write(0) // instance_fields_size
    stringDataStream.write(0) // direct_methods_size
    stringDataStream.write(1) // virtual_methods_size
    stringDataStream.write(0) // method_idx_diff = 0
    stringDataStream.write(1) // access_flags = public
    writeUleb128(stringDataStream, codeOff)

    val tailBytes = stringDataStream.toByteArray()
    val totalSize = dataSectionBase + tailBytes.size
    val dex = ByteArray(totalSize)

    val magic = "dex\n035\u0000".toByteArray(StandardCharsets.US_ASCII)
    System.arraycopy(magic, 0, dex, 0, 8)
    BinaryReader.writeIntLE(dex, 32, totalSize)
    BinaryReader.writeIntLE(dex, 36, 112)
    BinaryReader.writeIntLE(dex, 40, 0x12345678) // endian_tag

    var off = 112
    val strIdsOff = off
    for (sOff in stringOffsets) {
      BinaryReader.writeIntLE(dex, off, sOff)
      off += 4
    }
    val typeIdsOff = off
    BinaryReader.writeIntLE(dex, off, 1); off += 4 // type 0 -> string 1 (Hello)
    BinaryReader.writeIntLE(dex, off, 2); off += 4 // type 1 -> string 2 (Object)
    BinaryReader.writeIntLE(dex, off, 3); off += 4 // type 2 -> string 3 (String)

    val protoIdsOff = off
    BinaryReader.writeIntLE(dex, off, 0) // shorty_idx
    BinaryReader.writeIntLE(dex, off + 4, 2) // return type 2 (String)
    BinaryReader.writeIntLE(dex, off + 8, 0) // no params
    off += 12

    val methodIdsOff = off
    BinaryReader.writeShortLE(dex, off, 0) // class type 0 (Hello)
    BinaryReader.writeShortLE(dex, off + 2, 0) // proto 0
    BinaryReader.writeIntLE(dex, off + 4, 5) // name string 5 ("getLabel")
    off += 8

    val classDefsOff = off
    BinaryReader.writeIntLE(dex, off, 0) // class_idx = 0 (Hello)
    BinaryReader.writeIntLE(dex, off + 4, 1) // public
    BinaryReader.writeIntLE(dex, off + 8, 1) // superclass = type 1 (Object)
    BinaryReader.writeIntLE(dex, off + 12, 0)
    BinaryReader.writeIntLE(dex, off + 16, -1)
    BinaryReader.writeIntLE(dex, off + 20, 0)
    BinaryReader.writeIntLE(dex, off + 24, classDataOff)
    BinaryReader.writeIntLE(dex, off + 28, 0)

    BinaryReader.writeIntLE(dex, 56, strings.size); BinaryReader.writeIntLE(dex, 60, strIdsOff)
    BinaryReader.writeIntLE(dex, 64, 3); BinaryReader.writeIntLE(dex, 68, typeIdsOff)
    BinaryReader.writeIntLE(dex, 72, 1); BinaryReader.writeIntLE(dex, 76, protoIdsOff)
    BinaryReader.writeIntLE(dex, 80, 0); BinaryReader.writeIntLE(dex, 84, 0)
    BinaryReader.writeIntLE(dex, 88, 1); BinaryReader.writeIntLE(dex, 92, methodIdsOff)
    BinaryReader.writeIntLE(dex, 96, 1); BinaryReader.writeIntLE(dex, 100, classDefsOff)

    System.arraycopy(tailBytes, 0, dex, dataSectionBase, tailBytes.size)
    return DexParser.fixDexChecksumAndSignature(dex)
  }

  private fun buildMinimalElf64(): ByteArray {
    val shstrtab = "\u0000.text\u0000.rodata\u0000.dynstr\u0000.shstrtab\u0000".toByteArray(StandardCharsets.US_ASCII)
    val textBytes = byteArrayOf(0xC0.toByte(), 0x03, 0x5F, 0xD6.toByte()) // ARM64 RET
    val rodata = "MK_NATIVE_ENGINE_READY\u0000ARM64_DEMO_BUILD\u0000".toByteArray(StandardCharsets.UTF_8)
    val dynstr = "\u0000Java_com_mk_sample_NativeBridge_version\u0000".toByteArray(StandardCharsets.US_ASCII)

    val textOff = 64
    val rodataOff = textOff + textBytes.size
    val dynstrOff = rodataOff + rodata.size
    val shstrOff = dynstrOff + dynstr.size
    val shOff = shstrOff + shstrtab.size
    val totalSize = shOff + 5 * 64

    val elf = ByteArray(totalSize)
    elf[0] = 0x7F; elf[1] = 'E'.code.toByte(); elf[2] = 'L'.code.toByte(); elf[3] = 'F'.code.toByte()
    elf[4] = 2 // ELF64
    elf[5] = 1 // LSB
    elf[6] = 1 // EV_CURRENT
    BinaryReader.writeShortLE(elf, 16, 3) // ET_DYN
    BinaryReader.writeShortLE(elf, 18, 183) // EM_AARCH64
    BinaryReader.writeIntLE(elf, 20, 1)
    BinaryReader.writeIntLE(elf, 40, shOff) // e_shoff (low 32)
    BinaryReader.writeShortLE(elf, 52, 64) // e_ehsize
    BinaryReader.writeShortLE(elf, 54, 56) // e_phentsize
    BinaryReader.writeShortLE(elf, 56, 0) // e_phnum
    BinaryReader.writeShortLE(elf, 58, 64) // e_shentsize
    BinaryReader.writeShortLE(elf, 60, 5) // e_shnum
    BinaryReader.writeShortLE(elf, 62, 4) // e_shstrndx = 4

    System.arraycopy(textBytes, 0, elf, textOff, textBytes.size)
    System.arraycopy(rodata, 0, elf, rodataOff, rodata.size)
    System.arraycopy(dynstr, 0, elf, dynstrOff, dynstr.size)
    System.arraycopy(shstrtab, 0, elf, shstrOff, shstrtab.size)

    fun writeSh64(idx: Int, nameOff: Int, type: Int, flags: Int, offset: Int, size: Int) {
      val p = shOff + idx * 64
      BinaryReader.writeIntLE(elf, p, nameOff)
      BinaryReader.writeIntLE(elf, p + 4, type)
      BinaryReader.writeIntLE(elf, p + 8, flags)
      BinaryReader.writeIntLE(elf, p + 24, offset)
      BinaryReader.writeIntLE(elf, p + 32, size)
    }

    writeSh64(0, 0, 0, 0, 0, 0)
    writeSh64(1, 1, 1, 6, textOff, textBytes.size) // .text (AX)
    writeSh64(2, 7, 1, 2, rodataOff, rodata.size) // .rodata (A)
    writeSh64(3, 15, 3, 2, dynstrOff, dynstr.size) // .dynstr (STRTAB)
    writeSh64(4, 23, 3, 0, shstrOff, shstrtab.size) // .shstrtab
    return elf
  }

  private fun writeUleb128(out: ByteArrayOutputStream, value: Int) {
    var v = value
    do {
      var b = v and 0x7F
      v = v ushr 7
      if (v != 0) b = b or 0x80
      out.write(b)
    } while (v != 0)
  }
}
