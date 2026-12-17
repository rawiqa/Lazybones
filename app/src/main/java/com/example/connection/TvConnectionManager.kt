package com.example.connection

import com.example.core.model.ConnectionState
import com.example.core.model.RemoteCommand
import com.example.core.model.TvDevice
import com.example.discovery.WifiNetworkMonitor
import com.example.protocols.AdapterEvent
import com.example.protocols.TvAdapterFactory
import com.example.protocols.TvProtocolAdapter
import com.example.sensors.IrBlasterController
import com.example.storage.SettingsDataStore
import com.example.storage.TvRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class TvConnectionManager(
    private val adapterFactory: TvAdapterFactory,
    private val tvRepository: TvRepository,
    private val settingsDataStore: SettingsDataStore,
    private val wifiMonitor: WifiNetworkMonitor,
    private val irBlaster: IrBlasterController? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _notices = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val notices: SharedFlow<String> = _notices.asSharedFlow()

    @Volatile private var lastNoticeText: String? = null
    @Volatile private var lastNoticeAtMs: Long = 0L
    @Volatile private var lastPowerOffAtMs: Long = 0L

    private var activeAdapter: TvProtocolAdapter? = null
    private var adapterEventsJob: Job? = null
    private var reconnectJob: Job? = null
    private var wakeReconnectJob: Job? = null
    private var lastAttemptedDevice: TvDevice? = null
    private var userInitiatedDisconnect = false

    private fun emitNotice(message: String) {
        val now = System.currentTimeMillis()
        if (message == lastNoticeText && now - lastNoticeAtMs < 2500L) return
        lastNoticeText = message
        lastNoticeAtMs = now
        _notices.tryEmit(message)
    }

    init {
        observeWifiState()
        attemptInitialAutoConnect()
    }

    private fun observeWifiState() {
        scope.launch {
            wifiMonitor.isWifiAvailable.collect { available ->
                if (!available) {
                    val active = currentConnectedDevice() ?: lastAttemptedDevice
                    activeAdapter?.disconnect()
                    _connectionState.value = ConnectionState.NoWifi()
                    if (active != null) {
                        lastAttemptedDevice = active
                    }
                } else {
                    val state = _connectionState.value
                    val settings = settingsDataStore.settings.first()
                    if ((state is ConnectionState.NoWifi || state is ConnectionState.Disconnected) &&
                        settings.autoReconnect && !userInitiatedDisconnect
                    ) {
                        val target = lastAttemptedDevice ?: tvRepository.getLastConnectedTv()
                        if (target != null) {
                            connect(target)
                        } else {
                            _connectionState.value = ConnectionState.Disconnected
                        }
                    }
                }
            }
        }
    }

    private fun attemptInitialAutoConnect() {
        scope.launch {
            val settings = settingsDataStore.settings.first()
            if (!settings.autoReconnect) return@launch
            if (!wifiMonitor.isWifiAvailable.value) {
                _connectionState.value = ConnectionState.NoWifi()
                return@launch
            }
            val lastTv = tvRepository.getLastConnectedTv() ?: return@launch
            connect(lastTv)
        }
    }

    fun connect(device: TvDevice, cancelWakeJob: Boolean = true) {
        scope.launch {
            reconnectJob?.cancel()
            if (cancelWakeJob) wakeReconnectJob?.cancel()
            lastPowerOffAtMs = 0L
            userInitiatedDisconnect = false

            // Не блокируем подключение по эвристике wifiMonitor: на CGNAT/VPN/роутерах без
            // интернета она ошибочно сообщает «нет Wi-Fi», и кнопка «Подключить» молча не делала
            // ничего. Реальную ошибку сети вернёт сам адаптер, состояние NoWifi обработает
            // handleAdapterEvent.

            // Merge saved pairing token if we previously paired with this TV
            val saved = tvRepository.findById(device.id) ?: tvRepository.findByIp(device.ipAddress)
            val resolvedDevice = if (device.pairingToken.isNullOrBlank() && saved?.pairingToken != null) {
                device.copy(pairingToken = saved.pairingToken)
            } else {
                device
            }

            lastAttemptedDevice = resolvedDevice
            teardownActiveAdapter()

            val adapter = adapterFactory.create(resolvedDevice.platform)
            activeAdapter = adapter
            adapterEventsJob = scope.launch {
                adapter.events.collect { event ->
                    handleAdapterEvent(event)
                }
            }
            adapter.connect(resolvedDevice)
        }
    }

    fun submitPairingPin(pin: String) {
        scope.launch {
            val adapter = activeAdapter ?: return@launch
            adapter.submitPairingPin(pin).onFailure { err ->
                emitNotice(err.message ?: "Ошибка ввода PIN-кода")
            }
        }
    }

    fun disconnect() {
        scope.launch {
            userInitiatedDisconnect = true
            reconnectJob?.cancel()
            wakeReconnectJob?.cancel()
            lastPowerOffAtMs = 0L
            teardownActiveAdapter()
            _connectionState.value = ConnectionState.Disconnected
        }
    }

    fun retryLastConnection() {
        val target = lastAttemptedDevice ?: return
        connect(target)
    }

    suspend fun sendCommand(command: RemoteCommand): Result<Unit> {
        if (command == RemoteCommand.POWER) {
            return handlePowerCommand()
        }
        val adapter = activeAdapter
            ?: return Result.failure(IllegalStateException("Сначала подключитесь к телевизору"))
        return adapter.sendCommand(command).also { res ->
            res.exceptionOrNull()?.message?.let { msg ->
                if (_connectionState.value !is ConnectionState.Connected || !msg.startsWith("Подтвердите подключение")) {
                    emitNotice(msg)
                }
            }
        }
    }

    private suspend fun handlePowerCommand(): Result<Unit> {
        val adapter = activeAdapter
        if (_connectionState.value is ConnectionState.Connected && adapter != null) {
            val res = adapter.sendCommand(RemoteCommand.POWER)
            if (res.isSuccess) {
                lastPowerOffAtMs = System.currentTimeMillis()
                return res
            }
        }
        return sendPowerViaIr()
    }

    private suspend fun sendPowerViaIr(): Result<Unit> {
        val target = currentConnectedDevice() ?: lastAttemptedDevice ?: tvRepository.getLastConnectedTv()
        if (target == null) {
            val msg = "Сначала подключитесь к телевизору"
            emitNotice(msg)
            return Result.failure(IllegalStateException(msg))
        }
        val blaster = irBlaster
        if (blaster != null && blaster.hasIrEmitter) {
            val sent = blaster.sendPowerToggle(target.platform, target.manufacturer, target.name)
            if (sent) {
                reconnectJob?.cancel()
                lastPowerOffAtMs = 0L
                userInitiatedDisconnect = false
                emitNotice("Сигнал включения отправлен по ИК-порту")
                scheduleReconnectAfterWake(target)
                return Result.success(Unit)
            }
            val msg = "Для ${target.platform.displayName} нет ИК-кода питания — включите ТВ с физического пульта"
            emitNotice(msg)
            return Result.failure(IllegalStateException(msg))
        }
        val msg = "Телевизор выключен. На этом устройстве нет ИК-порта — включите ТВ с пульта"
        emitNotice(msg)
        return Result.failure(IllegalStateException(msg))
    }

    private fun scheduleReconnectAfterWake(device: TvDevice) {
        wakeReconnectJob?.cancel()
        wakeReconnectJob = scope.launch {
            // LG/Samsung обычно поднимают Wi-Fi через 4–8 секунд после включения по ИК
            val delays = listOf(4500L, 5500L)
            for (waitMs in delays) {
                delay(waitMs)
                if (userInitiatedDisconnect || _connectionState.value is ConnectionState.Connected) {
                    return@launch
                }
                connect(device, cancelWakeJob = false)
                delay(4000L)
                if (_connectionState.value is ConnectionState.Connected ||
                    _connectionState.value is ConnectionState.PairingRequired
                ) {
                    return@launch
                }
            }
        }
    }

    suspend fun moveCursor(dx: Float, dy: Float, isDown: Boolean = false): Result<Unit> {
        val adapter = activeAdapter
            ?: return Result.failure(IllegalStateException("Нет активного подключения"))
        return adapter.moveCursor(dx, dy, isDown)
    }

    suspend fun longPress(command: RemoteCommand): Result<Unit> {
        val adapter = activeAdapter
            ?: return Result.failure(IllegalStateException("Сначала подключитесь к телевизору"))
        return adapter.longPress(command)
    }

    suspend fun clickCursor(rightClick: Boolean = false): Result<Unit> {
        val adapter = activeAdapter
            ?: return Result.failure(IllegalStateException("Нет активного подключения"))
        return adapter.clickCursor(rightClick)
    }

    suspend fun scrollCursor(dx: Float, dy: Float): Result<Unit> {
        val adapter = activeAdapter
            ?: return Result.failure(IllegalStateException("Нет активного подключения"))
        return adapter.scrollCursor(dx, dy)
    }

    suspend fun sendText(text: String): Result<Unit> {
        val adapter = activeAdapter
            ?: return Result.failure(IllegalStateException("Нет активного подключения"))
        return adapter.sendText(text).also { res ->
            res.exceptionOrNull()?.message?.let { emitNotice(it) }
        }
    }

    suspend fun sendBackspace(): Result<Unit> {
        val adapter = activeAdapter
            ?: return Result.failure(IllegalStateException("Нет активного подключения"))
        return adapter.sendBackspace()
    }

    suspend fun sendEnter(): Result<Unit> {
        val adapter = activeAdapter
            ?: return Result.failure(IllegalStateException("Нет активного подключения"))
        return adapter.sendEnter()
    }

    private suspend fun handleAdapterEvent(event: AdapterEvent) {
        when (event) {
            is AdapterEvent.Connecting -> {
                _connectionState.value = ConnectionState.Connecting(event.device)
            }
            is AdapterEvent.PairingRequired -> {
                _connectionState.value = ConnectionState.PairingRequired(
                    device = event.device,
                    requiresPinInput = event.requiresPinInput,
                    promptMessage = event.promptMessage
                )
            }
            is AdapterEvent.TokenUpdated -> {
                lastAttemptedDevice = event.device.copy(pairingToken = event.newToken)
                tvRepository.saveConnectedTv(lastAttemptedDevice!!)
            }
            is AdapterEvent.Connected -> {
                lastNoticeText = null
                lastNoticeAtMs = 0L
                lastPowerOffAtMs = 0L
                wakeReconnectJob?.cancel()
                lastAttemptedDevice = event.device
                tvRepository.saveConnectedTv(event.device)
                _connectionState.value = ConnectionState.Connected(event.device, event.capabilities)
            }
            is AdapterEvent.Disconnected -> {
                if (lastPowerOffAtMs > 0L && System.currentTimeMillis() - lastPowerOffAtMs < 15_000L) {
                    lastPowerOffAtMs = 0L
                    reconnectJob?.cancel()
                    _connectionState.value = ConnectionState.Disconnected
                    val hint = if (irBlaster?.hasIrEmitter == true) {
                        "Телевизор выключен. Нажмите Питание снова, чтобы включить по ИК-порту"
                    } else {
                        "Телевизор выключен"
                    }
                    emitNotice(hint)
                    return
                }
                if (!wifiMonitor.isWifiAvailable.value) {
                    _connectionState.value = ConnectionState.NoWifi()
                    return
                }
                if (userInitiatedDisconnect) {
                    _connectionState.value = ConnectionState.Disconnected
                    return
                }
                // Первую ошибку показываем сразу, чтобы пользователь видел причину и в окне поиска
                if (event.isError && _connectionState.value !is ConnectionState.Reconnecting) {
                    emitNotice(event.reason)
                }
                val settings = settingsDataStore.settings.first()
                if (event.isError && settings.autoReconnect && lastAttemptedDevice != null) {
                    scheduleAutoReconnect(event.device, event.reason)
                } else {
                    _connectionState.value = if (event.isError) {
                        ConnectionState.Error(event.device, event.reason)
                    } else {
                        ConnectionState.Disconnected
                    }
                }
            }
            is AdapterEvent.InfoNotice -> {
                emitNotice(event.message)
            }
        }
    }

    private fun scheduleAutoReconnect(device: TvDevice, reason: String) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val delays = listOf(1500L, 3000L, 5000L)
            for ((index, waitMs) in delays.withIndex()) {
                if (userInitiatedDisconnect || !wifiMonitor.isWifiAvailable.value) return@launch
                _connectionState.value = ConnectionState.Reconnecting(device, index + 1, reason)
                delay(waitMs)
                if (userInitiatedDisconnect || !wifiMonitor.isWifiAvailable.value) return@launch

                teardownActiveAdapter()
                val adapter = adapterFactory.create(device.platform)
                activeAdapter = adapter
                var succeeded = false
                adapterEventsJob = scope.launch {
                    adapter.events.collect { ev ->
                        if (ev is AdapterEvent.Connected) succeeded = true
                        handleAdapterEvent(ev)
                    }
                }
                adapter.connect(device)
                delay(4000L)
                if (succeeded || _connectionState.value is ConnectionState.Connected ||
                    _connectionState.value is ConnectionState.PairingRequired
                ) {
                    return@launch
                }
            }
            _connectionState.value = ConnectionState.Error(
                device = device,
                message = reason,
                recoverable = true
            )
        }
    }

    private suspend fun teardownActiveAdapter() {
        adapterEventsJob?.cancel()
        adapterEventsJob = null
        runCatching { activeAdapter?.disconnect() }
        activeAdapter = null
    }

    private fun currentConnectedDevice(): TvDevice? {
        return (_connectionState.value as? ConnectionState.Connected)?.device
    }
}
