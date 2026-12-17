package com.saya.akan.lawan.feature_dex

import com.saya.akan.lawan.core.BinaryReader
import com.saya.akan.lawan.domain.DexClassInfo
import com.saya.akan.lawan.domain.DexFieldInfo
import com.saya.akan.lawan.domain.DexInfo
import com.saya.akan.lawan.domain.DexMethodInfo
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.Adler32

object DexParser {

  fun parse(fileName: String, bytes: ByteArray): DexInfo {
    if (bytes.size < 112) {
      throw IllegalArgumentException("File too small to be a valid DEX file (${bytes.size} bytes)")
    }
    val magic = String(bytes, 0, 8, StandardCharsets.US_ASCII)
    if (!magic.startsWith("dex\n")) {
      throw IllegalArgumentException("Invalid DEX magic header")
    }
    val version = magic.substring(4, 7)

    val reader = BinaryReader(bytes, littleEndian = true)
    reader.seek(8)
    val checksum = reader.readUInt()
    val sigBytes = reader.readBytes(20)
    val fileSize = reader.readInt()
    val headerSize = reader.readInt()
    reader.readInt() // endian_tag
    reader.readInt() // link_size
    reader.readInt() // link_off
    reader.readInt() // map_off
    val stringIdsSize = reader.readInt().coerceIn(0, 500_000)
    val stringIdsOff = reader.readInt()
    val typeIdsSize = reader.readInt().coerceIn(0, 200_000)
    val typeIdsOff = reader.readInt()
    val protoIdsSize = reader.readInt().coerceIn(0, 200_000)
    val protoIdsOff = reader.readInt()
    val fieldIdsSize = reader.readInt().coerceIn(0, 200_000)
    val fieldIdsOff = reader.readInt()
    val methodIdsSize = reader.readInt().coerceIn(0, 300_000)
    val methodIdsOff = reader.readInt()
    val classDefsSize = reader.readInt().coerceIn(0, 100_000)
    val classDefsOff = reader.readInt()

    // 1. Strings
    val strings = ArrayList<String>(stringIdsSize)
    for (i in 0 until stringIdsSize) {
      val pos = stringIdsOff + i * 4
      if (pos + 4 > bytes.size) break
      reader.seek(pos)
      val strDataOff = reader.readInt()
      if (strDataOff < 0 || strDataOff >= bytes.size) {
        strings.add("")
        continue
      }
      reader.seek(strDataOff)
      runCatching {
        reader.readUleb128() // utf16 size
        val sb = ByteArray(2048)
        var n = 0
        while (reader.position < bytes.size && n < sb.size) {
          val b = reader.readUByte()
          if (b == 0) break
          sb[n++] = b.toByte()
        }
        String(sb, 0, n, StandardCharsets.UTF_8)
      }.onSuccess { strings.add(it) }.onFailure { strings.add("") }
    }

    // 2. Types
    val types = ArrayList<String>(typeIdsSize)
    for (i in 0 until typeIdsSize) {
      val pos = typeIdsOff + i * 4
      if (pos + 4 > bytes.size) break
      reader.seek(pos)
      val descIdx = reader.readInt()
      types.add(strings.getOrNull(descIdx) ?: "Ljava/lang/Object;")
    }

    // 3. Protos
    data class Proto(val returnType: String, val params: List<String>)
    val protos = ArrayList<Proto>(protoIdsSize)
    for (i in 0 until protoIdsSize) {
      val pos = protoIdsOff + i * 12
      if (pos + 12 > bytes.size) break
      reader.seek(pos)
      reader.readInt() // shorty_idx
      val retTypeIdx = reader.readInt()
      val paramsOff = reader.readInt()
      val retType = types.getOrNull(retTypeIdx) ?: "V"
      val params = mutableListOf<String>()
      if (paramsOff > 0 && paramsOff + 4 <= bytes.size) {
        reader.seek(paramsOff)
        val pSize = reader.readInt().coerceIn(0, 64)
        for (p in 0 until pSize) {
          if (reader.position + 2 > bytes.size) break
          val tIdx = reader.readUShort()
          params.add(types.getOrNull(tIdx) ?: "Ljava/lang/Object;")
        }
      }
      protos.add(Proto(retType, params))
    }

    // 4. Fields
    data class RawField(val classType: String, val type: String, val name: String)
    val fields = ArrayList<RawField>(fieldIdsSize)
    for (i in 0 until fieldIdsSize) {
      val pos = fieldIdsOff + i * 8
      if (pos + 8 > bytes.size) break
      reader.seek(pos)
      val cIdx = reader.readUShort()
      val tIdx = reader.readUShort()
      val nIdx = reader.readInt()
      fields.add(
        RawField(
          classType = types.getOrNull(cIdx) ?: "",
          type = types.getOrNull(tIdx) ?: "I",
          name = strings.getOrNull(nIdx) ?: "field_$i",
        )
      )
    }

    // 5. Methods
    data class RawMethod(val classType: String, val protoIdx: Int, val name: String)
    val methods = ArrayList<RawMethod>(methodIdsSize)
    for (i in 0 until methodIdsSize) {
      val pos = methodIdsOff + i * 8
      if (pos + 8 > bytes.size) break
      reader.seek(pos)
      val cIdx = reader.readUShort()
      val pIdx = reader.readUShort()
      val nIdx = reader.readInt()
      methods.add(
        RawMethod(
          classType = types.getOrNull(cIdx) ?: "",
          protoIdx = pIdx,
          name = strings.getOrNull(nIdx) ?: "method_$i",
        )
      )
    }

    // 6. Class Defs (limit initial deep disassembly safely to 1500 classes for instant UI responsiveness)
    val classes = ArrayList<DexClassInfo>(classDefsSize.coerceAtMost(1500))
    for (i in 0 until classDefsSize.coerceAtMost(1500)) {
      val pos = classDefsOff + i * 32
      if (pos + 32 > bytes.size) break
      reader.seek(pos)
      val classIdx = reader.readInt()
      val accessFlags = reader.readInt()
      val superIdx = reader.readInt()
      reader.readInt() // interfaces_off
      val sourceFileIdx = reader.readInt()
      reader.readInt() // annotations_off
      val classDataOff = reader.readInt()
      reader.readInt() // static_values_off

      val descriptor = types.getOrNull(classIdx) ?: "LUnknown;"
      val superDesc = if (superIdx >= 0) types.getOrNull(superIdx) ?: "Ljava/lang/Object;" else "Ljava/lang/Object;"
      val sourceFile = if (sourceFileIdx >= 0) strings.getOrNull(sourceFileIdx) else null

      val classFields = mutableListOf<DexFieldInfo>()
      val classMethods = mutableListOf<DexMethodInfo>()

      if (classDataOff > 0 && classDataOff < bytes.size) {
        reader.seek(classDataOff)
        runCatching {
          val staticFieldsCount = reader.readUleb128().coerceIn(0, 5000)
          val instanceFieldsCount = reader.readUleb128().coerceIn(0, 5000)
          val directMethodsCount = reader.readUleb128().coerceIn(0, 5000)
          val virtualMethodsCount = reader.readUleb128().coerceIn(0, 5000)

          var fieldIdx = 0
          repeat(staticFieldsCount) {
            fieldIdx += reader.readUleb128()
            val fFlags = reader.readUleb128()
            fields.getOrNull(fieldIdx)?.let { rf ->
              classFields.add(DexFieldInfo(rf.name, rf.type, fFlags, formatAccessFlags(fFlags), isStatic = true))
            }
          }
          fieldIdx = 0
          repeat(instanceFieldsCount) {
            fieldIdx += reader.readUleb128()
            val fFlags = reader.readUleb128()
            fields.getOrNull(fieldIdx)?.let { rf ->
              classFields.add(DexFieldInfo(rf.name, rf.type, fFlags, formatAccessFlags(fFlags), isStatic = false))
            }
          }

          var methodIdx = 0
          repeat(directMethodsCount) {
            methodIdx += reader.readUleb128()
            val mFlags = reader.readUleb128()
            val codeOff = reader.readUleb128()
            methods.getOrNull(methodIdx)?.let { rm ->
              val proto = protos.getOrNull(rm.protoIdx)
              val savedPos = reader.position
              val (regs, insnsCount, smali) = disassembleMethod(
                bytes, codeOff, descriptor, rm.name, proto?.params ?: emptyList(),
                proto?.returnType ?: "V", mFlags, strings, types, methods.map { "${it.classType}->${it.name}" },
                protos.map { "(${it.params.joinToString("")})${it.returnType}" },
                methods.map { it.protoIdx },
              )
              reader.seek(savedPos)
              classMethods.add(
                DexMethodInfo(
                  methodIndex = methodIdx,
                  name = rm.name,
                  returnType = proto?.returnType ?: "V",
                  parameters = proto?.params ?: emptyList(),
                  accessFlags = mFlags,
                  accessFlagsText = formatAccessFlags(mFlags),
                  isDirect = true,
                  registerCount = regs,
                  insnsSize = insnsCount,
                  smaliCode = smali,
                )
              )
            }
          }

          methodIdx = 0
          repeat(virtualMethodsCount) {
            methodIdx += reader.readUleb128()
            val mFlags = reader.readUleb128()
            val codeOff = reader.readUleb128()
            methods.getOrNull(methodIdx)?.let { rm ->
              val proto = protos.getOrNull(rm.protoIdx)
              val savedPos = reader.position
              val (regs, insnsCount, smali) = disassembleMethod(
                bytes, codeOff, descriptor, rm.name, proto?.params ?: emptyList(),
                proto?.returnType ?: "V", mFlags, strings, types, methods.map { "${it.classType}->${it.name}" },
                protos.map { "(${it.params.joinToString("")})${it.returnType}" },
                methods.map { it.protoIdx },
              )
              reader.seek(savedPos)
              classMethods.add(
                DexMethodInfo(
                  methodIndex = methodIdx,
                  name = rm.name,
                  returnType = proto?.returnType ?: "V",
                  parameters = proto?.params ?: emptyList(),
                  accessFlags = mFlags,
                  accessFlagsText = formatAccessFlags(mFlags),
                  isDirect = false,
                  registerCount = regs,
                  insnsSize = insnsCount,
                  smaliCode = smali,
                )
              )
            }
          }
        }
      }

      classes.add(
        DexClassInfo(
          className = descriptorToReadable(descriptor),
          descriptor = descriptor,
          superClass = superDesc,
          sourceFile = sourceFile,
          accessFlagsText = formatAccessFlags(accessFlags),
          fields = classFields,
          methods = classMethods,
        )
      )
    }

    return DexInfo(
      fileName = fileName,
      version = version,
      fileSize = fileSize,
      checksumHex = "0x${checksum.toString(16).padStart(8, '0').uppercase()}",
      signatureSha1Hex = sigBytes.joinToString("") { "%02x".format(it) },
      stringCount = stringIdsSize,
      typeCount = typeIdsSize,
      protoCount = protoIdsSize,
      fieldCount = fieldIdsSize,
      methodCount = methodIdsSize,
      classCount = classDefsSize,
      strings = strings,
      classes = classes,
    )
  }

