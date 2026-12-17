package com.saya.akan.lawan.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

class BinaryReader(
  private val data: ByteArray,
  private val littleEndian: Boolean = true,
) {
  var position: Int = 0

  val size: Int get() = data.size

  fun remaining(): Int = (data.size - position).coerceAtLeast(0)

  fun seek(pos: Int) {
    require(pos in 0..data.size) { "Seek out of bounds: $pos / ${data.size}" }
    position = pos
  }

  fun skip(bytes: Int) {
    seek(position + bytes)
  }

  fun readUByte(): Int {
    if (position >= data.size) throw IndexOutOfBoundsException("EOF at $position")
    return data[position++].toInt() and 0xFF
  }

  fun readUShort(): Int {
    if (position + 2 > data.size) throw IndexOutOfBoundsException("EOF reading u16 at $position")
    val b0 = data[position].toInt() and 0xFF
    val b1 = data[position + 1].toInt() and 0xFF
    position += 2
    return if (littleEndian) b0 or (b1 shl 8) else (b0 shl 8) or b1
  }

  fun readShort(): Short = readUShort().toShort()

  fun readInt(): Int {
    if (position + 4 > data.size) throw IndexOutOfBoundsException("EOF reading i32 at $position")
    val b0 = data[position].toInt() and 0xFF
    val b1 = data[position + 1].toInt() and 0xFF
    val b2 = data[position + 2].toInt() and 0xFF
    val b3 = data[position + 3].toInt() and 0xFF
    position += 4
    return if (littleEndian) {
      b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    } else {
      (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
    }
  }

  fun readUInt(): Long = readInt().toLong() and 0xFFFFFFFFL

  fun readLong(): Long {
    if (position + 8 > data.size) throw IndexOutOfBoundsException("EOF reading i64 at $position")
    val bb = ByteBuffer.wrap(data, position, 8)
      .order(if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
    position += 8
    return bb.long
  }

  fun readBytes(len: Int): ByteArray {
    if (len < 0 || position + len > data.size) {
      throw IndexOutOfBoundsException("EOF reading $len bytes at $position")
    }
    val out = data.copyOfRange(position, position + len)
    position += len
    return out
  }

  fun readUleb128(): Int {
    var result = 0
    var shift = 0
    while (true) {
      val b = readUByte()
      result = result or ((b and 0x7F) shl shift)
      if ((b and 0x80) == 0) break
      shift += 7
      if (shift > 35) throw IllegalArgumentException("Invalid ULEB128")
    }
    return result
  }

  fun readSleb128(): Int {
    var result = 0
    var shift = 0
    var b: Int
    do {
      b = readUByte()
      result = result or ((b and 0x7F) shl shift)
      shift += 7
    } while ((b and 0x80) != 0 && shift < 35)
    if ((b and 0x40) != 0 && shift < 32) {
      result = result or (-1 shl shift)
    }
    return result
  }

  fun readNullTerminatedAscii(offset: Int, maxLen: Int = 512): String {
    if (offset < 0 || offset >= data.size) return ""
    var end = offset
    val limit = (offset + maxLen).coerceAtMost(data.size)
    while (end < limit && data[end] != 0.toByte()) {
      end++
    }
    return String(data, offset, end - offset, Charsets.UTF_8)
  }

  companion object {
    fun writeIntLE(buf: ByteArray, offset: Int, value: Int) {
      buf[offset] = (value and 0xFF).toByte()
      buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
      buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
      buf[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    fun writeShortLE(buf: ByteArray, offset: Int, value: Int) {
      buf[offset] = (value and 0xFF).toByte()
      buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }
  }
}
