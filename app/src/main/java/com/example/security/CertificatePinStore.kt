package com.example.security

import android.content.Context
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/** Простое хранилище "ключ -> отпечаток сертификата". */
interface PinStorage {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
    fun keys(): Set<String>
}

class InMemoryPinStorage : PinStorage {
    private val map = LinkedHashMap<String, String>()
    @Synchronized override fun get(key: String): String? = map[key]
    @Synchronized override fun put(key: String, value: String) { map[key] = value }
    @Synchronized override fun remove(key: String) { map.remove(key) }
    @Synchronized override fun keys(): Set<String> = map.keys.toSet()
}

class SharedPrefsPinStorage(context: Context) : PinStorage {
    private val prefs = context.applicationContext
        .getSharedPreferences("lazybones_tls_pins", Context.MODE_PRIVATE)

    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(key: String, value: String) { prefs.edit().putString(key, value).apply() }
    override fun remove(key: String) { prefs.edit().remove(key).apply() }
    override fun keys(): Set<String> = prefs.all.keys.toSet()
}

class TlsPinMismatchException(message: String) : CertificateException(message)

/**
 * Закрепление сертификатов ТВ по принципу "доверие при первом подключении" (TOFU).
 *
 * У телевизоров самоподписанные сертификаты, поэтому проверить их по цепочке доверия нельзя.
 * Вместо "доверять всем" мы запоминаем SHA-256 отпечаток сертификата при первом подключении
 * и дальше пускаем только тот же сертификат. Подмена ТВ в сети будет заблокирована.
 */
class CertificatePinStore(private val storage: PinStorage = InMemoryPinStorage()) {

    enum class Result { PINNED_FIRST_USE, MATCH, MISMATCH }

    fun fingerprint(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return AesGcmSecretCipher.toHex(digest)
    }

    @Synchronized
    fun verifyOrPin(key: String, cert: X509Certificate): Result {
        val current = fingerprint(cert)
        val pinned = storage.get(key)
        return when {
            pinned == null -> {
                storage.put(key, current)
                Result.PINNED_FIRST_USE
            }
            pinned == current -> Result.MATCH
            else -> Result.MISMATCH
        }
    }

    fun forget(key: String) = storage.remove(key)

    /** Забыть все отпечатки данного хоста (ключи вида "host" или "host:port"). */
    fun forgetHost(host: String) {
        storage.keys()
            .filter { it == host || it.startsWith("$host:") }
            .forEach { storage.remove(it) }
    }

    fun clear() = storage.keys().forEach { storage.remove(it) }
}

/** TrustManager, который сверяет сертификат сервера с закреплённым отпечатком. */
class PinningTrustManager(
    private val keyProvider: () -> String?,
    private val pinStore: CertificatePinStore,
    private val onServerCert: ((X509Certificate) -> Unit)? = null
) : X509TrustManager {

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Клиентские сертификаты не принимаются")
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("ТВ не предъявил сертификат")
        val key = keyProvider() ?: throw CertificateException("Неизвестный адрес ТВ")
        if (pinStore.verifyOrPin(key, leaf) == CertificatePinStore.Result.MISMATCH) {
            throw TlsPinMismatchException(
                "Сертификат телевизора изменился. Если вы не сбрасывали ТВ и не обновляли прошивку, " +
                    "это может быть подмена. Удалите ТВ из сохранённых и подключите заново."
            )
        }
        onServerCert?.invoke(leaf)
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