  private fun disassembleMethod(
    bytes: ByteArray,
    codeOff: Int,
    ownerDescriptor: String,
    methodName: String,
    params: List<String>,
    returnType: String,
    accessFlags: Int,
    strings: List<String>,
    types: List<String>,
    methodNames: List<String>,
    protoSigs: List<String>,
    methodProtoIndices: List<Int>,
  ): Triple<Int, Int, String> {
    val sig = "${formatAccessFlags(accessFlags)} $methodName(${params.joinToString("")})$returnType".trim()
    if (codeOff <= 0 || codeOff + 16 > bytes.size) {
      return Triple(0, 0, ".method $sig\n    # abstract or native method (no code_item)\n.end method")
    }
    val reader = BinaryReader(bytes, littleEndian = true)
    reader.seek(codeOff)
    val registersSize = reader.readUShort()
    val insSize = reader.readUShort()
    reader.readUShort() // outsSize
    reader.readUShort() // triesSize
    reader.readInt() // debugInfoOff
    val insnsSize = reader.readInt().coerceIn(0, 16_384)
    val locals = (registersSize - insSize).coerceAtLeast(0)

    val insns = IntArray(insnsSize)
    for (i in 0 until insnsSize) {
      if (reader.position + 2 > bytes.size) break
      insns[i] = reader.readUShort()
    }

    val sb = StringBuilder()
    sb.append(".class public ").append(ownerDescriptor).append("\n")
    sb.append(".method ").append(sig).append("\n")
    sb.append("    .locals ").append(locals).append("\n\n")

    var pc = 0
    while (pc < insns.size) {
      val unit = insns[pc]
      val op = unit and 0xFF
      val linePrefix = "    "
      when (op) {
        0x00 -> { sb.append(linePrefix).append("nop\n"); pc += 1 }
        0x01 -> {
          val vA = (unit ushr 8) and 0xF
          val vB = (unit ushr 12) and 0xF
          sb.append(linePrefix).append("move v$vA, v$vB\n"); pc += 1
        }
        0x0A, 0x0C -> {
          val vA = (unit ushr 8) and 0xFF
          val name = if (op == 0x0A) "move-result" else "move-result-object"
          sb.append(linePrefix).append("$name v$vA\n"); pc += 1
        }
        0x0E -> { sb.append(linePrefix).append("return-void\n"); pc += 1 }
        0x0F -> { sb.append(linePrefix).append("return v${(unit ushr 8) and 0xFF}\n"); pc += 1 }
        0x11 -> { sb.append(linePrefix).append("return-object v${(unit ushr 8) and 0xFF}\n"); pc += 1 }
        0x12 -> {
          val vA = (unit ushr 8) and 0xF
          val lit = ((unit ushr 12) and 0xF).let { if (it >= 8) it - 16 else it }
          sb.append(linePrefix).append("const/4 v$vA, 0x${lit.toString(16)}\n"); pc += 1
        }
        0x13 -> {
          val vA = (unit ushr 8) and 0xFF
          val lit = insns.getOrElse(pc + 1) { 0 }.toShort()
          sb.append(linePrefix).append("const/16 v$vA, $lit\n"); pc += 2
        }
        0x1A -> {
          val vA = (unit ushr 8) and 0xFF
          val strIdx = insns.getOrElse(pc + 1) { 0 }
          val strVal = strings.getOrNull(strIdx)?.replace("\"", "\\\"") ?: ""
          sb.append(linePrefix).append("const-string v$vA, \"$strVal\"\n"); pc += 2
        }
        0x1B -> {
          val vA = (unit ushr 8) and 0xFF
          val lo = insns.getOrElse(pc + 1) { 0 }
          val hi = insns.getOrElse(pc + 2) { 0 }
          val strIdx = lo or (hi shl 16)
          val strVal = strings.getOrNull(strIdx)?.replace("\"", "\\\"") ?: ""
          sb.append(linePrefix).append("const-string/jumbo v$vA, \"$strVal\"\n"); pc += 3
        }
        0x22 -> {
          val vA = (unit ushr 8) and 0xFF
          val typeIdx = insns.getOrElse(pc + 1) { 0 }
          val t = types.getOrNull(typeIdx) ?: "Ljava/lang/Object;"
          sb.append(linePrefix).append("new-instance v$vA, $t\n"); pc += 2
        }
        0x28 -> {
          val off = ((unit ushr 8) and 0xFF).toByte().toInt()
          sb.append(linePrefix).append("goto :pc_${pc + off}\n"); pc += 1
        }
        in 0x6E..0x72 -> {
          val opName = when (op) {
            0x6E -> "invoke-virtual"
            0x6F -> "invoke-super"
            0x70 -> "invoke-direct"
            0x71 -> "invoke-static"
            else -> "invoke-interface"
          }
          val argCount = (unit ushr 12) and 0xF
          val mIdx = insns.getOrElse(pc + 1) { 0 }
          val regsWord = insns.getOrElse(pc + 2) { 0 }
          val regs = mutableListOf<String>()
          if (argCount >= 1) regs.add("v${regsWord and 0xF}")
          if (argCount >= 2) regs.add("v${(regsWord ushr 4) and 0xF}")
          if (argCount >= 3) regs.add("v${(regsWord ushr 8) and 0xF}")
          if (argCount >= 4) regs.add("v${(regsWord ushr 12) and 0xF}")
          if (argCount >= 5) regs.add("v${(unit ushr 8) and 0xF}")
          val mName = methodNames.getOrNull(mIdx) ?: "m#$mIdx"
          val pSig = methodProtoIndices.getOrNull(mIdx)?.let { protoSigs.getOrNull(it) } ?: "()V"
          sb.append(linePrefix).append("$opName {${regs.joinToString(", ")}}, $mName$pSig\n")
          pc += 3
        }
        else -> {
          sb.append(linePrefix).append("# opcode 0x${op.toString(16).padStart(2, '0')} (raw=0x${unit.toString(16).padStart(4, '0')})\n")
          pc += 1
        }
      }
    }
    sb.append(".end method")
    return Triple(registersSize, insnsSize, sb.toString())
  }

