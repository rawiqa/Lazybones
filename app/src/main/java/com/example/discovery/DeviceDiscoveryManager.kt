package com.example.discovery

import android.util.Log
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

class DeviceDiscoveryManager(
    private val nsdClient: NsdDiscoveryClient,
    private val ssdpScanner: SsdpScanner,
    private val wifiMonitor: WifiNetworkMonitor,
    private val networkProbe: NetworkProbe = NetworkProbe()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _discoveredDevices = MutableStateFlow<List<TvDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<TvDevice>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scanMessage = MutableStateFlow<String?>(null)
    val scanMessage: StateFlow<String?> = _scanMessage.asStateFlow()

    private var scanJob: Job? = null

    fun startScan() {
        wifiMonitor.refresh()
        // Эвристика wifiMonitor на CGNAT/VPN/роутерах без интернета ошибочно сообщает «нет Wi-Fi»
        // и автопоиск молча не стартовал. Решает реальное наличие локального IPv4: без него
        // искать действительно нечего.
        val phoneIps = networkProbe.localIpv4s()
        if (!wifiMonitor.isWifiAvailable.value && phoneIps.isEmpty()) {
            _scanMessage.value = "Нет подключения к Wi-Fi. Включите Wi-Fi и подключитесь к локальной сети."
            _isScanning.value = false
            return
        }
        Log.d(TAG, "startScan: wifi=${wifiMonitor.isWifiAvailable.value}, phoneIps=$phoneIps")

        scanJob?.cancel()
        _scanMessage.value = null
        _isScanning.value = true

        scanJob = scope.launch {
            val startedAt = System.currentTimeMillis()
            try {
                // supervisorScope + runCatching: сбой одной технологии поиска (NSD/SSDP)
                // не должен отменять остальные — иначе прямой опрос подсети падает вместе с SSDP.
                supervisorScope {
                    val nsdJob = launch {
                        runCatching {
                            nsdClient.discoverServices().collect { device ->
                                mergeDevice(device)
                            }
                        }
                    }

                    val ssdpJob = launch {
                        runCatching { ssdpScanner.scan(timeoutMs = 4000L, bindIp = phoneIps.firstOrNull()) }
                            .getOrDefault(emptyList())
                            .forEach { mergeDevice(it) }
                    }

                    // Запасной вариант: прямой опрос всех подсетей телефона (не зависит от multicast).
                    // Каждая /24 опрашивается своим заданием, найденные ТВ вливаются сразу, а не после прохода.
                    val subnetJobs = phoneIps
                        .distinctBy { NetworkLogic.subnet24(it) }
                        .map { phoneIp ->
                            launch {
                                runCatching {
                                    networkProbe.scanSubnet(phoneIp) { device -> mergeDevice(device) }
                                }
                            }
                        }

                    delay(6500L)
                    nsdJob.cancel()
                    ssdpJob.join()
                    subnetJobs.joinAll()
                }

                if (_discoveredDevices.value.isEmpty()) {
                    _scanMessage.value = "Телевизоры не найдены автоматически. Проверьте одну сеть Wi-Fi или введите IP вручную."
                }
                Log.d(
                    TAG,
                    "scan finished in ${System.currentTimeMillis() - startedAt}ms, " +
                        "phoneIps=$phoneIps, found=${_discoveredDevices.value.map { "${it.ipAddress}:${it.port}" }}"
                )
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _isScanning.value = false
    }

    suspend fun probeManualIp(ipAddress: String, platform: TvPlatform?): Result<TvDevice> {
        val cleanIp = ipAddress.trim()
        if (!isValidIpv4(cleanIp)) {
            return Result.failure(IllegalArgumentException("Некорректный IPv4-адрес (пример: 192.168.1.45)"))
        }
        if (NetworkLogic.isOwnAddress(cleanIp, networkProbe.localIpv4())) {
            return Result.failure(IllegalStateException(NetworkLogic.ownAddressMessage(cleanIp)))
        }

        // Честная проверка портов вместо добавления «фантомного» ТВ, которое потом молча не подключается
        val open = networkProbe.openPorts(cleanIp, TvPorts.DIAGNOSTIC)
        val chosen = platform?.takeIf { it != TvPlatform.UNKNOWN }
        val matches = if (chosen != null) {
            NetworkLogic.portsFor(chosen).any { it in open }
        } else {
            NetworkLogic.platformForPorts(open) != null
        }
        if (!matches) {
            return Result.failure(
                IllegalStateException(
                    NetworkLogic.manualProbeFailure(cleanIp, chosen, open, networkProbe.localIpv4())
                )
            )
        }
        val probed = ssdpScanner.probeIp(cleanIp, chosen)
            ?: NetworkLogic.tvFromPorts(cleanIp, open)
            ?: return Result.failure(
                IllegalStateException(
                    NetworkLogic.manualProbeFailure(cleanIp, chosen, open, networkProbe.localIpv4())
                )
            )
        mergeDevice(probed)
        return Result.success(probed)
    }

    private fun mergeDevice(candidate: TvDevice) {
        _discoveredDevices.update { current ->
            val existingIdx = current.indexOfFirst { it.ipAddress == candidate.ipAddress }
            if (existingIdx == -1) {
                current + candidate
            } else {
                val existing = current[existingIdx]
                val bestName = if (existing.name.contains(existing.ipAddress) && !candidate.name.contains(candidate.ipAddress)) {
                    candidate.name
                } else {
                    existing.name
                }
                val bestPlatform = if (existing.platform == TvPlatform.UNKNOWN) candidate.platform else existing.platform
                val bestPort = if (existing.port == 0) candidate.port else existing.port
                current.toMutableList().apply {
                    this[existingIdx] = existing.copy(
                        name = bestName,
                        platform = bestPlatform,
                        port = bestPort,
                        modelName = existing.modelName.ifBlank { candidate.modelName }
                    )
                }
            }
        }
    }

    private fun isValidIpv4(ip: String): Boolean {
        val parts = ip.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            val num = part.toIntOrNull() ?: return false
            num in 0..255
        }
    }

    private companion object {
        const val TAG = "LazybonesDiscovery"
    }
}
