package com.saya.akan.lawan.feature_dex

import com.saya.akan.lawan.core.BinaryReader
import com.saya.akan.lawan.domain.ElfInfo
import com.saya.akan.lawan.domain.ElfSectionInfo
import com.saya.akan.lawan.domain.ElfStringEntry
import java.nio.charset.StandardCharsets

object ElfParser {

  fun parse(fileName: String, bytes: ByteArray): ElfInfo {
    if (bytes.size < 52 || bytes[0] != 0x7F.toByte() || bytes[1] != 'E'.code.toByte() ||
      bytes[2] != 'L'.code.toByte() || bytes[3] != 'F'.code.toByte()
    ) {
      throw IllegalArgumentException("Invalid ELF magic header (expected 0x7F 'E' 'L' 'F')")
    }

    val eiClass = bytes[4].toInt() and 0xFF
    val is64Bit = when (eiClass) {
      1 -> false
      2 -> true
      else -> throw IllegalArgumentException("Unknown ELF class: $eiClass")
    }
    val eiData = bytes[5].toInt() and 0xFF
    val littleEndian = eiData != 2
    val endianText = if (littleEndian) "Little Endian (LSB)" else "Big Endian (MSB)"

    val reader = BinaryReader(bytes, littleEndian = littleEndian)
    reader.seek(16)
    val eType = reader.readUShort()
    val eMachine = reader.readUShort()
    reader.readInt() // e_version

    val entryPoint: Long
    val phOff: Long
    val shOff: Long
    val phNum: Int
    val shEntSize: Int
    val shNum: Int
    val shStrNdx: Int

    if (is64Bit) {
      if (bytes.size < 64) throw IllegalArgumentException("Truncated ELF64 header")
      entryPoint = reader.readLong()
      phOff = reader.readLong()
      shOff = reader.readLong()
      reader.readInt() // e_flags
      reader.readUShort() // e_ehsize
      reader.readUShort() // e_phentsize
      phNum = reader.readUShort()
      shEntSize = reader.readUShort()
      shNum = reader.readUShort()
      shStrNdx = reader.readUShort()
    } else {
      entryPoint = reader.readUInt()
      phOff = reader.readUInt()
      shOff = reader.readUInt()
      reader.readInt() // e_flags
      reader.readUShort() // e_ehsize
      reader.readUShort() // e_phentsize
      phNum = reader.readUShort()
      shEntSize = reader.readUShort()
      shNum = reader.readUShort()
      shStrNdx = reader.readUShort()
    }

    // Read section header string table offset first
    var shstrtabOffset = 0L
    var shstrtabSize = 0L
    if (shOff > 0 && shStrNdx < shNum && shEntSize >= (if (is64Bit) 64 else 40)) {
      val strSecPos = (shOff + shStrNdx.toLong() * shEntSize).toInt()
      if (strSecPos + shEntSize <= bytes.size) {
        reader.seek(strSecPos + if (is64Bit) 24 else 16)
        shstrtabOffset = if (is64Bit) reader.readLong() else reader.readUInt()
        shstrtabSize = if (is64Bit) reader.readLong() else reader.readUInt()
      }
    }

    val sections = mutableListOf<ElfSectionInfo>()
    val editableStrings = mutableListOf<ElfStringEntry>()
    val dynamicSymbols = mutableListOf<String>()

    var dynstrOffset = -1L
    var dynstrSize = 0L

    for (i in 0 until shNum.coerceAtMost(128)) {
      val secPos = (shOff + i.toLong() * shEntSize).toInt()
      if (secPos < 0 || secPos + shEntSize > bytes.size) break
      reader.seek(secPos)
      val shNameOff = reader.readInt()
      val shType = reader.readInt()
      val shFlags = if (is64Bit) reader.readLong() else reader.readUInt()
      if (is64Bit) reader.readLong() else reader.readUInt() // sh_addr
      val secOffset = if (is64Bit) reader.readLong() else reader.readUInt()
      val secSize = if (is64Bit) reader.readLong() else reader.readUInt()

      val secName = if (shstrtabOffset > 0 && shstrtabOffset + shNameOff < bytes.size) {
        reader.readNullTerminatedAscii((shstrtabOffset + shNameOff).toInt())
      } else {
        "section_$i"
      }

      if (secName == ".dynstr") {
        dynstrOffset = secOffset
        dynstrSize = secSize
      }

      sections.add(
        ElfSectionInfo(
          index = i,
          name = secName.ifBlank { "<null>" },
          typeName = sectionTypeName(shType),
          offset = secOffset,
          size = secSize,
          flagsText = sectionFlagsText(shFlags),
          indonesianExplanation = explainSectionIndonesian(secName),
        )
      )

      // Extract editable null-terminated strings from .rodata and .dynstr
      if ((secName == ".rodata" || secName == ".dynstr") && secOffset > 0 && secOffset + secSize <= bytes.size) {
        extractPrintableStrings(bytes, secName, secOffset.toInt(), secSize.toInt(), editableStrings)
      }
    }

    if (dynstrOffset > 0 && dynstrOffset + dynstrSize <= bytes.size) {
      var cursor = dynstrOffset.toInt() + 1
      val end = (dynstrOffset + dynstrSize).toInt().coerceAtMost(bytes.size)
      while (cursor < end && dynamicSymbols.size < 250) {
        val sym = reader.readNullTerminatedAscii(cursor, 256)
        if (sym.isNotBlank()) dynamicSymbols.add(sym)
        cursor += sym.toByteArray(StandardCharsets.UTF_8).size + 1
      }
    }

    return ElfInfo(
      fileName = fileName,
      is64Bit = is64Bit,
      endianness = endianText,
      machineArch = machineName(eMachine),
      elfType = elfTypeName(eType),
      entryPointHex = "0x${entryPoint.toULong().toString(16)}",
      programHeaderCount = phNum,
      sectionHeaderCount = shNum,
      sections = sections,
      dynamicSymbols = dynamicSymbols,
      editableStrings = editableStrings.take(200),
    )
  }

