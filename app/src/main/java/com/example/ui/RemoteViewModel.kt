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
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import com.example.sensors.VoiceRecognitionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.abs

class RemoteViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LazybonesApp
    private val connectionManager = app.connectionManager
    private val discoveryManager = app.discoveryManager
    private val tvRepository = app.tvRepository
    private val settingsStore = app.settingsDataStore
    private val feedbackManager = app.feedbackManager
    private val voiceHelper = app.voiceInputHelper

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

    val settings: StateFlow<AppSettings> = settingsStore.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings()
    )

    val voiceState: StateFlow<VoiceRecognitionState> = voiceHelper.state
    val isVoiceAvailable: Boolean get() = voiceHelper.isAvailable

    private val _activeMode = MutableStateFlow(ControlMode.CLASSIC_REMOTE)
    val activeMode: StateFlow<ControlMode> = _activeMode.asStateFlow()

    private val _touchpadPointerMode = MutableStateFlow(TouchpadPointerMode.HARDWARE_CURSOR)
    val touchpadPointerMode: StateFlow<TouchpadPointerMode> = _touchpadPointerMode.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val uiMessages = _uiMessages.asSharedFlow()

    private val _showTextInputSheet = MutableStateFlow(false)
    val showTextInputSheet: StateFlow<Boolean> = _showTextInputSheet.asStateFlow()

    private val _showVoiceDialog = MutableStateFlow(false)
    val showVoiceDialog: StateFlow<Boolean> = _showVoiceDialog.asStateFlow()

    private var dpadAccumX = 0f
    private var dpadAccumY = 0f
    private var scrollAccumY = 0f
    private var lastTouchpadStepMs = 0L

    init {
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

    fun startDiscovery() {
        discoveryManager.startScan()
    }

    fun stopDiscovery() {
        discoveryManager.stopScan()
    }

    fun connectToDevice(device: TvDevice) {
        connectionManager.connect(device)
    }

    fun connectByManualIp(ip: String, platform: TvPlatform?) {
        viewModelScope.launch {
            discoveryManager.probeManualIp(ip, platform)
                .onSuccess { device ->
                    connectionManager.connect(device)
                }
                .onFailure { err ->
                    _uiMessages.emit(err.message ?: "Не удалось подключиться к $ip")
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

    fun onTouchpadMove(dx: Float, dy: Float, isHoldingDrag: Boolean = false) {
        val s = settings.value
        val sign = if (s.touchpadInvertDirection) -1f else 1f
        val scaledDx = dx * s.touchpadSensitivity * s.touchpadSpeed * s.cursorSpeed * sign
        val scaledDy = dy * s.touchpadSensitivity * s.touchpadSpeed * s.cursorSpeed * sign

        val connected = connectionState.value as? ConnectionState.Connected
        val useHardwareCursor = _touchpadPointerMode.value == TouchpadPointerMode.HARDWARE_CURSOR &&
            (connected?.capabilities?.supportsHardwareCursor == true)

        viewModelScope.launch {
            if (useHardwareCursor) {
                connectionManager.moveCursor(scaledDx, scaledDy, isHoldingDrag)
            } else {
                dpadAccumX += scaledDx
                dpadAccumY += scaledDy
                val threshold = 48f
                val now = System.currentTimeMillis()
                if (now - lastTouchpadStepMs < 95L) return@launch

                when {
                    abs(dpadAccumX) >= threshold && abs(dpadAccumX) >= abs(dpadAccumY) -> {
                        val cmd = if (dpadAccumX > 0) RemoteCommand.RIGHT else RemoteCommand.LEFT
                        dpadAccumX = 0f
                        dpadAccumY = 0f
                        lastTouchpadStepMs = now
                        feedbackManager.performTap(s.hapticEnabled, false)
                        connectionManager.sendCommand(cmd)
                    }
                    abs(dpadAccumY) >= threshold && abs(dpadAccumY) > abs(dpadAccumX) -> {
                        val cmd = if (dpadAccumY > 0) RemoteCommand.DOWN else RemoteCommand.UP
                        dpadAccumX = 0f
                        dpadAccumY = 0f
                        lastTouchpadStepMs = now
                        feedbackManager.performTap(s.hapticEnabled, false)
                        connectionManager.sendCommand(cmd)
                    }
                }
            }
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

    fun onTouchpadTwoFingerScroll(dx: Float, dy: Float) {
        val s = settings.value
        val sign = if (s.touchpadInvertDirection) -1f else 1f
        val connected = connectionState.value as? ConnectionState.Connected
        val supportsHardwareScroll = connected?.capabilities?.supportsScroll == true &&
            _touchpadPointerMode.value == TouchpadPointerMode.HARDWARE_CURSOR

        viewModelScope.launch {
            if (supportsHardwareScroll) {
                connectionManager.scrollCursor(dx * sign * 0.6f, dy * sign * 0.6f)
            } else {
                scrollAccumY += dy * sign
                val now = System.currentTimeMillis()
                if (abs(scrollAccumY) >= 42f && now - lastTouchpadStepMs >= 110L) {
                    val cmd = if (scrollAccumY > 0) RemoteCommand.DOWN else RemoteCommand.UP
                    scrollAccumY = 0f
                    lastTouchpadStepMs = now
                    feedbackManager.performTap(s.hapticEnabled, false)
                    connectionManager.sendCommand(cmd)
                }
            }
        }
    }

    fun resetTouchpadCalibration() {
        dpadAccumX = 0f
        dpadAccumY = 0f
        scrollAccumY = 0f
        viewModelScope.launch { _uiMessages.emit("Калибровка тачпада сброшена") }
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
