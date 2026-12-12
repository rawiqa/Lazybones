package com.example.protocols

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Lightweight Protobuf wire codec for Android TV Remote Service v2 varint-framed messages.
 */
object ProtoWire {

    data class Field(val number: Int, val wireType: Int, val varint: Long = 0L, val bytes: ByteArray = ByteArray(0))

    class Writer {
        private val out = ByteArrayOutputStream()

        fun writeVarintField(fieldNumber: Int, value: Long) {
            writeTag(fieldNumber, 0)
            writeRawVarint(value)
        }

        fun writeInt32Field(fieldNumber: Int, value: Int) {
            writeVarintField(fieldNumber, value.toLong())
        }

        fun writeBoolField(fieldNumber: Int, value: Boolean) {
            writeVarintField(fieldNumber, if (value) 1L else 0L)
        }

        fun writeBytesField(fieldNumber: Int, value: ByteArray) {
            writeTag(fieldNumber, 2)
            writeRawVarint(value.size.toLong())
            out.write(value)
        }

        fun writeStringField(fieldNumber: Int, value: String) {
            writeBytesField(fieldNumber, value.toByteArray(Charsets.UTF_8))
        }

        fun writeMessageField(fieldNumber: Int, block: Writer.() -> Unit) {
            val nested = Writer().apply(block).toByteArray()
            writeBytesField(fieldNumber, nested)
        }

        fun toByteArray(): ByteArray = out.toByteArray()

        private fun writeTag(fieldNumber: Int, wireType: Int) {
            writeRawVarint(((fieldNumber shl 3) or wireType).toLong())
        }

        private fun writeRawVarint(v: Long) {
            var value = v
            while ((value and 0x7FL.inv()) != 0L) {
                out.write(((value.toInt() and 0x7F) or 0x80))
                value = value ushr 7
            }
            out.write(value.toInt() and 0x7F)
        }
    }

    fun writeFramedMessage(output: OutputStream, payload: ByteArray) {
        val frame = ByteArrayOutputStream()
        var len = payload.size
        while ((len and 0x7F.inv()) != 0) {
            frame.write((len and 0x7F) or 0x80)
            len = len ushr 7
        }
        frame.write(len and 0x7F)
        frame.write(payload)
        output.write(frame.toByteArray())
        output.flush()
    }

    fun readFramedMessage(input: InputStream): ByteArray {
        var length = 0
        var shift = 0
        while (true) {
            val b = input.read()
            if (b == -1) throw EOFException("Stream closed")
            length = length or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
            if (shift > 28) throw IllegalStateException("Malformed varint length")
        }
        if (length < 0 || length > 1_048_576) {
            throw IllegalStateException("Invalid frame size: $length")
        }
        val buf = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(buf, offset, length - offset)
            if (read == -1) throw EOFException("Unexpected EOF while reading frame")
            offset += read
        }
        return buf
    }

    fun decodeFields(data: ByteArray): List<Field> {
        val result = mutableListOf<Field>()
        var pos = 0
        while (pos < data.size) {
            val (tag, nextPos) = readVarint(data, pos)
            pos = nextPos
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07L).toInt()
            when (wireType) {
                0 -> {
                    val (v, p) = readVarint(data, pos)
                    pos = p
                    result += Field(fieldNumber, wireType, varint = v)
                }
                1 -> {
                    pos += 8
                    result += Field(fieldNumber, wireType)
                }
                2 -> {
                    val (len, p) = readVarint(data, pos)
                    pos = p
                    val end = (pos + len.toInt()).coerceAtMost(data.size)
                    result += Field(fieldNumber, wireType, bytes = data.copyOfRange(pos, end))
                    pos = end
                }
                5 -> {
                    pos += 4
                    result += Field(fieldNumber, wireType)
                }
                else -> return result
            }
        }
        return result
    }

    private fun readVarint(data: ByteArray, start: Int): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var pos = start
        while (pos < data.size) {
            val b = data[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return result to pos
            shift += 7
            if (shift > 63) break
        }
        return result to pos
    }
}
