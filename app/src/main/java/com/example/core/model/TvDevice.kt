package com.example.core.model

enum class TvPlatform(val displayName: String, val defaultPort: Int) {
    ANDROID_TV("Android TV / Google TV", 6466),
    LG_WEBOS("LG Smart TV (webOS)", 3000),
    SAMSUNG_TIZEN("Samsung Smart TV (Tizen)", 8002),
    UNKNOWN("Smart TV", 0)
}

enum class DiscoverySource(val label: String) {
    MDNS("mDNS / NSD"),
    SSDP("SSDP / UPnP"),
    PORT_PROBE("TCP/HTTP"),
    MANUAL("Вручную"),
    SAVED("Сохранённое")
}

data class TvDevice(
    val id: String,
    val name: String,
    val manufacturer: String,
    val modelName: String = "",
    val ipAddress: String,
    val port: Int,
    val platform: TvPlatform,
    val discoverySource: DiscoverySource = DiscoverySource.MDNS,
    val pairingToken: String? = null,
    val lastConnectedAt: Long = 0L,
    val isSaved: Boolean = false
)
