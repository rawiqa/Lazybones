package com.example.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.example.core.model.DiscoverySource
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.net.Inet4Address

class NsdDiscoveryClient(context: Context) {

    private val nsdManager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager

    fun discoverServices(): Flow<TvDevice> = callbackFlow {
        val serviceTypes = listOf(
            "_androidtvremote2._tcp.",
            "_androidtvremote._tcp.",
            "_googlecast._tcp."
        )
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()

        for (serviceType in serviceTypes) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit

                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val host = resolved.host ?: return
                            val ip = (host as? Inet4Address)?.hostAddress ?: host.hostAddress ?: return
                            if (ip.startsWith("127.") || ip.contains(":")) return

                            val attrs = resolved.attributes
                            val friendly = attrs["fn"]?.toString(Charsets.UTF_8)
                                ?: resolved.serviceName
                            val model = attrs["md"]?.toString(Charsets.UTF_8).orEmpty()
                            val port = if (serviceType.contains("androidtvremote2")) {
                                if (resolved.port > 0) resolved.port else 6466
                            } else {
                                6466
                            }

                            val device = TvDevice(
                                id = "ANDROID_TV_$ip",
                                name = friendly.ifBlank { "Android TV ($ip)" },
                                manufacturer = if (model.isNotBlank()) model else "Google / Android TV",
                                modelName = model,
                                ipAddress = ip,
                                port = port,
                                platform = TvPlatform.ANDROID_TV,
                                discoverySource = DiscoverySource.MDNS
                            )
                            trySend(device)
                        }
                    })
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
            listeners.forEach { listener ->
                runCatching { nsdManager.stopServiceDiscovery(listener) }
            }
        }
    }
}
