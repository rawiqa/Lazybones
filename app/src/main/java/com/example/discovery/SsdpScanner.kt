package com.example.discovery

import android.content.Context
import android.net.wifi.WifiManager
import com.example.core.model.DiscoverySource
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

class SsdpScanner(
    private val context: Context,
    private val httpClient: OkHttpClient
) {

    private val shortHttp = httpClient.newBuilder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()

    suspend fun scan(timeoutMs: Long = 3500L, bindIp: String? = null): List<TvDevice> = withContext(Dispatchers.IO) {
        val foundLocations = linkedMapOf<String, SsdpHit>()
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = wifiManager?.createMulticastLock("LazybonesSsdpLock")?.apply {
            setReferenceCounted(false)
        }

        try {
            runCatching { multicastLock?.acquire() }
            // Привязываем сокет к Wi-Fi-интерфейсу: иначе multicast может уйти через мобильные данные.
            val boundSocket = if (bindIp.isNullOrBlank()) {
                DatagramSocket()
            } else {
                runCatching { DatagramSocket(InetSocketAddress(InetAddress.getByName(bindIp), 0)) }
                    .getOrElse { DatagramSocket() }
            }
            boundSocket.use { socket ->
                socket.soTimeout = 700
                socket.broadcast = true

                val group = InetAddress.getByName("239.255.255.250")
                val broadcast = InetAddress.getByName("255.255.255.255")
                val targets = listOf(
                    "urn:lge-com:service:webos-second-screen:1",
                    "urn:samsung.com:device:RemoteControlReceiver:1",
                    "urn:dial-multiscreen-org:service:dial:1",
                    "ssdp:all"
                )

                // Пачка уходит и в multicast, и в ограниченный broadcast: на части роутеров
                // IGMP snooping «съедает» multicast, а broadcast до ТВ доходит.
                fun sendBurst() {
                    for (st in targets) {
                        val query = buildString {
                            append("M-SEARCH * HTTP/1.1\r\n")
                            append("HOST: 239.255.255.250:1900\r\n")
                            append("MAN: \"ssdp:discover\"\r\n")
                            append("MX: 2\r\n")
                            append("ST: $st\r\n\r\n")
                        }.toByteArray(Charsets.UTF_8)
                        for (dest in listOf(group, broadcast)) {
                            runCatching {
                                socket.send(DatagramPacket(query, query.size, dest, 1900))
                            }
                        }
                    }
                }

                val deadline = System.currentTimeMillis() + timeoutMs
                // UDP ненадёжен: повторяем пачку в середине окна, чтобы ТВ, дремавший в
                // Wi-Fi power-save, успел ответить на второй.
                val resendAt = System.currentTimeMillis() + timeoutMs / 2
                var resent = false
                sendBurst()

                val buffer = ByteArray(4096)
                while (System.currentTimeMillis() < deadline) {
                    if (!resent && System.currentTimeMillis() >= resendAt) {
                        resent = true
                        sendBurst()
                    }
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        socket.receive(packet)
                        val ip = packet.address?.hostAddress ?: continue
                        val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val headers = parseSsdpHeaders(raw)
                        val location = headers["location"] ?: ""
                        val st = headers["st"].orEmpty()
                        val usn = headers["usn"].orEmpty()
                        val server = headers["server"].orEmpty()

                        val key = "$ip|$location"
                        if (!foundLocations.containsKey(key)) {
                            foundLocations[key] = SsdpHit(ip, location, st, usn, server)
                        }
                    } catch (_: SocketTimeoutException) {
                        // continue until deadline
                    } catch (_: IOException) {
                        // Android может вернуть PortUnreachableException (ICMP) — это не конец скана
                    }
                }
            }
        } finally {
            runCatching {
                if (multicastLock?.isHeld == true) multicastLock.release()
            }
        }

        val devices = mutableListOf<TvDevice>()
        val seenIps = mutableSetOf<String>()
        for (hit in foundLocations.values) {
            if (seenIps.contains(hit.ip)) continue
            val resolved = resolveHitToTv(hit)
            if (resolved != null) {
                seenIps.add(resolved.ipAddress)
                devices.add(resolved)
            }
        }
        devices
    }

    suspend fun probeIp(ip: String, preferredPlatform: TvPlatform? = null): TvDevice? =
        withContext(Dispatchers.IO) {
            if (preferredPlatform != null && preferredPlatform != TvPlatform.UNKNOWN) {
                val port = when (preferredPlatform) {
                    TvPlatform.ANDROID_TV -> 6466
                    TvPlatform.LG_WEBOS -> 3000
                    TvPlatform.SAMSUNG_TIZEN -> 8002
                    TvPlatform.UNKNOWN -> 6466
                }
                val manufacturer = when (preferredPlatform) {
                    TvPlatform.ANDROID_TV -> "Android TV"
                    TvPlatform.LG_WEBOS -> "LG Electronics"
                    TvPlatform.SAMSUNG_TIZEN -> "Samsung"
                    TvPlatform.UNKNOWN -> "Smart TV"
                }
                val detected = probeKnownEndpoints(ip)
                return@withContext detected?.copy(platform = preferredPlatform, port = port)
                    ?: TvDevice(
                        id = "${preferredPlatform.name}_$ip",
                        name = "${preferredPlatform.displayName} ($ip)",
                        manufacturer = manufacturer,
                        ipAddress = ip,
                        port = port,
                        platform = preferredPlatform,
                        discoverySource = DiscoverySource.MANUAL
                    )
            }
            probeKnownEndpoints(ip)
        }

    private fun probeKnownEndpoints(ip: String): TvDevice? {
        // 1. Samsung Tizen REST API probe (port 8001)
        fetchSamsungInfo(ip)?.let { return it }

        // 2. Android TV Remote v2 port probe (6466 / 6467)
        if (isTcpPortOpen(ip, 6466, 900) || isTcpPortOpen(ip, 6467, 900)) {
            return TvDevice(
                id = "ANDROID_TV_$ip",
                name = "Android TV ($ip)",
                manufacturer = "Google / Android TV",
                ipAddress = ip,
                port = 6466,
                platform = TvPlatform.ANDROID_TV,
                discoverySource = DiscoverySource.PORT_PROBE
            )
        }

        // 3. LG webOS WebSocket port probe (3000 / 3001)
        if (isTcpPortOpen(ip, 3000, 900) || isTcpPortOpen(ip, 3001, 900)) {
            return TvDevice(
                id = "LG_WEBOS_$ip",
                name = "LG webOS TV ($ip)",
                manufacturer = "LG Electronics",
                ipAddress = ip,
                port = if (isTcpPortOpen(ip, 3000, 500)) 3000 else 3001,
                platform = TvPlatform.LG_WEBOS,
                discoverySource = DiscoverySource.PORT_PROBE
            )
        }

        return null
    }

    private fun resolveHitToTv(hit: SsdpHit): TvDevice? {
        val lowerMeta = "${hit.st} ${hit.usn} ${hit.server}".lowercase()
        var friendlyName = ""
        var manufacturer = ""
        var modelName = ""

        if (hit.location.startsWith("http://") || hit.location.startsWith("https://")) {
            runCatching {
                val req = Request.Builder().url(hit.location).build()
                shortHttp.newCall(req).execute().use { resp ->
                    val xml = resp.body?.string().orEmpty()
                    friendlyName = extractXmlTag(xml, "friendlyName")
                    manufacturer = extractXmlTag(xml, "manufacturer")
                    modelName = extractXmlTag(xml, "modelName")
                }
            }
        }

        val combined = "$lowerMeta $friendlyName $manufacturer $modelName".lowercase()
        val isTvLike = combined.contains("tv") ||
            combined.contains("webos") ||
            combined.contains("lge") ||
            combined.contains("samsung") ||
            combined.contains("tizen") ||
            combined.contains("android") ||
            combined.contains("google") ||
            combined.contains("bravia") ||
            combined.contains("shield") ||
            combined.contains("dial") ||
            combined.contains("tcl") ||
            combined.contains("hisense") ||
            combined.contains("philips") ||
            combined.contains("xiaomi")

        if (!isTvLike) return null

        val platform = when {
            combined.contains("webos") || combined.contains("lge") || manufacturer.contains("LG", true) ->
                TvPlatform.LG_WEBOS
            combined.contains("samsung") || combined.contains("tizen") ->
                TvPlatform.SAMSUNG_TIZEN
            isTcpPortOpen(hit.ip, 6466, 400) || isTcpPortOpen(hit.ip, 6467, 400) ||
                combined.contains("android") || combined.contains("google") || combined.contains("bravia") || combined.contains("shield") ->
                TvPlatform.ANDROID_TV
            isTcpPortOpen(hit.ip, 8001, 400) -> TvPlatform.SAMSUNG_TIZEN
            isTcpPortOpen(hit.ip, 3000, 400) -> TvPlatform.LG_WEBOS
            else -> return null
        }

        if (platform == TvPlatform.SAMSUNG_TIZEN) {
            fetchSamsungInfo(hit.ip)?.let { return it }
        }

        val resolvedName = friendlyName.ifBlank {
            when (platform) {
                TvPlatform.LG_WEBOS -> "LG Smart TV (${hit.ip})"
                TvPlatform.SAMSUNG_TIZEN -> "Samsung Smart TV (${hit.ip})"
                TvPlatform.ANDROID_TV -> "Android TV (${hit.ip})"
                TvPlatform.UNKNOWN -> "Smart TV (${hit.ip})"
            }
        }
        val resolvedMfg = manufacturer.ifBlank {
            when (platform) {
                TvPlatform.LG_WEBOS -> "LG Electronics"
                TvPlatform.SAMSUNG_TIZEN -> "Samsung"
                TvPlatform.ANDROID_TV -> "Android TV"
                TvPlatform.UNKNOWN -> "Smart TV"
            }
        }

        return TvDevice(
            id = "${platform.name}_${hit.ip}",
            name = resolvedName,
            manufacturer = resolvedMfg,
            modelName = modelName,
            ipAddress = hit.ip,
            port = platform.defaultPort,
            platform = platform,
            discoverySource = DiscoverySource.SSDP
        )
    }

    private fun fetchSamsungInfo(ip: String): TvDevice? {
        return runCatching {
            val req = Request.Builder().url("http://$ip:8001/api/v2/").build()
            shortHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val root = JSONObject(body)
                val dev = root.optJSONObject("device") ?: root
                val name = dev.optString("name").ifBlank { root.optString("name", "Samsung Smart TV") }
                val model = dev.optString("modelName")
                val tokenSupport = dev.optString("TokenAuthSupport").equals("true", true)
                TvDevice(
                    id = "SAMSUNG_TIZEN_$ip",
                    name = name,
                    manufacturer = "Samsung",
                    modelName = model,
                    ipAddress = ip,
                    port = if (tokenSupport) 8002 else 8001,
                    platform = TvPlatform.SAMSUNG_TIZEN,
                    discoverySource = DiscoverySource.PORT_PROBE
                )
            }
        }.getOrNull()
    }

    private fun isTcpPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        }.getOrDefault(false)
    }

    private fun parseSsdpHeaders(raw: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        raw.lines().forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase()
                val value = line.substring(idx + 1).trim()
                map[key] = value
            }
        }
        return map
    }

    private fun extractXmlTag(xml: String, tag: String): String {
        val regex = Regex("<$tag>(.*?)</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return regex.find(xml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    private data class SsdpHit(
        val ip: String,
        val location: String,
        val st: String,
        val usn: String,
        val server: String
    )
}
