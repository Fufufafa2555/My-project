package com.saya.akan.lawan.feature_resources

import com.saya.akan.lawan.core.BinaryReader
import com.saya.akan.lawan.domain.ArscResourceEntry
import com.saya.akan.lawan.domain.ArscStringEntry
import com.saya.akan.lawan.domain.ArscTableInfo
import com.saya.akan.lawan.feature_apkanalyzer.AxmlParser
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

object ArscParser {
  private const val RES_STRING_POOL_TYPE = 0x0001
  private const val RES_TABLE_TYPE = 0x0002
  private const val RES_TABLE_PACKAGE_TYPE = 0x0200
  private const val RES_TABLE_TYPE_TYPE = 0x0201
  private const val RES_TABLE_TYPE_SPEC_TYPE = 0x0202

  private const val FLAG_UTF8 = 1 shl 8
  private const val FLAG_COMPLEX = 0x0001
  private const val TYPE_STRING = 0x03
  private const val TYPE_INT_DEC = 0x10
  private const val TYPE_INT_HEX = 0x11
  private const val TYPE_INT_BOOLEAN = 0x12
  private const val TYPE_INT_COLOR_ARGB8 = 0x1C
  private const val TYPE_INT_COLOR_RGB8 = 0x1D
  private const val TYPE_REFERENCE = 0x01
  private const val NO_ENTRY = -1

