package com.example.discovery

import com.example.core.model.DiscoverySource
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/** Порты, по которым распознаём Smart TV и объясняем пользователю, что с ТВ не так. */
object TvPorts {
    val ANDROID_TV = listOf(6466, 6467)
    val SAMSUNG = listOf(8002, 8001)
    val LG = listOf(3000, 3001)

    /** Порты, которые говорят «это ТВ на Android», но не дают управлять пультом. */
    const val ADB = 5555
    val CAST = listOf(8008, 8009)

    val CONTROL: List<Int> = ANDROID_TV + SAMSUNG + LG
    val DIAGNOSTIC: List<Int> = CONTROL + ADB + CAST
}

data class PortScanResult(val ip: String, val openPorts: Set<Int>)

/** Чистые функции без Android, чтобы их можно было тестировать. */
object NetworkLogic {

    fun platformForPorts(open: Set<Int>): TvPlatform? = when {
        open.any { it in TvPorts.ANDROID_TV } -> TvPlatform.ANDROID_TV
        open.any { it in TvPorts.SAMSUNG } -> TvPlatform.SAMSUNG_TIZEN
        open.any { it in TvPorts.LG } -> TvPlatform.LG_WEBOS
        else -> null
    }

    fun portsFor(platform: TvPlatform): List<Int> = when (platform) {
        TvPlatform.ANDROID_TV -> TvPorts.ANDROID_TV
        TvPlatform.SAMSUNG_TIZEN -> TvPorts.SAMSUNG
        TvPlatform.LG_WEBOS -> TvPorts.LG
        TvPlatform.UNKNOWN -> TvPorts.CONTROL
    }

    fun subnet24(ip: String): String? {
        val p = ip.split('.')
        if (p.size != 4 || p.any { it.toIntOrNull() !in 0..255 }) return null
        return "${p[0]}.${p[1]}.${p[2]}"
    }

    fun sameSubnet24(a: String, b: String): Boolean {
        val x = subnet24(a) ?: return false
        return x == subnet24(b)
    }

    /** Все адреса /24 вокруг телефона, кроме самого телефона. */
    fun subnetHosts(phoneIp: String): List<String> {
        val net = subnet24(phoneIp) ?: return emptyList()
        val self = phoneIp.substringAfterLast('.').toIntOrNull()
        return (1..254).filter { it != self }.map { "$net.$it" }
    }

    fun tvFromPorts(ip: String, open: Set<Int>): TvDevice? {
        val platform = platformForPorts(open) ?: return null
        val port = when (platform) {
            TvPlatform.ANDROID_TV -> 6466
            TvPlatform.SAMSUNG_TIZEN -> if (8002 in open) 8002 else 8001
            TvPlatform.LG_WEBOS -> if (3000 in open) 3000 else 3001
            TvPlatform.UNKNOWN -> 0
        }
        return TvDevice(
            id = "${platform.name}_$ip",
            name = "${platform.displayName} ($ip)",
            manufacturer = platform.displayName,
            ipAddress = ip,
            port = port,
            platform = platform,
            discoverySource = DiscoverySource.PORT_PROBE
        )
    }

    fun isOwnAddress(ip: String, phoneIp: String?): Boolean = phoneIp != null && ip.trim() == phoneIp

    fun ownAddressMessage(ip: String): String =
        "$ip: это IP-адрес самого телефона, а не телевизора. Адрес ТВ смотрите на самом ТВ: " +
            "Настройки → Сеть и интернет → ваша сеть, или в списке устройств в роутере."

    /** Понятное объяснение, почему не вышло подключиться по IP. */
    fun manualProbeFailure(
        ip: String,
        platform: TvPlatform?,
        open: Set<Int>,
        phoneIp: String?
    ): String {
        val lines = mutableListOf<String>()
        val wanted = if (platform != null && platform != TvPlatform.UNKNOWN) platform.displayName else "Smart TV"

        if (phoneIp != null && !sameSubnet24(phoneIp, ip)) {
            lines += "Телефон (${phoneIp}) и ТВ ($ip) в разных подсетях. Подключите их к одной сети Wi-Fi."
        }

        if (open.isEmpty()) {
            lines += "ТВ $ip не отвечает ни на одном порту управления (${TvPorts.CONTROL.joinToString(", ")})."
            lines += "Проверьте: ТВ включён (не в «спящем» режиме), IP-адрес верный (ТВ → Настройки → Сеть), " +
                "в роутере не включена «изоляция клиентов Wi-Fi»."
        } else {
            val other = platformForPorts(open)
            if (other != null && platform != null && platform != TvPlatform.UNKNOWN && other != platform) {
                lines += "Выбрано «$wanted», но ТВ отвечает как «${other.displayName}». Выберите «Автоопределение»."
            } else {
                lines += "ТВ $ip не принимает подключение пульта «$wanted»."
            }
        }

        val extras = buildList {
            if (TvPorts.ADB in open) add("${TvPorts.ADB} (ADB)")
            TvPorts.CAST.filter { it in open }.forEach { add("$it (Google Cast)") }
        }
        if (extras.isNotEmpty()) {
            lines += "Открыты порты: ${extras.joinToString(", ")}. Похоже, это ТВ на Android, но службы " +
                "«Android TV Remote» (порты 6466/6467) в нём нет или она выключена. Так бывает у ТВ без сертификации Google."
        } else if (open.isEmpty()) {
            lines += "Если всё верно, возможно, в этом ТВ нет службы удалённого управления по Wi-Fi."
        }
        return lines.joinToString("\n")
    }
}

class NetworkProbe {

    suspend fun openPorts(ip: String, ports: List<Int>, timeoutMs: Int = 800): Set<Int> =
        withContext(Dispatchers.IO) {
            coroutineScope {
                ports.map { port -> async { if (isOpen(ip, port, timeoutMs)) port else null } }
                    .awaitAll()
                    .filterNotNull()
                    .toSet()
            }
        }

    /** Запасной поиск: опрашиваем все адреса /24 вокруг телефона. Работает, даже если multicast заблокирован. */
    suspend fun scanSubnet(
        phoneIp: String,
        ports: List<Int> = TvPorts.CONTROL,
        timeoutMs: Int = 450,
        concurrency: Int = 96
    ): List<TvDevice> = withContext(Dispatchers.IO) {
        val gate = Semaphore(concurrency)
        coroutineScope {
            NetworkLogic.subnetHosts(phoneIp).map { host ->
                async {
                    val open = mutableSetOf<Int>()
                    for (port in ports) {
                        if (gate.withPermit { isOpen(host, port, timeoutMs) }) open += port
                    }
                    NetworkLogic.tvFromPorts(host, open)
                }
            }.awaitAll().filterNotNull()
        }
    }

    /** IPv4-адрес телефона в локальной сети (Wi-Fi), если есть. */
    fun localIpv4(): String? = runCatching {
        val candidates = mutableListOf<Pair<String, String>>()
        for (iface in NetworkInterface.getNetworkInterfaces() ?: return null) {
            if (!iface.isUp || iface.isLoopback) continue
            for (addr in iface.inetAddresses) {
                if (addr is Inet4Address && addr.isSiteLocalAddress) {
                    candidates += iface.name to (addr.hostAddress ?: continue)
                }
            }
        }
        (candidates.firstOrNull { it.first.startsWith("wlan") } ?: candidates.firstOrNull())?.second
    }.getOrNull()

    private fun isOpen(ip: String, port: Int, timeoutMs: Int): Boolean =
        runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        }.getOrDefault(false)
}
