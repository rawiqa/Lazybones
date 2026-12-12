package com.example.storage

import com.example.core.model.TvDevice
import com.example.security.CertificatePinStore
import com.example.security.SecretCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * @param cipher если задан, токены сопряжения хранятся в базе зашифрованными.
 * @param pinStore если задан, при удалении ТВ забывается и закреплённый сертификат.
 */
class TvRepository(
    private val dao: SavedTvDao,
    private val cipher: SecretCipher? = null,
    private val pinStore: CertificatePinStore? = null
) {

    val savedTvs: Flow<List<TvDevice>> = dao.observeSavedTvs().map { list ->
        list.map { decode(it) }
    }

    suspend fun getLastConnectedTv(): TvDevice? = dao.getLastConnectedTv()?.let { decode(it) }

    suspend fun findByIp(ipAddress: String): TvDevice? = dao.findByIp(ipAddress)?.let { decode(it) }

    suspend fun findById(id: String): TvDevice? = dao.findById(id)?.let { decode(it) }

    suspend fun saveConnectedTv(device: TvDevice) {
        val updated = device.copy(
            lastConnectedAt = System.currentTimeMillis(),
            isSaved = true
        )
        val entity = SavedTvEntity.fromTvDevice(updated)
        val token = entity.pairingToken
        val activeCipher = cipher
        dao.upsertTv(
            if (activeCipher != null && !token.isNullOrEmpty()) {
                entity.copy(pairingToken = activeCipher.encrypt(token))
            } else {
                entity
            }
        )
    }

    suspend fun removeTv(id: String) {
        dao.findById(id)?.let { pinStore?.forgetHost(it.ipAddress) }
        dao.deleteById(id)
    }

    suspend fun clearAll() {
        pinStore?.clear()
        dao.deleteAll()
    }

    private fun decode(entity: SavedTvEntity): TvDevice {
        val device = entity.toTvDevice()
        val token = device.pairingToken
        val activeCipher = cipher
        if (activeCipher == null || token.isNullOrEmpty()) return device
        // Если ключ шифрования недоступен (например, после сброса), токен считается потерянным — ТВ сопрягается заново.
        val plain = runCatching { activeCipher.decrypt(token) }.getOrNull()
        return device.copy(pairingToken = plain)
    }
}