  /**
   * Safely patches a string at an exact file offset inside .rodata or .dynstr without changing section sizes
   * (zero-pads remainder if shorter; rejects if longer to prevent breaking ELF offsets).
   */
  fun patchFixedLengthString(
    elfBytes: ByteArray,
    fileOffset: Long,
    maxByteLength: Int,
    newString: String,
  ): ByteArray {
    val newUtf8 = newString.toByteArray(StandardCharsets.UTF_8)
    require(newUtf8.size <= maxByteLength) {
      "Teks baru (${newUtf8.size} byte) melebihi panjang slot asli ($maxByteLength byte). Agar offset ELF tidak rusak, panjang tidak boleh melebihi slot."
    }
    val off = fileOffset.toInt()
    require(off >= 0 && off + maxByteLength <= elfBytes.size) { "Offset di luar batas file ELF" }
    val out = elfBytes.copyOf()
    for (i in 0 until maxByteLength) {
      out[off + i] = if (i < newUtf8.size) newUtf8[i] else 0
    }
    return out
  }

  private fun extractPrintableStrings(
    bytes: ByteArray,
    sectionName: String,
    start: Int,
    size: Int,
    out: MutableList<ElfStringEntry>,
  ) {
    val end = (start + size).coerceAtMost(bytes.size)
    var i = start
    while (i < end && out.size < 200) {
      if (bytes[i] in 0x20..0x7E) {
        val strStart = i
        while (i < end && bytes[i] in 0x20..0x7E) i++
        val len = i - strStart
        if (len >= 4 && i < end && bytes[i] == 0.toByte()) {
          val value = String(bytes, strStart, len, StandardCharsets.UTF_8)
          out.add(ElfStringEntry(sectionName, strStart.toLong(), len, value))
        }
      }
      i++
    }
  }

  private fun machineName(eMachine: Int): String = when (eMachine) {
    3 -> "x86 (EM_386)"
    40 -> "ARM 32-bit (armeabi-v7a)"
    62 -> "x86_64 (AMD64)"
    183 -> "ARM64 / AArch64 (arm64-v8a)"
    243 -> "RISC-V"
    else -> "Machine #$eMachine"
  }

  private fun elfTypeName(eType: Int): String = when (eType) {
    1 -> "ET_REL (Relocatable)"
    2 -> "ET_EXEC (Executable)"
    3 -> "ET_DYN (Shared Object .so)"
    4 -> "ET_CORE (Core Dump)"
    else -> "Type #$eType"
  }

  private fun sectionTypeName(shType: Int): String = when (shType) {
    0 -> "SHT_NULL"
    1 -> "SHT_PROGBITS"
    2 -> "SHT_SYMTAB"
    3 -> "SHT_STRTAB"
    4 -> "SHT_RELA"
    6 -> "SHT_DYNAMIC"
    8 -> "SHT_NOBITS"
    11 -> "SHT_DYNSYM"
    else -> "0x${shType.toString(16)}"
  }

  private fun sectionFlagsText(flags: Long): String = buildString {
    if ((flags and 0x1L) != 0L) append("W")
    if ((flags and 0x2L) != 0L) append("A")
    if ((flags and 0x4L) != 0L) append("X")
  }.ifBlank { "-" }

  private fun explainSectionIndonesian(name: String): String = when (name) {
    ".text" -> "Berisi instruksi mesin (kode biner ARM64/x86) yang dieksekusi prosesor. Edit hanya via Hex dengan panjang instruksi identik (misal NOP)."
    ".rodata" -> "Read-Only Data: menyimpan string konstanta dan tabel tetap. Aman diedit selama panjang byte teks baru <= panjang asli."
    ".data" -> "Data global yang sudah diinisialisasi dan dapat berubah saat runtime."
    ".bss" -> "Variabel global tanpa nilai awal (ukuran 0 di file, dialokasikan di RAM)."
    ".dynsym" -> "Tabel simbol dinamis (fungsi JNI seperti Java_com_... yang diekspor ke Android/Dalvik)."
    ".dynstr" -> "Tabel string untuk nama fungsi dan library dinamis. Mengubah nama simbol tanpa update hash/relokasi akan memutus pemanggilan JNI."
    ".plt", ".got", ".got.plt" -> "Procedure Linkage Table / Global Offset Table untuk resolusi pemanggilan fungsi eksternal."
    ".shstrtab" -> "Menyimpan nama-nama section header ELF."
    else -> "Section biner ELF standar ($name)."
  }
}