  fun parse(bytes: ByteArray): ArscTableInfo {
    if (bytes.size < 12) throw IllegalArgumentException("File too small for resources.arsc")
    val reader = BinaryReader(bytes, littleEndian = true)
    val type = reader.readUShort()
    val headerSize = reader.readUShort()
    val totalSize = reader.readInt().coerceAtMost(bytes.size)
    val packageCount = reader.readInt()

    if (type != RES_TABLE_TYPE) {
      throw IllegalArgumentException("Invalid ARSC header type: 0x${type.toString(16)}")
    }
    reader.seek(headerSize)

    var globalStrings: List<String> = emptyList()
    var mainPkgName = ""
    var mainPkgId = 0x7F
    val entries = mutableListOf<ArscResourceEntry>()
    val stringIndexToResNames = mutableMapOf<Int, MutableList<Pair<String, String>>>()

    while (reader.position + 8 <= totalSize) {
      val chunkStart = reader.position
      val chunkType = reader.readUShort()
      val chunkHeaderSize = reader.readUShort()
      val chunkSize = reader.readInt()
      if (chunkSize < 8 || chunkStart + chunkSize > bytes.size) break

      when (chunkType) {
        RES_STRING_POOL_TYPE -> {
          globalStrings = AxmlParser.parseStringPool(bytes, chunkStart, chunkHeaderSize, chunkSize)
        }
        RES_TABLE_PACKAGE_TYPE -> {
          reader.seek(chunkStart + 8)
          val pkgId = reader.readInt()
          val nameBytes = reader.readBytes(256)
          val pkgName = String(nameBytes, StandardCharsets.UTF_16LE).substringBefore('\u0000')
          if (mainPkgName.isBlank()) {
            mainPkgName = pkgName
            mainPkgId = pkgId
          }
          val typeStringsOffset = reader.readInt()
          reader.readInt() // lastPublicType
          val keyStringsOffset = reader.readInt()
          reader.readInt() // lastPublicKey

          var typeStrings: List<String> = emptyList()
          var keyStrings: List<String> = emptyList()

          // Scan sub-chunks inside package
          var subPos = chunkStart + chunkHeaderSize
          val pkgEnd = (chunkStart + chunkSize).coerceAtMost(bytes.size)
          if (typeStringsOffset > 0 && chunkStart + typeStringsOffset + 8 <= pkgEnd) {
            reader.seek(chunkStart + typeStringsOffset)
            val tType = reader.readUShort()
            val tHdr = reader.readUShort()
            val tSize = reader.readInt()
            if (tType == RES_STRING_POOL_TYPE) {
              typeStrings = AxmlParser.parseStringPool(bytes, chunkStart + typeStringsOffset, tHdr, tSize)
            }
          }
          if (keyStringsOffset > 0 && chunkStart + keyStringsOffset + 8 <= pkgEnd) {
            reader.seek(chunkStart + keyStringsOffset)
            val kType = reader.readUShort()
            val kHdr = reader.readUShort()
            val kSize = reader.readInt()
            if (kType == RES_STRING_POOL_TYPE) {
              keyStrings = AxmlParser.parseStringPool(bytes, chunkStart + keyStringsOffset, kHdr, kSize)
            }
          }

          while (subPos + 8 <= pkgEnd) {
            reader.seek(subPos)
            val subType = reader.readUShort()
            val subHdrSize = reader.readUShort()
            val subSize = reader.readInt()
            if (subSize < 8 || subPos + subSize > pkgEnd) break

            if (subType == RES_TABLE_TYPE_TYPE) {
              reader.seek(subPos + 8)
              val typeId = reader.readUByte()
              reader.readUByte() // res0
              reader.readUShort() // res1
              val entryCount = reader.readInt().coerceIn(0, 100_000)
              val entriesStart = reader.readInt()
              val configSize = reader.readInt()
              val configLabel = if (configSize >= 12) {
                reader.seek(subPos + 20)
                val mcc = reader.readUShort()
                val mnc = reader.readUShort()
                val lang = reader.readBytes(2).let { b ->
                  if (b[0] == 0.toByte()) "" else String(b, StandardCharsets.US_ASCII)
                }
                val region = reader.readBytes(2).let { b ->
                  if (b[0] == 0.toByte()) "" else String(b, StandardCharsets.US_ASCII)
                }
                buildString {
                  if (lang.isNotEmpty()) append(lang)
                  if (region.isNotEmpty()) append("-r").append(region)
                  if (mcc != 0) append(" mcc").append(mcc)
                  if (mnc != 0) append(" mnc").append(mnc)
                }.ifBlank { "default" }
              } else {
                "default"
              }

              val typeName = typeStrings.getOrNull(typeId - 1) ?: "type_$typeId"
              val offsetsBase = subPos + subHdrSize
              val dataBase = subPos + entriesStart

              for (entryIdx in 0 until entryCount) {
                val offPos = offsetsBase + entryIdx * 4
                if (offPos + 4 > subPos + subSize) break
                reader.seek(offPos)
                val relOffset = reader.readInt()
                if (relOffset == NO_ENTRY) continue

                val entryPos = dataBase + relOffset
                if (entryPos + 8 > subPos + subSize) continue
                reader.seek(entryPos)
                val entrySize = reader.readUShort()
                val entryFlags = reader.readUShort()
                val keyIdx = reader.readInt()

                val entryName = keyStrings.getOrNull(keyIdx) ?: "res_${entryIdx}"
                val resId = (pkgId shl 24) or (typeId shl 16) or entryIdx
                val resIdHex = "0x${resId.toUInt().toString(16).padStart(8, '0')}"

                if ((entryFlags and FLAG_COMPLEX) == 0 && entryPos + entrySize + 8 <= subPos + subSize) {
                  reader.seek(entryPos + entrySize)
                  reader.readUShort() // Res_value.size
                  reader.readUByte() // res0
                  val dataType = reader.readUByte()
                  val data = reader.readInt()

                  val stringPoolIdx = if (dataType == TYPE_STRING && data in globalStrings.indices) data else null
                  val displayVal = when (dataType) {
                    TYPE_STRING -> globalStrings.getOrNull(data) ?: "<str#$data>"
                    TYPE_INT_DEC -> data.toString()
                    TYPE_INT_HEX -> "0x${data.toUInt().toString(16)}"
                    TYPE_INT_BOOLEAN -> if (data != 0) "true" else "false"
                    TYPE_INT_COLOR_ARGB8, TYPE_INT_COLOR_RGB8 -> "#${data.toUInt().toString(16).padStart(8, '0').uppercase()}"
                    TYPE_REFERENCE -> "@0x${data.toUInt().toString(16).padStart(8, '0')}"
                    else -> "type=0x${dataType.toString(16)} data=0x${data.toUInt().toString(16)}"
                  }

                  if (stringPoolIdx != null) {
                    stringIndexToResNames.getOrPut(stringPoolIdx) { mutableListOf() }
                      .add(resIdHex to "$typeName/$entryName")
                  }

                  entries.add(
                    ArscResourceEntry(
                      resourceIdHex = resIdHex,
                      typeName = typeName,
                      entryName = entryName,
                      configLabel = configLabel,
                      stringPoolIndex = stringPoolIdx,
                      displayValue = displayVal,
                    )
                  )
                } else {
                  entries.add(
                    ArscResourceEntry(
                      resourceIdHex = resIdHex,
                      typeName = typeName,
                      entryName = entryName,
                      configLabel = configLabel,
                      stringPoolIndex = null,
                      displayValue = "<complex/bag entry>",
                    )
                  )
                }
              }
            }
            subPos += subSize
          }
        }
      }
      reader.seek(chunkStart + chunkSize)
    }

    val editableStrings = globalStrings.mapIndexed { idx, value ->
      val refs = stringIndexToResNames[idx].orEmpty()
      ArscStringEntry(
        poolIndex = idx,
        value = value,
        resourceIds = refs.map { it.first }.distinct(),
        resourceNames = refs.map { it.second }.distinct(),
      )
    }

    return ArscTableInfo(
      packageCount = packageCount,
      packageName = mainPkgName.ifBlank { "unknown" },
      packageId = mainPkgId,
      globalStringsCount = globalStrings.size,
      entries = entries,
      editableStrings = editableStrings,
    )
  }

