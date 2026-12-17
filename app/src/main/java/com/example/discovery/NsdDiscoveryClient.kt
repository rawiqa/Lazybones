package com.example.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.example.core.model.DiscoverySource
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import kotlin.coroutines.resume

class NsdDiscoveryClient(context: Context) {

    private val nsdManager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager

    fun discoverServices(): Flow<TvDevice> = callbackFlow {
        val serviceTypes = listOf(
            "_androidtvremote2._tcp." to TvPlatform.ANDROID_TV,
            "_androidtvremote._tcp." to TvPlatform.ANDROID_TV,
            "_googlecast._tcp." to TvPlatform.ANDROID_TV,
            "_lgapp._tcp." to TvPlatform.LG_WEBOS
        )
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()

        // NsdManager до Android 14 умеет разрешать только одну службу за раз: параллельные вызовы
        // молча падают с FAILURE_ALREADY_ACTIVE. Поэтому найденные службы обрабатываем строго по очереди.
        val queue = Channel<Triple<String, TvPlatform, NsdServiceInfo>>(Channel.UNLIMITED)

        launch {
            for ((serviceType, platform, info) in queue) {
                var resolved: NsdServiceInfo? = null
                for (attempt in 0 until 3) {
                    resolved = resolveOnce(info)
                    if (resolved != null) break
                    delay(250L)
                }
                val device = resolved?.let { toDevice(serviceType, platform, it) }
                // _googlecast есть у колонок, Chromecast и телефонов — это не пульт-совместимые ТВ.
                // Принимаем такие службы, только если у устройства реально открыт порт пульта 6466.
                if (device != null && (!serviceType.contains("googlecast") || isPortOpen(device.ipAddress, 6466))) {
                    trySend(device)
                }
            }
        }

        for ((serviceType, platform) in serviceTypes) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    queue.trySend(Triple(serviceType, platform, serviceInfo))
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }

            listeners.add(listener)
            runCatching {
                nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
            }
        }

        awaitClose {
            queue.close()
            listeners.forEach { listener ->
                runCatching { nsdManager.stopServiceDiscovery(listener) }
            }
        }
    }

    private suspend fun isPortOpen(ip: String, port: Int): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            java.net.Socket().use { it.connect(java.net.InetSocketAddress(ip, port), 1000); true }
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveOnce(info: NsdServiceInfo): NsdServiceInfo? =
        withTimeoutOrNull(4000L) {
            suspendCancellableCoroutine<NsdServiceInfo?> { cont ->
                val ok = runCatching {
                    nsdManager.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }

                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            if (cont.isActive) cont.resume(resolved)
                        }
                    })
                }.isSuccess
                if (!ok && cont.isActive) cont.resume(null)
            }
        }

    @Suppress("DEPRECATION")
    private fun toDevice(serviceType: String, platform: TvPlatform, resolved: NsdServiceInfo): TvDevice? {
        val host = resolved.host ?: return null
        val ip = (host as? Inet4Address)?.hostAddress ?: host.hostAddress ?: return null
        if (ip.startsWith("127.") || ip.contains(":")) return null

        val attrs = resolved.attributes
        val friendly = attrs["fn"]?.toString(Charsets.UTF_8) ?: resolved.serviceName
        val model = attrs["md"]?.toString(Charsets.UTF_8).orEmpty()
        val port = when {
            platform == TvPlatform.ANDROID_TV && serviceType.contains("androidtvremote2") && resolved.port > 0 ->
                resolved.port
            platform == TvPlatform.ANDROID_TV -> 6466
            resolved.port > 0 -> resolved.port
            else -> platform.defaultPort
        }
        val defaultManufacturer = when (platform) {
            TvPlatform.LG_WEBOS -> "LG Electronics"
            TvPlatform.SAMSUNG_TIZEN -> "Samsung"
            else -> "Google / Android TV"
        }

        return TvDevice(
            id = "${platform.name}_$ip",
            name = friendly.ifBlank { "${platform.displayName} ($ip)" },
            manufacturer = if (model.isNotBlank()) model else defaultManufacturer,
            modelName = model,
            ipAddress = ip,
            port = port,
            platform = platform,
            discoverySource = DiscoverySource.MDNS
        )
    }
}
