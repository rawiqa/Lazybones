package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LazybonesApp
import com.example.core.model.AppSettings
import com.example.core.model.ConnectionState
import com.example.core.model.ControlMode
import com.example.core.model.RemoteCommand
import com.example.core.model.TouchpadPointerMode
import com.example.core.touchpad.TouchpadEngine
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import com.example.discovery.NoRemoteServiceException
import com.example.info.TvInfoMonitor
import com.example.info.TvInfoState
import com.example.sensors.VoiceRecognitionState
import com.example.update.ReleaseInfo
import com.example.update.UpdateState
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RemoteViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LazybonesApp
    private val connectionManager = app.connectionManager
    private val discoveryManager = app.discoveryManager
    private val tvRepository = app.tvRepository
    private val settingsStore = app.settingsDataStore
    private val feedbackManager = app.feedbackManager
    private val voiceHelper = app.voiceInputHelper
    private val updateManager = app.updateManager

    val connectionState: StateFlow<ConnectionState> = connectionManager.connectionState
    val discoveredDevices: StateFlow<List<TvDevice>> = discoveryManager.discoveredDevices
    val isScanning: StateFlow<Boolean> = discoveryManager.isScanning
    val scanMessage: StateFlow<String?> = discoveryManager.scanMessage
    val isWifiAvailable: StateFlow<Boolean> = app.wifiMonitor.isWifiAvailable

    val savedTvs: StateFlow<List<TvDevice>> = tvRepository.savedTvs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val tvInfoMonitor = TvInfoMonitor(app.httpClient)

    /** Данные для карточки «Состояние ТВ»: живут, пока есть подключение и экран на виду. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val tvInfo: StateFlow<TvInfoState?> = connectionState
        .map { (it as? ConnectionState.Connected)?.device }
        .distinctUntilChangedBy { it?.id }
        .flatMapLatest { d -> if (d == null) flowOf(null) else tvInfoMonitor.observe(d) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val settings: StateFlow<AppSettings> = settingsStore.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings()
    )

    val scanLog: StateFlow<List<String>> = discoveryManager.scanLog

    val updateState: StateFlow<UpdateState> = updateManager.state
    /** Версия, для которой человек нажал «Позже»: диалог по ней больше не показываем. */
    private val _dismissedUpdate = MutableStateFlow<String?>(null)
    val dismissedUpdate: StateFlow<String?> = _dismissedUpdate.asStateFlow()

    fun checkForUpdates() {
        _dismissedUpdate.value = null
        updateManager.check(auto = false)
    }
    fun downloadUpdate(info: ReleaseInfo) {
        _dismissedUpdate.value = null
        updateManager.download(info)
    }
    fun dismissUpdate(version: String) { _dismissedUpdate.value = version }
    fun canInstallUpdates(): Boolean = updateManager.canInstall()
    fun unknownSourcesIntent() = updateManager.unknownSourcesIntent()
    fun installIntent(file: java.io.File) = updateManager.installIntent(file)

    val voiceState: StateFlow<VoiceRecognitionState> = voiceHelper.state
    val isVoiceAvailable: Boolean get() = voiceHelper.isAvailable

    private val _activeMode = MutableStateFlow(ControlMode.CLASSIC_REMOTE)
    val activeMode: StateFlow<ControlMode> = _activeMode.asStateFlow()

    private val _touchpadPointerMode = MutableStateFlow(TouchpadPointerMode.HARDWARE_CURSOR)
    val touchpadPointerMode: StateFlow<TouchpadPointerMode> = _touchpadPointerMode.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val uiMessages = _uiMessages.asSharedFlow()

    private val _showTextInputSheet = MutableStateFlow(false)
    val showTextInputSheet: StateFlow<Boolean> = _showTextInputSheet.asStateFlow()

    private val _showVoiceDialog = MutableStateFlow(false)
    val showVoiceDialog: StateFlow<Boolean> = _showVoiceDialog.asStateFlow()

    private val touchpadEngine = TouchpadEngine()

    init {
        selectDefaultMode()
        viewModelScope.launch {
            val auto = settingsStore.settings.first().autoCheckUpdates
            if (auto) updateManager.check(auto = true)
        }
        viewModelScope.launch {
            connectionManager.notices.collect { _uiMessages.emit(it) }
        }
        // Automatically select best touchpad mode whenever connected TV capabilities update
        viewModelScope.launch {
            connectionState.collect { state ->
                if (state is ConnectionState.Connected) {
                    _touchpadPointerMode.value = if (state.capabilities.supportsHardwareCursor) {
                        TouchpadPointerMode.HARDWARE_CURSOR
                    } else {
                        TouchpadPointerMode.FOCUS_NAVIGATION
                    }
                }
            }
        }
    }

    fun selectMode(mode: ControlMode) {
        _activeMode.value = mode
    }

    /** Открывает режим, выбранный человеком по умолчанию (виджет, запуск приложения). */
    fun selectDefaultMode() {
        viewModelScope.launch { _activeMode.value = settingsStore.settings.first().defaultControlMode }
    }

    fun startDiscovery() {
        discoveryManager.startScan()
    }

    fun stopDiscovery() {
        discoveryManager.stopScan()
    }

    fun connectToDevice(device: TvDevice) {
        connectionManager.connect(device)
    }

    private val _noRemoteService = MutableStateFlow<NoRemoteServiceException?>(null)
    /** Не null — показываем окно «на устройстве нет службы пульта Android TV». */
    val noRemoteService: StateFlow<NoRemoteServiceException?> = _noRemoteService.asStateFlow()

    fun dismissNoRemoteService() {
        _noRemoteService.value = null
    }

    fun connectByManualIp(ip: String, platform: TvPlatform?) {
        viewModelScope.launch {
            discoveryManager.probeManualIp(ip, platform)
                .onSuccess { device ->
                    connectionManager.connect(device)
                }
                .onFailure { err ->
                    if (err is NoRemoteServiceException) {
                        _noRemoteService.value = err
                    } else {
                        _uiMessages.emit(err.message ?: "Не удалось подключиться к $ip")
                    }
                }
        }
    }

    fun submitPairingPin(pin: String) {
        connectionManager.submitPairingPin(pin)
    }

    fun disconnect() {
        connectionManager.disconnect()
    }

    fun retryConnection() {
        connectionManager.retryLastConnection()
    }

    fun removeSavedTv(id: String) {
        viewModelScope.launch { tvRepository.removeTv(id) }
    }

    fun sendCommand(command: RemoteCommand, heavyFeedback: Boolean = false) {
        val currentSettings = settings.value
        feedbackManager.performTap(
            hapticEnabled = currentSettings.hapticEnabled,
            soundEnabled = currentSettings.soundEffectsEnabled,
            heavy = heavyFeedback
        )
        viewModelScope.launch {
            connectionManager.sendCommand(command)
        }
    }

    // --- Touchpad Controls ---

    fun setTouchpadPointerMode(mode: TouchpadPointerMode) {
        val connected = connectionState.value as? ConnectionState.Connected
        if (mode == TouchpadPointerMode.HARDWARE_CURSOR && connected != null && !connected.capabilities.supportsHardwareCursor) {
            viewModelScope.launch {
                _uiMessages.emit(
                    connected.capabilities.cursorLimitationNote
                        ?: "Этот телевизор не поддерживает аппаратный курсор; активен режим навигации фокусом."
                )
            }
            _touchpadPointerMode.value = TouchpadPointerMode.FOCUS_NAVIGATION
            return
        }
        _touchpadPointerMode.value = mode
    }

    /** Вызывается в начале каждого касания: сбрасывает накопленные остатки прошлого жеста. */
    fun onTouchpadGestureStart() = touchpadEngine.reset()

    /** dx/dy — смещение пальца в dp. */
    fun onTouchpadMove(dx: Float, dy: Float, isHoldingDrag: Boolean = false) {
        val s = settings.value
        val connected = connectionState.value as? ConnectionState.Connected
        val useHardwareCursor = _touchpadPointerMode.value == TouchpadPointerMode.HARDWARE_CURSOR &&
            (connected?.capabilities?.supportsHardwareCursor == true)

        if (useHardwareCursor) {
            val move = touchpadEngine.cursorMove(dx, dy, s.touchpadSensitivity, s.touchpadInvertDirection) ?: return
            viewModelScope.launch {
                connectionManager.moveCursor(move.first.toFloat(), move.second.toFloat(), isHoldingDrag)
            }
        } else {
            val cmd = touchpadEngine.focusStep(dx, dy, s.touchpadSensitivity, s.touchpadInvertDirection) ?: return
            feedbackManager.performTap(s.hapticEnabled, false)
            viewModelScope.launch { connectionManager.sendCommand(cmd) }
        }
    }

    fun onTouchpadTap() {
        val s = settings.value
        feedbackManager.performTap(s.hapticEnabled, s.soundEffectsEnabled)
        val connected = connectionState.value as? ConnectionState.Connected
        val useHardwareCursor = _touchpadPointerMode.value == TouchpadPointerMode.HARDWARE_CURSOR &&
            (connected?.capabilities?.supportsHardwareCursor == true)
        viewModelScope.launch {
            if (useHardwareCursor) {
                connectionManager.clickCursor(rightClick = false)
            } else {
                connectionManager.sendCommand(RemoteCommand.OK)
            }
        }
    }

    /** Долгое касание тачпада = удержание OK (контекстное меню в плеерах и лаунчерах). */
    private var lastRepeatAtMs = 0L

    /** Повтор команды при удержании кнопки: без вибро и звука, не чаще раза в ~100 мс. */
    fun sendRepeatCommand(command: RemoteCommand) {
        val now = System.currentTimeMillis()
        if (now - lastRepeatAtMs < 100L) return
        lastRepeatAtMs = now
        viewModelScope.launch { connectionManager.sendCommand(command) }
    }

    /** Долгое нажатие кнопки пульта (удержание OK и т. п.). */
    fun longPressCommand(command: RemoteCommand) {
        val s = settings.value
        feedbackManager.performTap(s.hapticEnabled, s.soundEffectsEnabled, heavy = true)
        viewModelScope.launch { connectionManager.longPress(command) }
    }

    /** Кнопка громкости телефона → громкость ТВ. [repeat] — системный автоповтор при удержании. */
    fun onPhoneVolumeKey(up: Boolean, repeat: Boolean) {
        val cmd = if (up) RemoteCommand.VOL_UP else RemoteCommand.VOL_DOWN
        if (repeat) sendRepeatCommand(cmd) else {
            lastRepeatAtMs = System.currentTimeMillis()
            sendCommand(cmd, false)
        }
    }

    fun savedMac(tv: TvDevice): String? = app.macStore.get(tv.id)

    /** Сохраняет MAC телевизора для включения по Wi-Fi. Пустая строка — очистить. false — неверный формат. */
    fun setSavedMac(tv: TvDevice, text: String): Boolean {
        if (text.isBlank()) { app.macStore.remove(tv.id); return true }
        val mac = com.example.wake.WakeOnLanLogic.normalizeMac(text) ?: return false
        app.macStore.set(tv.id, mac)
        return true
    }

    fun onTouchpadLongPress() {
        val connected = connectionState.value as? ConnectionState.Connected
        val useHardwareCursor = _touchpadPointerMode.value == TouchpadPointerMode.HARDWARE_CURSOR &&
            (connected?.capabilities?.supportsHardwareCursor == true)
        // С аппаратным курсором удержание — это перетаскивание, его обрабатывает сам курсор.
        if (useHardwareCursor) return
        val s = settings.value
        feedbackManager.performTap(s.hapticEnabled, s.soundEffectsEnabled, heavy = true)
        viewModelScope.launch { connectionManager.longPress(RemoteCommand.OK) }
    }

    fun onTouchpadDoubleTap() {
        val s = settings.value
        feedbackManager.performTap(s.hapticEnabled, s.soundEffectsEnabled, heavy = true)
        val connected = connectionState.value as? ConnectionState.Connected
        val useHardwareCursor = _touchpadPointerMode.value == TouchpadPointerMode.HARDWARE_CURSOR &&
            (connected?.capabilities?.supportsHardwareCursor == true)
        viewModelScope.launch {
            if (useHardwareCursor) {
                connectionManager.clickCursor(rightClick = false)
                delay(70)
                connectionManager.clickCursor(rightClick = false)
            } else {
                connectionManager.sendCommand(RemoteCommand.ENTER)
            }
        }
    }

    /** dx/dy — смещение двух пальцев в dp. */
    fun onTouchpadTwoFingerScroll(dx: Float, dy: Float) {
        val s = settings.value
        val connected = connectionState.value as? ConnectionState.Connected
        val supportsHardwareScroll = connected?.capabilities?.supportsScroll == true &&
            _touchpadPointerMode.value == TouchpadPointerMode.HARDWARE_CURSOR
        val sign = if (s.touchpadInvertDirection) -1f else 1f

        if (supportsHardwareScroll) {
            viewModelScope.launch {
                connectionManager.scrollCursor(dx * sign * 2f, dy * sign * 2f)
            }
        } else {
            val cmd = touchpadEngine.scrollStep(dy, s.touchpadInvertDirection) ?: return
            feedbackManager.performTap(s.hapticEnabled, false)
            viewModelScope.launch { connectionManager.sendCommand(cmd) }
        }
    }

    // --- Text & Voice Input ---

    fun openTextInputSheet() {
        _showTextInputSheet.value = true
    }

    fun closeTextInputSheet() {
        _showTextInputSheet.value = false
    }

    fun sendTextToTv(text: String) {
        viewModelScope.launch {
            connectionManager.sendText(text).onSuccess {
                feedbackManager.performTap(settings.value.hapticEnabled, settings.value.soundEffectsEnabled)
            }
        }
    }

    fun sendBackspaceToTv() {
        viewModelScope.launch {
            connectionManager.sendBackspace()
        }
    }

    fun sendEnterToTv() {
        viewModelScope.launch {
            connectionManager.sendEnter()
        }
    }

    fun openVoiceDialog() {
        _showVoiceDialog.value = true
    }

    fun closeVoiceDialog() {
        voiceHelper.stopListening()
        voiceHelper.resetState()
        _showVoiceDialog.value = false
    }

    fun triggerTvVoiceAssist() {
        sendCommand(RemoteCommand.VOICE_ASSIST, heavyFeedback = true)
    }

    fun startPhoneVoiceDictation(languageTag: String) {
        voiceHelper.startListening(languageTag)
    }

    fun stopPhoneVoiceDictation() {
        voiceHelper.stopListening()
    }

    fun sendVoiceTranscriptToTv(transcript: String) {
        viewModelScope.launch {
            connectionManager.sendText(transcript).onSuccess {
                delay(100)
                connectionManager.sendEnter()
                closeVoiceDialog()
            }
        }
    }

    // --- Settings ---

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsStore.update(transform) }
    }

    fun resetAllSettings() {
        viewModelScope.launch {
            settingsStore.resetToDefaults()
            _uiMessages.emit("Настройки сброшены по умолчанию")
        }
    }

    override fun onCleared() {
        voiceHelper.stopListening()
        super.onCleared()
    }
}
