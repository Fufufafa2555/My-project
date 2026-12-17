package com.saya.akan.lawan.feature_apkanalyzer

import com.saya.akan.lawan.core.BinaryReader
import com.saya.akan.lawan.domain.ApkComponentInfo
import com.saya.akan.lawan.domain.ApkManifestInfo
import java.nio.charset.StandardCharsets

object AxmlParser {
  private const val RES_STRING_POOL_TYPE = 0x0001
  private const val RES_XML_TYPE = 0x0003
  private const val RES_XML_FIRST_CHUNK_TYPE = 0x0100
  private const val RES_XML_START_NAMESPACE_TYPE = 0x0100
  private const val RES_XML_END_NAMESPACE_TYPE = 0x0101
  private const val RES_XML_START_ELEMENT_TYPE = 0x0102
  private const val RES_XML_END_ELEMENT_TYPE = 0x0103
  private const val RES_XML_CDATA_TYPE = 0x0104
  private const val RES_XML_RESOURCE_MAP_TYPE = 0x0180

  private const val FLAG_UTF8 = 1 shl 8

  private const val TYPE_NULL = 0x00
  private const val TYPE_REFERENCE = 0x01
  private const val TYPE_ATTRIBUTE = 0x02
  private const val TYPE_STRING = 0x03
  private const val TYPE_FLOAT = 0x04
  private const val TYPE_DIMENSION = 0x05
  private const val TYPE_FRACTION = 0x06
  private const val TYPE_INT_DEC = 0x10
  private const val TYPE_INT_HEX = 0x11
  private const val TYPE_INT_BOOLEAN = 0x12

  fun decodeXml(bytes: ByteArray): String {
    if (bytes.size < 8) return "<!-- Invalid or empty binary XML -->"
    val firstWord = (bytes[0].toInt() and 0xFF) or ((bytes[1].toInt() and 0xFF) shl 8)
    // Check if already plain text XML
    val trimmedStart = bytes.take(64).toByteArray().toString(StandardCharsets.UTF_8).trimStart()
    if (trimmedStart.startsWith("<?xml") || trimmedStart.startsWith("<")) {
      return bytes.toString(StandardCharsets.UTF_8)
    }
    if (firstWord != RES_XML_TYPE) {
      return "<!-- Not an Android binary XML file (header=0x${firstWord.toString(16)}) -->"
    }

    return parseBinaryXmlInternal(bytes).rawDecodedXml
  }

  fun parseManifest(bytes: ByteArray): ApkManifestInfo {
    val trimmedStart = bytes.take(64).toByteArray().toString(StandardCharsets.UTF_8).trimStart()
    if (trimmedStart.startsWith("<?xml") || trimmedStart.startsWith("<manifest")) {
      val text = bytes.toString(StandardCharsets.UTF_8)
      return parsePlainXmlManifest(text)
    }
    return parseBinaryXmlInternal(bytes)
  }