  /**
   * Updates DEX header SHA-1 signature (bytes 12..31) and Adler32 checksum (bytes 8..11)
   * after modifying any DEX payload bytes.
   */
  fun fixDexChecksumAndSignature(dexBytes: ByteArray): ByteArray {
    if (dexBytes.size < 32) return dexBytes
    val copy = dexBytes.copyOf()
    val sha1 = MessageDigest.getInstance("SHA-1").apply {
      update(copy, 32, copy.size - 32)
    }.digest()
    System.arraycopy(sha1, 0, copy, 12, 20)

    val adler = Adler32().apply {
      update(copy, 12, copy.size - 12)
    }.value
    BinaryReader.writeIntLE(copy, 8, adler.toInt())
    return copy
  }

  private fun descriptorToReadable(desc: String): String {
    if (!desc.startsWith("L") || !desc.endsWith(";")) return desc
    return desc.substring(1, desc.length - 1).replace('/', '.')
  }

  private fun formatAccessFlags(flags: Int): String {
    val parts = mutableListOf<String>()
    if ((flags and 0x0001) != 0) parts.add("public")
    if ((flags and 0x0002) != 0) parts.add("private")
    if ((flags and 0x0004) != 0) parts.add("protected")
    if ((flags and 0x0008) != 0) parts.add("static")
    if ((flags and 0x0010) != 0) parts.add("final")
    if ((flags and 0x0200) != 0) parts.add("interface")
    if ((flags and 0x0400) != 0) parts.add("abstract")
    if ((flags and 0x10000) != 0) parts.add("constructor")
    return parts.joinToString(" ").ifBlank { "package-private" }
  }
}
