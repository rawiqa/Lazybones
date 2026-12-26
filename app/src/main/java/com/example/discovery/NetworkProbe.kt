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

    /** CONTROL в порядке быстрого опроса: сначала основной порт каждой платформы,
     *  чтобы «спящий» ТВ с Wi-Fi power-save находился по первому же SYN-ACK. */
    val CONTROL_PROBE_ORDER: List<Int> = listOf(6466, 8002, 3000, 6467, 8001, 3001)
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

    /**
     * Платформа по открытым портам для АВТОпоиска. Строже [platformForPorts]: один случайный
     * открытый порт (3000 у веб-сервера, 8001 у NAS…) не делает устройство телевизором.
     *  - Android TV: открыт порт управления 6466;
     *  - Samsung: открыт 8002 (или 8001 при подсказке «samsung/tizen» в тексте ответа);
     *  - LG: открыты оба 3000 и 3001 (или один из них при подсказке «webos/lg»).
     * Если подходят сразу несколько платформ и подсказки нет — устройство неоднозначное, пропускаем.
     */
    fun strictPlatform(open: Set<Int>, hint: String = ""): TvPlatform? {
        val h = hint.lowercase()
        val hintSamsung = h.contains("samsung") || h.contains("tizen")
        val hintLg = h.contains("webos") || h.contains("lge") || h.contains("lg electronics")
        val candidates = buildList {
            if (6466 in open) add(TvPlatform.ANDROID_TV)
            if (8002 in open || (8001 in open && hintSamsung)) add(TvPlatform.SAMSUNG_TIZEN)
            if ((3000 in open && 3001 in open) || ((3000 in open || 3001 in open) && hintLg)) add(TvPlatform.LG_WEBOS)
        }
        return when {
            candidates.size == 1 -> candidates[0]
            candidates.size > 1 -> when {
                hintSamsung && TvPlatform.SAMSUNG_TIZEN in candidates -> TvPlatform.SAMSUNG_TIZEN
                hintLg && TvPlatform.LG_WEBOS in candidates -> TvPlatform.LG_WEBOS
                else -> null
            }
            else -> null
        }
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

    /** Интерфейсы, через которые ТВ в локальной сети не виден: сотовая связь и VPN. */
    fun isNonLanInterfaceName(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("ccemni") ||
            n.startsWith("usb") || n.startsWith("wwan") ||
            n.startsWith("tun") || n.startsWith("tap") || n.startsWith("ppp") ||
            n.startsWith("wg") || n.startsWith("ipsec")
    }

    /** Wi-Fi / Ethernet интерфейсы — их адреса подходят для поиска ТВ в локальной сети. */
    fun isLanInterfaceName(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("wlan") || n.startsWith("swlan") || n.startsWith("ap") ||
            n.startsWith("eth")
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

    /** Уникальные /24 из списка IP: телефон с несколькими интерфейсами опрашивается по всем своим подсетям. */
    fun uniqueSubnets(ips: List<String>): List<String> = ips.mapNotNull { subnet24(it) }.distinct()

    fun tvFromPorts(ip: String, open: Set<Int>, strict: Boolean = false): TvDevice? {
        val platform = (if (strict) strictPlatform(open) else platformForPorts(open)) ?: return null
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

    /**
     * Устройство отвечает как Android-приставка (ADB или Google Cast), но порта пульта 6466/6467 нет:
     * служба «Android TV Remote» отсутствует, и пульт к нему не подключится.
     */
    fun looksLikeAndroidWithoutRemote(open: Set<Int>): Boolean =
        open.none { it in TvPorts.CONTROL } &&
            (TvPorts.ADB in open || TvPorts.CAST.any { it in open })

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

/** На устройстве нет службы пульта Android TV — подключение невозможно (показываем отдельное окно). */
class NoRemoteServiceException(val ip: String, val openPorts: Set<Int>) :
    IllegalStateException("На устройстве $ip нет службы пульта Android TV. Lazybones с ним не подключится.")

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

    /** Запасной поиск: опрашиваем все адреса /24 вокруг телефона. Работает, даже если multicast заблокирован.
     *  Найденные ТВ сразу отдаются в [onDevice] — карточка появляется, не дожидаясь конца прохода. */
    suspend fun scanSubnet(
        phoneIp: String,
        ports: List<Int> = TvPorts.CONTROL_PROBE_ORDER,
        timeoutMs: Int = 1000,
        concurrency: Int = 64,
        onDevice: (TvDevice) -> Unit = {}
    ): List<TvDevice> = withContext(Dispatchers.IO) {
        val gate = Semaphore(concurrency)
        coroutineScope {
            NetworkLogic.subnetHosts(phoneIp).map { host ->
                async {
                    val open = mutableSetOf<Int>()
                    for (port in ports) {
                        if (gate.withPermit { isOpen(host, port, timeoutMs) }) open += port
                    }
                    val device = NetworkLogic.tvFromPorts(host, open, strict = true)
                    if (device != null) onDevice(device)
                    device
                }
            }.awaitAll().filterNotNull()
        }
    }

    /** Все IPv4-адреса телефона в локальных сетях (Wi-Fi / Ethernet первыми).
     *  Пока доступен хотя бы один адрес, подсеть вокруг него можно опрашивать. */
    fun localIpv4s(): List<String> = runCatching {
        val candidates = mutableListOf<Pair<String, String>>()
        for (iface in NetworkInterface.getNetworkInterfaces() ?: return emptyList()) {
            if (!iface.isUp || iface.isLoopback) continue
            if (NetworkLogic.isNonLanInterfaceName(iface.name)) continue
            for (addr in iface.inetAddresses) {
                // Не ограничиваемся site-local (192.168.x): роутеры с CGNAT выдают 100.64.x,
                // и такой адрес тоже подходит для поиска ТВ в той же /24.
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    candidates += iface.name to (addr.hostAddress ?: continue)
                }
            }
        }
        val lanFirst = candidates.filter { NetworkLogic.isLanInterfaceName(it.first) } +
            candidates.filterNot { NetworkLogic.isLanInterfaceName(it.first) }
        lanFirst.map { it.second }.distinct()
    }.getOrDefault(emptyList())

    /** IPv4-адрес телефона в локальной сети (Wi-Fi), если есть. */
    fun localIpv4(): String? = localIpv4s().firstOrNull()

    private fun isOpen(ip: String, port: Int, timeoutMs: Int): Boolean =
        runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        }.getOrDefault(false)
}