  /**
   * Rebuilds resources.arsc by replacing edited strings in the Global String Pool
   * while preserving every package chunk, resource ID, config, and unedited entry untouched.
   */
  fun rebuildWithEditedStrings(
    originalBytes: ByteArray,
    editsByPoolIndex: Map<Int, String>,
  ): ByteArray {
    if (editsByPoolIndex.isEmpty()) return originalBytes
    val reader = BinaryReader(originalBytes, littleEndian = true)
    val tableType = reader.readUShort()
    val tableHeaderSize = reader.readUShort()
    val originalTableSize = reader.readInt()
    if (tableType != RES_TABLE_TYPE || originalTableSize > originalBytes.size) {
      throw IllegalArgumentException("Invalid resources.arsc header")
    }

    // Global String Pool is always the first chunk immediately after ResTable_header
    val poolStart = tableHeaderSize
    reader.seek(poolStart)
    val poolType = reader.readUShort()
    val poolHeaderSize = reader.readUShort()
    val poolChunkSize = reader.readInt()
    if (poolType != RES_STRING_POOL_TYPE) {
      throw IllegalStateException("Expected Global String Pool at offset $poolStart")
    }

    val stringCount = reader.readInt()
    val styleCount = reader.readInt()
    val flags = reader.readInt()
    val oldStringsStart = reader.readInt()
    val oldStylesStart = reader.readInt()
    val isUtf8 = (flags and FLAG_UTF8) != 0

    val existingStrings = AxmlParser.parseStringPool(originalBytes, poolStart, poolHeaderSize, poolChunkSize)
    val updatedStrings = existingStrings.mapIndexed { index, oldVal ->
      editsByPoolIndex[index] ?: oldVal
    }

    // Preserve any style data at the tail of the global string pool
    val styleDataBytes = if (styleCount > 0 && oldStylesStart > 0 && oldStylesStart < poolChunkSize) {
      originalBytes.copyOfRange(poolStart + oldStylesStart, poolStart + poolChunkSize)
    } else {
      ByteArray(0)
    }

    // Re-encode string entries
    val encodedStringsStream = ByteArrayOutputStream()
    val newOffsets = IntArray(updatedStrings.size)
    for ((idx, str) in updatedStrings.withIndex()) {
      newOffsets[idx] = encodedStringsStream.size()
      if (isUtf8) {
        val utf8Bytes = str.toByteArray(StandardCharsets.UTF_8)
        writeLen8(encodedStringsStream, str.length)
        writeLen8(encodedStringsStream, utf8Bytes.size)
        encodedStringsStream.write(utf8Bytes)
        encodedStringsStream.write(0) // null terminator
      } else {
        val utf16Bytes = str.toByteArray(StandardCharsets.UTF_16LE)
        writeLen16(encodedStringsStream, str.length)
        encodedStringsStream.write(utf16Bytes)
        encodedStringsStream.write(0)
        encodedStringsStream.write(0)
      }
    }
    // Pad string data to 4-byte boundary
    while (encodedStringsStream.size() % 4 != 0) {
      encodedStringsStream.write(0)
    }
    val newStringData = encodedStringsStream.toByteArray()

    val offsetsTableBytes = (stringCount + styleCount) * 4
    val newStringsStart = poolHeaderSize + offsetsTableBytes
    val newStylesStart = if (styleCount > 0) newStringsStart + newStringData.size else 0
    val newPoolChunkSize = newStringsStart + newStringData.size + styleDataBytes.size

    val newPoolChunk = ByteArray(newPoolChunkSize)
    // Copy original pool header + style offsets table if any
    System.arraycopy(originalBytes, poolStart, newPoolChunk, 0, poolHeaderSize)
    // Write updated string offsets
    for (i in newOffsets.indices) {
      BinaryReader.writeIntLE(newPoolChunk, poolHeaderSize + i * 4, newOffsets[i])
    }
    if (styleCount > 0) {
      // Copy original style offsets array verbatim
      val styleOffsetsSrc = poolStart + poolHeaderSize + stringCount * 4
      System.arraycopy(originalBytes, styleOffsetsSrc, newPoolChunk, poolHeaderSize + stringCount * 4, styleCount * 4)
    }
    System.arraycopy(newStringData, 0, newPoolChunk, newStringsStart, newStringData.size)
    if (styleDataBytes.isNotEmpty()) {
      System.arraycopy(styleDataBytes, 0, newPoolChunk, newStylesStart, styleDataBytes.size)
    }

    // Update pool header fields
    BinaryReader.writeIntLE(newPoolChunk, 4, newPoolChunkSize)
    BinaryReader.writeIntLE(newPoolChunk, 20, newStringsStart)
    BinaryReader.writeIntLE(newPoolChunk, 24, newStylesStart)

    // Assemble final ARSC
    val tailStart = poolStart + poolChunkSize
    val tailSize = originalTableSize - tailStart
    val newTotalSize = tableHeaderSize + newPoolChunk.size + tailSize
    val out = ByteArray(newTotalSize)
    System.arraycopy(originalBytes, 0, out, 0, tableHeaderSize)
    BinaryReader.writeIntLE(out, 4, newTotalSize)
    System.arraycopy(newPoolChunk, 0, out, tableHeaderSize, newPoolChunk.size)
    System.arraycopy(originalBytes, tailStart, out, tableHeaderSize + newPoolChunk.size, tailSize)
    return out
  }

  private fun writeLen8(out: ByteArrayOutputStream, len: Int) {
    if (len >= 0x80) {
      out.write(((len ushr 8) and 0x7F) or 0x80)
      out.write(len and 0xFF)
    } else {
      out.write(len and 0x7F)
    }
  }

  private fun writeLen16(out: ByteArrayOutputStream, len: Int) {
    if (len >= 0x8000) {
      out.write((len ushr 16) and 0xFF)
      out.write(((len ushr 24) and 0x7F) or 0x80)
      out.write(len and 0xFF)
      out.write((len ushr 8) and 0xFF)
    } else {
      out.write(len and 0xFF)
      out.write((len ushr 8) and 0xFF)
    }
  }
}
