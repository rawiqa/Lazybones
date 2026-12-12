package com.example

import com.example.protocols.ProtoWire
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class ProtoWireTest {

    @Test
    fun varint_multiByteValues_roundTrip() {
        val payload = ProtoWire.Writer().apply {
            writeVarintField(1, 300L)
            writeVarintField(2, 1L shl 40)
            writeVarintField(3, 0L)
        }.toByteArray()
        val fields = ProtoWire.decodeFields(payload)
        assertEquals(300L, fields.first { it.number == 1 }.varint)
        assertEquals(1L shl 40, fields.first { it.number == 2 }.varint)
        assertEquals(0L, fields.first { it.number == 3 }.varint)
    }

    @Test
    fun varint_300_hasStandardEncoding() {
        // Поле 1, wire type 0 -> тег 0x08; 300 = 0xAC 0x02
        val payload = ProtoWire.Writer().apply { writeVarintField(1, 300L) }.toByteArray()
        assertArrayEquals(byteArrayOf(0x08, 0xAC.toByte(), 0x02), payload)
    }

    @Test
    fun boolAndBytesFields_roundTrip() {
        val blob = ByteArray(5) { (it * 3).toByte() }
        val payload = ProtoWire.Writer().apply {
            writeBoolField(1, true)
            writeBoolField(2, false)
            writeBytesField(3, blob)
        }.toByteArray()
        val fields = ProtoWire.decodeFields(payload)
        assertEquals(1L, fields.first { it.number == 1 }.varint)
        assertEquals(0L, fields.first { it.number == 2 }.varint)
        assertArrayEquals(blob, fields.first { it.number == 3 }.bytes)
    }

    @Test
    fun repeatedFields_keepOrder() {
        val payload = ProtoWire.Writer().apply {
            writeStringField(1, "a")
            writeStringField(1, "b")
            writeStringField(1, "c")
        }.toByteArray()
        val values = ProtoWire.decodeFields(payload).filter { it.number == 1 }.map { it.bytes.toString(Charsets.UTF_8) }
        assertEquals(listOf("a", "b", "c"), values)
    }

    @Test
    fun framedMessages_longPayload_andSequentialRead() {
        val big = ByteArray(1000) { (it % 251).toByte() }
        val small = byteArrayOf(1, 2, 3)
        val out = ByteArrayOutputStream()
        ProtoWire.writeFramedMessage(out, big)
        ProtoWire.writeFramedMessage(out, small)
        val input = ByteArrayInputStream(out.toByteArray())
        assertArrayEquals(big, ProtoWire.readFramedMessage(input))
        assertArrayEquals(small, ProtoWire.readFramedMessage(input))
    }

    @Test
    fun nestedMessage_roundTrip() {
        val payload = ProtoWire.Writer().apply {
            writeMessageField(1) {
                writeMessageField(2) { writeStringField(3, "deep") }
            }
        }.toByteArray()
        val l1 = ProtoWire.decodeFields(ProtoWire.decodeFields(payload).first { it.number == 1 }.bytes)
        val l2 = ProtoWire.decodeFields(l1.first { it.number == 2 }.bytes)
        assertEquals("deep", l2.first { it.number == 3 }.bytes.toString(Charsets.UTF_8))
    }
}
