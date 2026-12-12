package com.example.protocols

import android.content.Context
import android.os.Build
import com.example.security.CertificatePinStore
import com.example.security.PinningTrustManager
import com.example.security.SecretCipher
import com.example.security.AesGcmSecretCipher
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.net.Socket
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/**
 * Manages a persistent RSA-2048 X.509 client certificate for Android TV Remote v2 mutual TLS.
 */
class AndroidTvKeyStore(
    private val context: Context?,
    /** Шифрует пароль к файлу ключа (на Android — ключом из AndroidKeyStore). */
    private val secretCipher: SecretCipher? = null
) {

    data class ClientIdentity(
        val privateKey: PrivateKey,
        val certificate: X509Certificate
    )

    private val alias = "lazybones_atv_client"

    /** Пароль старых версий (1.1.0 и ниже), нужен только чтобы прочитать и перешифровать старый файл. */
    private val legacyPassword = charArrayOf('L', 'z', 'b', '2', '0', '2', '6', '!')

    @Volatile
    private var cachedIdentity: ClientIdentity? = null

    private fun storeFile(): File? = context?.let { File(it.filesDir, "atv_client.p12") }
    private fun passwordFile(): File? = context?.let { File(it.filesDir, "atv_client.pw") }

    /** Пароль, зашифрованный ключом AndroidKeyStore; null, если его нет или его не удаётся расшифровать. */
    private fun readWrappedPassword(): CharArray? {
        val cipher = secretCipher ?: return null
        val file = passwordFile()?.takeIf { it.exists() } ?: return null
        return runCatching { cipher.decrypt(file.readText()).toCharArray() }.getOrNull()
    }

    fun getOrCreateIdentity(): ClientIdentity {
        cachedIdentity?.let { return it }
        synchronized(this) {
            cachedIdentity?.let { return it }
            val storeFile = storeFile()
            val keyStore = KeyStore.getInstance("PKCS12")

            if (storeFile != null && storeFile.exists()) {
                val wrapped = readWrappedPassword()
                val candidates = listOfNotNull(wrapped, legacyPassword)
                for (password in candidates) {
                    val identity = runCatching {
                        val ks = KeyStore.getInstance("PKCS12")
                        storeFile.inputStream().use { ks.load(it, password) }
                        val key = ks.getKey(alias, password) as? PrivateKey
                        val cert = ks.getCertificate(alias) as? X509Certificate
                        if (key != null && cert != null) ClientIdentity(key, cert) else null
                    }.getOrNull() ?: continue

                    // Файл был защищён старым постоянным паролем из кода — перешифровываем.
                    if (password === legacyPassword && secretCipher != null) {
                        runCatching { persistIdentity(identity.privateKey, identity.certificate) }
                    }
                    return identity.also { cachedIdentity = it }
                }
            }

            val keyPairGenerator = KeyPairGenerator.getInstance("RSA")
            keyPairGenerator.initialize(2048, SecureRandom())
            val keyPair = keyPairGenerator.generateKeyPair()
            val certificate = buildSelfSignedX509Certificate(keyPair)
            runCatching { persistIdentity(keyPair.private, certificate) }
            return ClientIdentity(keyPair.private, certificate).also { cachedIdentity = it }
        }
    }

    /** Сохраняет ключ в p12 с новым случайным паролем, который хранится в зашифрованном виде. */
    private fun persistIdentity(privateKey: PrivateKey, certificate: X509Certificate) {
        val storeFile = storeFile() ?: return
        val password: CharArray
        val cipher = secretCipher
        if (cipher != null) {
            password = AesGcmSecretCipher.randomPassword().toCharArray()
            passwordFile()?.writeText(cipher.encrypt(String(password)))
        } else {
            password = legacyPassword
        }
        val keyStore = KeyStore.getInstance("PKCS12")
        keyStore.load(null, null)
        keyStore.setKeyEntry(alias, privateKey, password, arrayOf(certificate))
        storeFile.outputStream().use { keyStore.store(it, password) }
    }

    /**
     * @param pinKey ключ закрепления сертификата (например "192.168.0.87:6466"); если задан вместе с
     * [pinStore], сертификат ТВ проверяется по отпечатку, сохранённому при первом подключении.
     */
    fun createSslContext(
        pinKey: String? = null,
        pinStore: CertificatePinStore? = null,
        onServerCert: (X509Certificate) -> Unit
    ): SSLContext {
        val identity = getOrCreateIdentity()
        val keyManager = object : X509ExtendedKeyManager() {
            override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(alias)
            override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = alias
            override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = emptyArray<String>()
            override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?) = null
            override fun getCertificateChain(alias: String?) = arrayOf(identity.certificate)
            override fun getPrivateKey(alias: String?) = identity.privateKey
        }

        val trustManager: X509TrustManager = if (pinKey != null && pinStore != null) {
            PinningTrustManager({ pinKey }, pinStore, onServerCert)
        } else {
            // Без хранилища отпечатков (например, в тестах) сертификат только передаётся вызывающему коду.
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    val leaf = chain?.firstOrNull()
                    if (leaf != null) onServerCert(leaf)
                }
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        }

        return SSLContext.getInstance("TLSv1.2").apply {
            init(arrayOf(keyManager), arrayOf<TrustManager>(trustManager), SecureRandom())
        }
    }

    fun computePairingSecretHash(
        clientCert: X509Certificate,
        serverCert: X509Certificate,
        nonceBytes: ByteArray
    ): ByteArray {
        val clientPub = clientCert.publicKey as RSAPublicKey
        val serverPub = serverCert.publicKey as RSAPublicKey
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(stripLeadingZero(clientPub.modulus.toByteArray()))
        digest.update(stripLeadingZero(clientPub.publicExponent.toByteArray()))
        digest.update(stripLeadingZero(serverPub.modulus.toByteArray()))
        digest.update(stripLeadingZero(serverPub.publicExponent.toByteArray()))
        digest.update(nonceBytes)
        return digest.digest()
    }

    private fun stripLeadingZero(bytes: ByteArray): ByteArray {
        return if (bytes.size > 1 && bytes[0] == 0.toByte()) {
            bytes.copyOfRange(1, bytes.size)
        } else {
            bytes
        }
    }

    private fun buildSelfSignedX509Certificate(keyPair: KeyPair): X509Certificate {
        val serial = BigInteger(64, SecureRandom()).abs()
        val now = Date(System.currentTimeMillis() - 86_400_000L)
        val expiry = Date(System.currentTimeMillis() + 20L * 365L * 86_400_000L)

        // sha256WithRSAEncryption OID 1.2.840.113549.1.1.11 + NULL
        val sigAlgId = derSequence(
            byteArrayOf(0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B),
            byteArrayOf(0x05, 0x00)
        )

        val cn = "Lazybones-${Build.MODEL}".take(48)
        val cnBytes = cn.toByteArray(Charsets.UTF_8)
        // CN OID 2.5.4.3
        val cnAttr = derSequence(
            byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03),
            derTag(0x0C, cnBytes)
        )
        val name = derSequence(derTag(0x31, cnAttr))

        val utcFormat = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val validity = derSequence(
            derTag(0x17, utcFormat.format(now).toByteArray(Charsets.US_ASCII)),
            derTag(0x17, utcFormat.format(expiry).toByteArray(Charsets.US_ASCII))
        )

        val version = derTag(0xA0.toByte().toInt(), derTag(0x02, byteArrayOf(0x02)))
        val serialDer = derTag(0x02, serial.toByteArray())
        val spki = keyPair.public.encoded

        val tbsCertificate = derSequence(
            version,
            serialDer,
            sigAlgId,
            name,
            validity,
            name,
            spki
        )

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(keyPair.private)
        signer.update(tbsCertificate)
        val signatureBytes = signer.sign()

        val bitString = ByteArray(signatureBytes.size + 1).apply {
            this[0] = 0x00
            System.arraycopy(signatureBytes, 0, this, 1, signatureBytes.size)
        }
        val fullCertDer = derSequence(
            tbsCertificate,
            sigAlgId,
            derTag(0x03, bitString)
        )

        val factory = CertificateFactory.getInstance("X.509")
        return factory.generateCertificate(ByteArrayInputStream(fullCertDer)) as X509Certificate
    }

    private fun derSequence(vararg items: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        items.forEach { body.write(it) }
        return derTag(0x30, body.toByteArray())
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        when {
            len < 128 -> out.write(len)
            len < 256 -> {
                out.write(0x81)
                out.write(len)
            }
            else -> {
                out.write(0x82)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }
}
