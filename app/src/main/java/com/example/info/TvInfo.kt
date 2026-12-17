package com.example.info

import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

/** Что показываем в карточке «Состояние ТВ» на главном экране. */
data class TvInfoState(
    val title: String,
    val platformLabel: String,
    val firmware: String?,
    val ip: String,
    val network: String,
    val pingMs: Int?,
    val pingLost: Boolean = false
)

data class SamsungInfo(val model: String?, val firmware: String?, val networkType: String?)

object TvInfoLogic {

    fun title(device: TvDevice): String {
        val maker = device.manufacturer.trim().takeIf {
            it.isNotEmpty() && !it.equals("unknown", true) && !isGenericMaker(it, device)
        }
        val model = device.modelName.trim().takeIf { it.isNotEmpty() }
        return when {
            maker != null && model != null ->
                if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
            model != null -> model
            maker != null -> maker
            else -> device.name.ifBlank { "Телевизор" }
        }
    }

    /** В поле производителя часто лежит не бренд, а название платформы («Android TV / Google TV»). */
    private fun isGenericMaker(maker: String, device: TvDevice): Boolean {
        val m = maker.lowercase()
        return m == device.platform.displayName.lowercase() ||
            m.contains("android tv") || m.contains("google tv") || m.contains("smart tv") || m == "google / android tv"
    }

    fun parseSamsung(json: String): SamsungInfo? {
        val dev = runCatching { JSONObject(json).optJSONObject("device") }.getOrNull() ?: return null
        fun s(key: String) = dev.optString(key).trim().takeIf { it.isNotEmpty() }
        return SamsungInfo(
            model = s("modelName"),
            firmware = s("firmwareVersion")?.takeIf { !it.equals("Unknown", true) },
            networkType = s("networkType")
        )
    }

    fun networkLabel(samsungNetworkType: String?): String = when (samsungNetworkType?.lowercase()) {
        "wired", "ethernet" -> "Кабель (Ethernet)"
        "wireless", "wifi" -> "Wi-Fi"
        else -> "Локальная сеть"
    }

    /** Медиана последних замеров — не прыгает от одиночных выбросов. */
    fun smoothPing(samples: List<Int>): Int? {
        if (samples.isEmpty()) return null
        val sorted = samples.sorted()
        return sorted[sorted.size / 2]
    }
}

class TvInfoMonitor(private val http: OkHttpClient) {

    fun observe(device: TvDevice): Flow<TvInfoState> = flow {
        val samsung = if (device.platform == TvPlatform.SAMSUNG_TIZEN) {
            runCatching { fetchSamsung(device.ipAddress) }.getOrNull()
        } else null

        var base = TvInfoState(
            title = TvInfoLogic.title(device).let { t ->
                if (device.modelName.isBlank() && samsung?.model != null) "Samsung ${samsung.model}" else t
            },
            platformLabel = device.platform.displayName,
            firmware = samsung?.firmware,
            ip = device.ipAddress,
            network = TvInfoLogic.networkLabel(samsung?.networkType),
            pingMs = null
        )
        emit(base)

        val port = device.port.takeIf { it > 0 } ?: device.platform.defaultPort.takeIf { it > 0 } ?: 80
        val samples = ArrayDeque<Int>()
        while (true) {
            val ms = tcpRtt(device.ipAddress, port)
            if (ms != null) {
                samples.addLast(ms)
                while (samples.size > 5) samples.removeFirst()
            } else {
                samples.clear()
            }
            base = base.copy(pingMs = TvInfoLogic.smoothPing(samples), pingLost = ms == null)
            emit(base)
            delay(4000)
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun fetchSamsung(ip: String): SamsungInfo? = withContext(Dispatchers.IO) {
        val client = http.newBuilder().callTimeout(3, TimeUnit.SECONDS).build()
        client.newCall(Request.Builder().url("http://$ip:8001/api/v2/").build()).execute().use { r ->
            if (!r.isSuccessful) null else TvInfoLogic.parseSamsung(r.body?.string().orEmpty())
        }
    }

    private fun tcpRtt(ip: String, port: Int): Int? = runCatching {
        Socket().use { s ->
            val t0 = System.nanoTime()
            s.connect(InetSocketAddress(ip, port), 1500)
            ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
        }
    }.getOrNull()
}
