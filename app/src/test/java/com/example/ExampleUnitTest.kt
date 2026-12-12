package com.example

import com.example.protocols.AndroidTvKeyStore
import com.example.protocols.ProtoWire
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class ExampleUnitTest {

    @Test
    fun protoWire_roundTrip_framedMessage() {
        val payload = ProtoWire.Writer().apply {
            writeInt32Field(1, 2)
            writeInt32Field(2, 200)
            writeMessageField(10) {
                writeStringField(1, "Lazybones")
                writeStringField(2, "Pixel")
            }
        }.toByteArray()

        val out = ByteArrayOutputStream()
        ProtoWire.writeFramedMessage(out, payload)

        val decodedFrame = ProtoWire.readFramedMessage(ByteArrayInputStream(out.toByteArray()))
        assertArrayEquals(payload, decodedFrame)

        val fields = ProtoWire.decodeFields(decodedFrame)
        assertEquals(2L, fields.first { it.number == 1 }.varint)
        assertEquals(200L, fields.first { it.number == 2 }.varint)
        val reqFields = ProtoWire.decodeFields(fields.first { it.number == 10 }.bytes)
        assertEquals("Lazybones", reqFields.first { it.number == 1 }.bytes.toString(Charsets.UTF_8))
        assertEquals("Pixel", reqFields.first { it.number == 2 }.bytes.toString(Charsets.UTF_8))
    }

    @Test
    fun androidTvKeyStore_generatesValidX509CertificateAndSecretHash() {
        val ks = AndroidTvKeyStore(context = null)
        val identity = ks.getOrCreateIdentity()
        assertNotNull(identity.privateKey)
        assertNotNull(identity.certificate)
        assertTrue(identity.certificate.subjectX500Principal.name.contains("Lazybones"))

        val hash = ks.computePairingSecretHash(
            clientCert = identity.certificate,
            serverCert = identity.certificate,
            nonceBytes = byteArrayOf(0x12, 0x34)
        )
        assertEquals(32, hash.size)
    }
}
