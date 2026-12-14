package com.example.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.example.core.model.DiscoverySource
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import kotlin.coroutines.resume

class NsdDiscoveryClient(context: Context) {

    private val nsdManager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager

    fun discoverServices(): Flow<TvDevice> = callbackFlow {
        val serviceTypes = listOf(
            "_androidtvremote2._tcp.",
            "_androidtvremote._tcp.",
            "_googlecast._tcp."
        )
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()

        // NsdManager до Android 14 умеет разрешать только одну службу за раз: параллельные вызовы
        // молча падают с FAILURE_ALREADY_ACTIVE. Поэтому найденные службы обрабатываем строго по очереди.
        val queue = Channel<Pair<String, NsdServiceInfo>>(Channel.UNLIMITED)

        launch {
            for ((serviceType, info) in queue) {
                var resolved: NsdServiceInfo? = null
                for (attempt in 0 until 3) {
                    resolved = resolveOnce(info)
                    if (resolved != null) break
                    delay(250L)
                }
                resolved?.let { toDevice(serviceType, it) }?.let { trySend(it) }
            }
        }

        for (serviceType in serviceTypes) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    queue.trySend(serviceType to serviceInfo)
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
    private fun toDevice(serviceType: String, resolved: NsdServiceInfo): TvDevice? {
        val host = resolved.host ?: return null
        val ip = (host as? Inet4Address)?.hostAddress ?: host.hostAddress ?: return null
        if (ip.startsWith("127.") || ip.contains(":")) return null

        val attrs = resolved.attributes
        val friendly = attrs["fn"]?.toString(Charsets.UTF_8) ?: resolved.serviceName
        val model = attrs["md"]?.toString(Charsets.UTF_8).orEmpty()
        val port = if (serviceType.contains("androidtvremote2")) {
            if (resolved.port > 0) resolved.port else 6466
        } else {
            6466
        }

        return TvDevice(
            id = "ANDROID_TV_$ip",
            name = friendly.ifBlank { "Android TV ($ip)" },
            manufacturer = if (model.isNotBlank()) model else "Google / Android TV",
            modelName = model,
            ipAddress = ip,
            port = port,
            platform = TvPlatform.ANDROID_TV,
            discoverySource = DiscoverySource.MDNS
        )
    }
}