  private fun parseBinaryXmlInternal(bytes: ByteArray): ApkManifestInfo {
    val reader = BinaryReader(bytes, littleEndian = true)
    val fileType = reader.readUShort()
    val headerSize = reader.readUShort()
    val fileSize = reader.readInt().coerceAtMost(bytes.size)
    if (fileType != RES_XML_TYPE) {
      throw IllegalArgumentException("Invalid AXML magic: 0x${fileType.toString(16)}")
    }
    reader.seek(headerSize)

    var strings: List<String> = emptyList()
    val nsPrefixMap = mutableMapOf<String, String>()
    val xmlOut = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")

    var packageName = ""
    var versionName = ""
    var versionCode = 0L
    var minSdk: Int? = null
    var targetSdk: Int? = null
    var compileSdk: Int? = null
    val permissions = mutableListOf<String>()
    val activities = mutableListOf<ApkComponentInfo>()
    val services = mutableListOf<ApkComponentInfo>()
    val receivers = mutableListOf<ApkComponentInfo>()
    val providers = mutableListOf<ApkComponentInfo>()

    var indent = 0
    while (reader.position + 8 <= fileSize) {
      val chunkStart = reader.position
      val chunkType = reader.readUShort()
      val chunkHeaderSize = reader.readUShort()
      val chunkSize = reader.readInt()
      if (chunkSize < 8 || chunkStart + chunkSize > bytes.size) break

      when (chunkType) {
        RES_STRING_POOL_TYPE -> {
          strings = parseStringPool(bytes, chunkStart, chunkHeaderSize, chunkSize)
        }
        RES_XML_RESOURCE_MAP_TYPE -> {
          // Resource IDs array; attribute names resolve cleanly from string pool
        }
        RES_XML_START_NAMESPACE_TYPE -> {
          reader.seek(chunkStart + chunkHeaderSize)
          val prefixIdx = reader.readInt()
          val uriIdx = reader.readInt()
          val prefix = strings.getOrNull(prefixIdx) ?: "ns"
          val uri = strings.getOrNull(uriIdx) ?: ""
          if (uri.isNotEmpty()) nsPrefixMap[uri] = prefix
        }
        RES_XML_END_NAMESPACE_TYPE -> {
          // no-op
        }
        RES_XML_START_ELEMENT_TYPE -> {
          reader.seek(chunkStart + chunkHeaderSize)
          val nsIdx = reader.readInt()
          val nameIdx = reader.readInt()
          val attrStart = reader.readUShort()
          val attrSize = reader.readUShort()
          val attrCount = reader.readUShort()
          reader.readUShort() // idIndex
          reader.readUShort() // classIndex
          reader.readUShort() // styleIndex

          val tagName = strings.getOrNull(nameIdx) ?: "tag"
          val attrs = mutableMapOf<String, String>()
          val attrBase = chunkStart + chunkHeaderSize + attrStart.coerceAtLeast(20)

          xmlOut.append("  ".repeat(indent)).append("<").append(tagName)
          if (indent == 0 && nsPrefixMap.isNotEmpty()) {
            nsPrefixMap.forEach { (uri, prefix) ->
              xmlOut.append(" xmlns:$prefix=\"$uri\"")
            }
          }

          for (i in 0 until attrCount) {
            val pos = attrBase + i * attrSize.coerceAtLeast(20)
            if (pos + 20 > chunkStart + chunkSize) break
            reader.seek(pos)
            val attrNsIdx = reader.readInt()
            val attrNameIdx = reader.readInt()
            val rawValueIdx = reader.readInt()
            val valueSize = reader.readUShort()
            reader.readUByte() // res0
            val dataType = reader.readUByte()
            val data = reader.readInt()

            val attrName = strings.getOrNull(attrNameIdx) ?: "attr_$i"
            val nsUri = strings.getOrNull(attrNsIdx)
            val nsPrefix = if (nsUri != null) nsPrefixMap[nsUri] else null
            val fullAttrName = if (!nsPrefix.isNullOrBlank()) "$nsPrefix:$attrName" else attrName

            val formattedValue = formatTypedValue(dataType, data, rawValueIdx, strings)
            attrs[attrName] = formattedValue
            attrs[fullAttrName] = formattedValue
            xmlOut.append("\n").append("  ".repeat(indent + 1))
              .append(fullAttrName).append("=\"").append(escapeXml(formattedValue)).append("\"")
          }
          xmlOut.append(">\n")
          indent++

          when (tagName) {
            "manifest" -> {
              packageName = attrs["package"] ?: packageName
              versionName = attrs["versionName"] ?: attrs["android:versionName"] ?: versionName
              versionCode = (attrs["versionCode"] ?: attrs["android:versionCode"])?.toLongOrNull() ?: versionCode
              compileSdk = (attrs["compileSdkVersion"] ?: attrs["android:compileSdkVersion"])?.toIntOrNull()
            }
            "uses-sdk" -> {
              minSdk = (attrs["minSdkVersion"] ?: attrs["android:minSdkVersion"])?.toIntOrNull()
              targetSdk = (attrs["targetSdkVersion"] ?: attrs["android:targetSdkVersion"])?.toIntOrNull()
            }
            "uses-permission", "uses-permission-sdk-23" -> {
              val perm = attrs["name"] ?: attrs["android:name"]
              if (!perm.isNullOrBlank()) permissions.add(perm)
            }
            "activity", "activity-alias" -> {
              val compName = attrs["name"] ?: attrs["android:name"] ?: "UnnamedActivity"
              val exported = (attrs["exported"] ?: attrs["android:exported"])?.toBooleanStrictOrNull()
              val label = attrs["label"] ?: attrs["android:label"]
              activities.add(ApkComponentInfo("activity", compName, exported, label))
            }
            "service" -> {
              val compName = attrs["name"] ?: attrs["android:name"] ?: "UnnamedService"
              val exported = (attrs["exported"] ?: attrs["android:exported"])?.toBooleanStrictOrNull()
              val label = attrs["label"] ?: attrs["android:label"]
              services.add(ApkComponentInfo("service", compName, exported, label))
            }
            "receiver" -> {
              val compName = attrs["name"] ?: attrs["android:name"] ?: "UnnamedReceiver"
              val exported = (attrs["exported"] ?: attrs["android:exported"])?.toBooleanStrictOrNull()
              val label = attrs["label"] ?: attrs["android:label"]
              receivers.add(ApkComponentInfo("receiver", compName, exported, label))
            }
            "provider" -> {
              val compName = attrs["name"] ?: attrs["android:name"] ?: "UnnamedProvider"
              val exported = (attrs["exported"] ?: attrs["android:exported"])?.toBooleanStrictOrNull()
              val label = attrs["label"] ?: attrs["android:label"]
              providers.add(ApkComponentInfo("provider", compName, exported, label))
            }
          }
        }
        RES_XML_END_ELEMENT_TYPE -> {
          reader.seek(chunkStart + chunkHeaderSize)
          reader.readInt() // ns
          val nameIdx = reader.readInt()
          val tagName = strings.getOrNull(nameIdx) ?: "tag"
          indent = (indent - 1).coerceAtLeast(0)
          xmlOut.append("  ".repeat(indent)).append("</").append(tagName).append(">\n")
        }
        RES_XML_CDATA_TYPE -> {
          reader.seek(chunkStart + chunkHeaderSize)
          val dataIdx = reader.readInt()
          val text = strings.getOrNull(dataIdx) ?: ""
          if (text.isNotBlank()) {
            xmlOut.append("  ".repeat(indent)).append(escapeXml(text)).append("\n")
          }
        }
      }
      reader.seek(chunkStart + chunkSize)
    }

    return ApkManifestInfo(
      packageName = packageName.ifBlank { "unknown.package" },
      versionName = versionName.ifBlank { "1.0" },
      versionCode = versionCode,
      minSdkVersion = minSdk,
      targetSdkVersion = targetSdk,
      compileSdkVersion = compileSdk,
      permissions = permissions.distinct(),
      activities = activities,
      services = services,
      receivers = receivers,
      providers = providers,
      rawDecodedXml = xmlOut.toString(),
    )
  }

