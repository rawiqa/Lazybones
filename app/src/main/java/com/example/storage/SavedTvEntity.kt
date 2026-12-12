package com.example.storage

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.core.model.DiscoverySource
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform

@Entity(tableName = "saved_tvs")
data class SavedTvEntity(
    @PrimaryKey val id: String,
    val name: String,
    val manufacturer: String,
    val modelName: String,
    val ipAddress: String,
    val port: Int,
    val platformName: String,
    val pairingToken: String?,
    val lastConnectedAt: Long
) {
    fun toTvDevice(): TvDevice {
        val platform = runCatching { TvPlatform.valueOf(platformName) }.getOrDefault(TvPlatform.UNKNOWN)
        return TvDevice(
            id = id,
            name = name,
            manufacturer = manufacturer,
            modelName = modelName,
            ipAddress = ipAddress,
            port = port,
            platform = platform,
            discoverySource = DiscoverySource.SAVED,
            pairingToken = pairingToken,
            lastConnectedAt = lastConnectedAt,
            isSaved = true
        )
    }

    companion object {
        fun fromTvDevice(device: TvDevice): SavedTvEntity {
            return SavedTvEntity(
                id = device.id,
                name = device.name,
                manufacturer = device.manufacturer,
                modelName = device.modelName,
                ipAddress = device.ipAddress,
                port = device.port,
                platformName = device.platform.name,
                pairingToken = device.pairingToken,
                lastConnectedAt = device.lastConnectedAt
            )
        }
    }
}
