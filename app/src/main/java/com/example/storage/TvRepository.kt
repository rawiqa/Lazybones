package com.example.storage

import com.example.core.model.TvDevice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TvRepository(private val dao: SavedTvDao) {

    val savedTvs: Flow<List<TvDevice>> = dao.observeSavedTvs().map { list ->
        list.map { it.toTvDevice() }
    }

    suspend fun getLastConnectedTv(): TvDevice? = dao.getLastConnectedTv()?.toTvDevice()

    suspend fun findByIp(ipAddress: String): TvDevice? = dao.findByIp(ipAddress)?.toTvDevice()

    suspend fun findById(id: String): TvDevice? = dao.findById(id)?.toTvDevice()

    suspend fun saveConnectedTv(device: TvDevice) {
        val updated = device.copy(
            lastConnectedAt = System.currentTimeMillis(),
            isSaved = true
        )
        dao.upsertTv(SavedTvEntity.fromTvDevice(updated))
    }

    suspend fun removeTv(id: String) = dao.deleteById(id)

    suspend fun clearAll() = dao.deleteAll()
}