  fun parseStringPool(
    bytes: ByteArray,
    chunkStart: Int,
    headerSize: Int,
    chunkSize: Int,
  ): List<String> {
    val reader = BinaryReader(bytes, littleEndian = true)
    reader.seek(chunkStart + 8)
    val stringCount = reader.readInt().coerceIn(0, 200_000)
    reader.readInt() // styleCount
    val flags = reader.readInt()
    val stringsStart = reader.readInt()
    reader.readInt() // stylesStart

    val isUtf8 = (flags and FLAG_UTF8) != 0
    val offsetsStart = chunkStart + headerSize
    val poolDataStart = chunkStart + stringsStart
    val chunkEnd = (chunkStart + chunkSize).coerceAtMost(bytes.size)

    val result = ArrayList<String>(stringCount)
    for (i in 0 until stringCount) {
      val offPos = offsetsStart + i * 4
      if (offPos + 4 > chunkEnd) break
      reader.seek(offPos)
      val strRelOffset = reader.readInt()
      val absOffset = poolDataStart + strRelOffset
      if (absOffset < 0 || absOffset >= chunkEnd) {
        result.add("")
        continue
      }
      reader.seek(absOffset)
      val decoded = if (isUtf8) {
        readLength8(reader) // utf16 len
        val byteLen = readLength8(reader)
        val safeLen = byteLen.coerceAtMost((chunkEnd - reader.position).coerceAtLeast(0))
        String(reader.readBytes(safeLen), StandardCharsets.UTF_8)
      } else {
        val charLen = readLength16(reader)
        val byteLen = (charLen * 2).coerceAtMost((chunkEnd - reader.position).coerceAtLeast(0))
        String(reader.readBytes(byteLen), StandardCharsets.UTF_16LE)
      }
      result.add(decoded)
    }
    return result
  }

