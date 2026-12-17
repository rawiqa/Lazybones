package com.example.wake

import android.content.Context
import com.example.core.model.TvDevice
import com.example.discovery.NetworkLogic
import com.example.discovery.NetworkProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress

/** Чистая логика Wake-on-LAN: разбор MAC и «магический пакет». */
object WakeOnLanLogic {

    /** «aa:bb:cc:dd:ee:ff», «AA-BB-CC-DD-EE-FF» или «aabbccddeeff» → 6 байт; иначе null. */
    fun parseMac(raw: String): ByteArray? {
        val hex = raw.trim().replace(":", "").replace("-", "").replace(".", "").replace(" ", "")
        if (hex.length != 12 || !hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val bytes = ByteArray(6) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        // Нулевой и широковещательный адреса — не адрес ТВ
        if (bytes.all { it == 0.toByte() } || bytes.all { it == 0xFF.toByte() }) return null
        return bytes
    }

    fun normalizeMac(raw: String): String? =
        parseMac(raw)?.joinToString(":") { "%02X".format(it) }

    /** 6 байт 0xFF + 16 повторов MAC = 102 байта. */
    fun magicPacket(mac: ByteArray): ByteArray {
        require(mac.size == 6)
        val p = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) p[i] = 0xFF.toByte()
        for (r in 0 until 16) System.arraycopy(mac, 0, p, 6 + r * 6, 6)
        return p
    }

    /** Широковещательный адрес /24: 192.168.0.87 → 192.168.0.255. */
    fun subnetBroadcast(ip: String): String? {
        val net = NetworkLogic.subnet24(ip) ?: return null
        return "$net.255"
    }

    /** Строка таблицы ARP → MAC для нужного IP (формат /proc/net/arp). */
    fun macFromArp(arpTable: String, ip: String): String? {
        for (line in arpTable.lines().drop(1)) {
            val cols = line.trim().split(Regex("\\s+"))
            if (cols.size >= 4 && cols[0] == ip) return normalizeMac(cols[3])
        }
        return null
    }
}

/** Хранилище MAC-адресов телевизоров (по id телевизора). */
class TvMacStore(context: Context) {
    private val prefs = context.getSharedPreferences("lazybones_macs", Context.MODE_PRIVATE)
    fun get(tvId: String): String? = prefs.getString(tvId, null)
    fun set(tvId: String, mac: String) { prefs.edit().putString(tvId, mac).apply() }
    fun remove(tvId: String) { prefs.edit().remove(tvId).apply() }
}

class WakeOnLanSender(private val networkProbe: NetworkProbe = NetworkProbe()) {

    /** Шлёт магический пакет (broadcast + адрес ТВ, порты 9 и 7), три раза. */
    suspend fun send(mac: ByteArray, tvIp: String?): Boolean = withContext(Dispatchers.IO) {
        val packet = WakeOnLanLogic.magicPacket(mac)
        val localIp = networkProbe.localIpv4()
        val targets = buildList {
            add("255.255.255.255")
            localIp?.let { WakeOnLanLogic.subnetBroadcast(it) }?.let { add(it) }
            tvIp?.let { WakeOnLanLogic.subnetBroadcast(it) }?.let { add(it) }
            tvIp?.let { add(it) }
        }.distinct()
        var sent = false
        runCatching {
            val socket = if (localIp != null) {
                runCatching { DatagramSocket(InetSocketAddress(InetAddress.getByName(localIp), 0)) }
                    .getOrElse { DatagramSocket() }
            } else DatagramSocket()
            socket.use { s ->
                s.broadcast = true
                repeat(3) {
                    for (host in targets) for (port in intArrayOf(9, 7)) {
                        runCatching {
                            s.send(DatagramPacket(packet, packet.size, InetAddress.getByName(host), port))
                            sent = true
                        }
                    }
                    delay(120)
                }
            }
        }
        sent
    }
}

/** Пытается узнать MAC телевизора сам: Samsung отдаёт его по API, остальные — из таблицы ARP (где доступна). */
class MacResolver(private val http: OkHttpClient, private val store: TvMacStore) {

    suspend fun ensure(device: TvDevice) = withContext(Dispatchers.IO) {
        if (store.get(device.id) != null) return@withContext
        val mac = runCatching { fromSamsungApi(device.ipAddress) }.getOrNull()
            ?: runCatching { fromArp(device.ipAddress) }.getOrNull()
        if (mac != null) store.set(device.id, mac)
    }

    private fun fromSamsungApi(ip: String): String? {
        val client = http.newBuilder().callTimeout(3, java.util.concurrent.TimeUnit.SECONDS).build()
        client.newCall(Request.Builder().url("http://$ip:8001/api/v2/").build()).execute().use { r ->
            if (!r.isSuccessful) return null
            val dev = JSONObject(r.body?.string().orEmpty()).optJSONObject("device") ?: return null
            return WakeOnLanLogic.normalizeMac(dev.optString("wifiMac"))
        }
    }

    private fun fromArp(ip: String): String? {
        val f = File("/proc/net/arp")
        if (!f.canRead()) return null
        return WakeOnLanLogic.macFromArp(f.readText(), ip)
    }
}
