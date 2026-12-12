package com.example

import com.example.protocols.AndroidTvKeyStore
import com.example.security.AesGcmSecretCipher
import com.example.security.CertificatePinStore
import com.example.security.InMemoryPinStorage
import com.example.security.PinningTrustManager
import com.example.security.TlsPinMismatchException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class SecurityTest {

    private fun newCert(): X509Certificate = AndroidTvKeyStore(context = null).getOrCreateIdentity().certificate

    private fun softwareKey(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    // ---------- Шифрование секретов ----------

    @Test
    fun cipher_roundTrip_andNotPlaintext() {
        val key = softwareKey()
        val cipher = AesGcmSecretCipher { key }
        val encrypted = cipher.encrypt("client-key-123")
        assertTrue(encrypted.startsWith("enc1:"))
        assertFalse(encrypted.contains("client-key-123"))
        assertEquals("client-key-123", cipher.decrypt(encrypted))
    }

    @Test
    fun cipher_sameInputGivesDifferentCiphertext() {
        val key = softwareKey()
        val cipher = AesGcmSecretCipher { key }
        assertNotEquals(cipher.encrypt("token"), cipher.encrypt("token"))
    }

    @Test
    fun cipher_legacyPlaintextPassesThrough() {
        val cipher = AesGcmSecretCipher { softwareKey() }
        assertEquals("old-plain-token", cipher.decrypt("old-plain-token"))
    }

    @Test
    fun cipher_tamperedOrForeignKeyFails() {
        val cipher = AesGcmSecretCipher { softwareKey() }
        val encrypted = cipher.encrypt("secret")
        val last = encrypted.last()
        val tampered = encrypted.dropLast(1) + (if (last == '0') '1' else '0')
        try {
            cipher.decrypt(tampered)
            fail("Ожидалась ошибка проверки подлинности")
        } catch (expected: Exception) {
            // ok
        }
        val otherKeyCipher = AesGcmSecretCipher { softwareKey() }
        try {
            otherKeyCipher.decrypt(encrypted)
            fail("Расшифровка чужим ключом должна не удаваться")
        } catch (expected: Exception) {
            // ok
        }
    }

    @Test
    fun randomPassword_hasRequestedLengthAndVaries() {
        val a = AesGcmSecretCipher.randomPassword(32)
        val b = AesGcmSecretCipher.randomPassword(32)
        assertEquals(32, a.length)
        assertNotEquals(a, b)
    }

    // ---------- Закрепление сертификатов (TOFU) ----------

    @Test
    fun pinStore_firstUsePins_sameCertMatches_otherMismatches() {
        val store = CertificatePinStore(InMemoryPinStorage())
        val tv = newCert()
        assertEquals(CertificatePinStore.Result.PINNED_FIRST_USE, store.verifyOrPin("192.168.0.87:6466", tv))
        assertEquals(CertificatePinStore.Result.MATCH, store.verifyOrPin("192.168.0.87:6466", tv))
        assertEquals(CertificatePinStore.Result.MISMATCH, store.verifyOrPin("192.168.0.87:6466", newCert()))
    }

    @Test
    fun pinStore_keysAreIndependent() {
        val store = CertificatePinStore(InMemoryPinStorage())
        store.verifyOrPin("192.168.0.10", newCert())
        assertEquals(CertificatePinStore.Result.PINNED_FIRST_USE, store.verifyOrPin("192.168.0.11", newCert()))
    }

    @Test
    fun pinStore_forgetHost_removesAllPortsOfThatHostOnly() {
        val storage = InMemoryPinStorage()
        val store = CertificatePinStore(storage)
        store.verifyOrPin("192.168.0.87:6466", newCert())
        store.verifyOrPin("192.168.0.87:6467", newCert())
        store.verifyOrPin("192.168.0.870:6466", newCert())
        store.forgetHost("192.168.0.87")
        assertNull(storage.get("192.168.0.87:6466"))
        assertNull(storage.get("192.168.0.87:6467"))
        assertEquals(setOf("192.168.0.870:6466"), storage.keys())
    }

    @Test
    fun pinStore_afterForget_newCertificateIsAccepted() {
        val store = CertificatePinStore(InMemoryPinStorage())
        store.verifyOrPin("tv", newCert())
        store.forget("tv")
        assertEquals(CertificatePinStore.Result.PINNED_FIRST_USE, store.verifyOrPin("tv", newCert()))
    }

    @Test
    fun trustManager_acceptsPinnedRejectsChanged_andReportsCert() {
        val store = CertificatePinStore(InMemoryPinStorage())
        val seen = mutableListOf<X509Certificate>()
        val tm = PinningTrustManager({ "10.0.0.5" }, store) { seen += it }
        val tv = newCert()
        tm.checkServerTrusted(arrayOf(tv), "RSA")
        tm.checkServerTrusted(arrayOf(tv), "RSA")
        assertEquals(2, seen.size)
        try {
            tm.checkServerTrusted(arrayOf(newCert()), "RSA")
            fail("Подмена сертификата должна блокироваться")
        } catch (e: TlsPinMismatchException) {
            assertTrue(e.message!!.contains("Удалите ТВ"))
        }
        assertEquals(2, seen.size)
    }

    @Test
    fun trustManager_rejectsEmptyChainUnknownHostAndClientAuth() {
        val store = CertificatePinStore(InMemoryPinStorage())
        val tm = PinningTrustManager({ "10.0.0.5" }, store)
        expectCertificateException { tm.checkServerTrusted(emptyArray(), "RSA") }
        expectCertificateException { tm.checkServerTrusted(null, "RSA") }
        expectCertificateException { PinningTrustManager({ null }, store).checkServerTrusted(arrayOf(newCert()), "RSA") }
        expectCertificateException { tm.checkClientTrusted(arrayOf(newCert()), "RSA") }
    }

    private fun expectCertificateException(block: () -> Unit) {
        try {
            block()
            fail("Ожидался CertificateException")
        } catch (expected: CertificateException) {
            // ok
        }
    }
}