  private fun readLength8(reader: BinaryReader): Int {
    val first = reader.readUByte()
    return if ((first and 0x80) != 0) {
      val second = reader.readUByte()
      ((first and 0x7F) shl 8) or second
    } else {
      first
    }
  }

  private fun readLength16(reader: BinaryReader): Int {
    val first = reader.readUShort()
    return if ((first and 0x8000) != 0) {
      val second = reader.readUShort()
      ((first and 0x7FFF) shl 16) or second
    } else {
      first
    }
  }

  private fun formatTypedValue(
    type: Int,
    data: Int,
    rawStringIdx: Int,
    strings: List<String>,
  ): String {
    if (rawStringIdx >= 0 && rawStringIdx < strings.size && type == TYPE_STRING) {
      return strings[rawStringIdx]
    }
    return when (type) {
      TYPE_STRING -> strings.getOrNull(data) ?: "@string/0x${data.toString(16)}"
      TYPE_INT_DEC -> data.toString()
      TYPE_INT_HEX -> "0x${data.toUInt().toString(16)}"
      TYPE_INT_BOOLEAN -> if (data != 0) "true" else "false"
      TYPE_REFERENCE -> "@0x${data.toUInt().toString(16).padStart(8, '0')}"
      TYPE_ATTRIBUTE -> "?0x${data.toUInt().toString(16).padStart(8, '0')}"
      TYPE_FLOAT -> java.lang.Float.intBitsToFloat(data).toString()
      TYPE_DIMENSION -> "${data shr 8}dp"
      TYPE_FRACTION -> "${data shr 8}%"
      TYPE_NULL -> ""
      else -> if (rawStringIdx in strings.indices) strings[rawStringIdx] else "0x${data.toUInt().toString(16)}"
    }
  }

  private fun escapeXml(input: String): String {
    return input
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")
  }

  private fun parsePlainXmlManifest(xml: String): ApkManifestInfo {
    val pkg = Regex("""package="([^"]+)"""").find(xml)?.groupValues?.get(1) ?: "unknown.package"
    val vName = Regex("""versionName="([^"]+)"""").find(xml)?.groupValues?.get(1) ?: "1.0"
    val vCode = Regex("""versionCode="(\d+)"""").find(xml)?.groupValues?.get(1)?.toLongOrNull() ?: 1L
    val minSdk = Regex("""minSdkVersion="(\d+)"""").find(xml)?.groupValues?.get(1)?.toIntOrNull()
    val targetSdk = Regex("""targetSdkVersion="(\d+)"""").find(xml)?.groupValues?.get(1)?.toIntOrNull()
    val perms = Regex("""<uses-permission[^>]*android:name="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toList()
    val acts = Regex("""<activity[^>]*android:name="([^"]+)"""").findAll(xml)
      .map { ApkComponentInfo("activity", it.groupValues[1], null, null) }.toList()
    val svcs = Regex("""<service[^>]*android:name="([^"]+)"""").findAll(xml)
      .map { ApkComponentInfo("service", it.groupValues[1], null, null) }.toList()
    val rcvs = Regex("""<receiver[^>]*android:name="([^"]+)"""").findAll(xml)
      .map { ApkComponentInfo("receiver", it.groupValues[1], null, null) }.toList()
    return ApkManifestInfo(
      packageName = pkg,
      versionName = vName,
      versionCode = vCode,
      minSdkVersion = minSdk,
      targetSdkVersion = targetSdk,
      compileSdkVersion = null,
      permissions = perms,
      activities = acts,
      services = svcs,
      receivers = rcvs,
      providers = emptyList(),
      rawDecodedXml = xml,
    )
  }
}
