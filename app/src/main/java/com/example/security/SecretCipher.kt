package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Шифрование небольших секретов (токены сопряжения, пароль к клиентскому ключу).
 * Значение хранится в виде "enc1:<hex(iv + ciphertext)>".
 */
interface SecretCipher {
    fun encrypt(plain: String): String
    fun decrypt(stored: String): String
}

/** AES-256-GCM. Ключ берётся из [keyProvider] (на Android — из AndroidKeyStore, он не извлекаем). */
class AesGcmSecretCipher(private val keyProvider: () -> SecretKey) : SecretCipher {

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return PREFIX + toHex(iv + encrypted)
    }

    /**
     * Значения без префикса считаются старыми (незашифрованными) и возвращаются как есть —
     * они будут зашифрованы при следующем сохранении.
     */
    override fun decrypt(stored: String): String {
        if (!stored.startsWith(PREFIX)) return stored
        val raw = fromHex(stored.removePrefix(PREFIX))
        require(raw.size > IV_SIZE) { "Повреждённое значение" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            keyProvider(),
            GCMParameterSpec(TAG_BITS, raw, 0, IV_SIZE)
        )
        return String(cipher.doFinal(raw, IV_SIZE, raw.size - IV_SIZE), Charsets.UTF_8)
    }

    companion object {
        const val PREFIX = "enc1:"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128

        internal fun toHex(bytes: ByteArray): String {
            val sb = StringBuilder(bytes.size * 2)
            bytes.forEach { sb.append(String.format("%02x", it.toInt() and 0xFF)) }
            return sb.toString()
        }

        internal fun fromHex(hex: String): ByteArray {
            require(hex.length % 2 == 0) { "Некорректная hex-строка" }
            return ByteArray(hex.length / 2) { i ->
                hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }

        /** Генератор случайного пароля из букв и цифр. */
        fun randomPassword(length: Int = 32): String {
            val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
            val random = SecureRandom()
            return buildString { repeat(length) { append(alphabet[random.nextInt(alphabet.length)]) } }
        }
    }
}

/** Ключи AndroidKeyStore (аппаратное хранилище, ключ нельзя вынуть из телефона). */
object AndroidKeystoreKeys {
    private const val PROVIDER = "AndroidKeyStore"

    fun aesKey(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    fun defaultCipher(): SecretCipher = AesGcmSecretCipher { aesKey("lazybones_secret_v1") }
}
