package com.example.core.model

enum class RemoteCommand {
    POWER,
    HOME,
    BACK,
    MENU,
    SETTINGS,
    OK,
    UP,
    DOWN,
    LEFT,
    RIGHT,
    VOL_UP,
    VOL_DOWN,
    MUTE,
    CH_UP,
    CH_DOWN,
    PLAY,
    PAUSE,
    PLAY_PAUSE,
    STOP,
    PREVIOUS,
    NEXT,
    REWIND,
    FAST_FORWARD,
    VOICE_ASSIST,
    RETURN_PREV,
    DIGIT_0,
    DIGIT_1,
    DIGIT_2,
    DIGIT_3,
    DIGIT_4,
    DIGIT_5,
    DIGIT_6,
    DIGIT_7,
    DIGIT_8,
    DIGIT_9,
    DEL,
    ENTER
}

enum class ControlMode {
    CLASSIC_REMOTE,
    TOUCHPAD
}

enum class TouchpadPointerMode {
    HARDWARE_CURSOR,
    FOCUS_NAVIGATION
}

data class TvCapabilities(
    val platformName: String,
    val supportsPower: Boolean = true,
    val supportsDpad: Boolean = true,
    val supportsVolume: Boolean = true,
    val supportsChannels: Boolean = true,
    val supportsMediaControls: Boolean = true,
    val supportsNumericKeys: Boolean = true,
    val supportsHardwareCursor: Boolean = false,
    val supportsScroll: Boolean = false,
    val supportsTextInput: Boolean = true,
    val supportsVoiceAssistKey: Boolean = false,
    val requiresPairing: Boolean = true,
    val cursorLimitationNote: String? = null,
    val voiceLimitationNote: String? = null
)

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class NoWifi(val message: String = "Wi-Fi не подключён. Подключите смартфон к той же сети, что и телевизор.") : ConnectionState
    data class Connecting(val device: TvDevice) : ConnectionState
    data class PairingRequired(
        val device: TvDevice,
        val requiresPinInput: Boolean,
        val promptMessage: String
    ) : ConnectionState
    data class Connected(
        val device: TvDevice,
        val capabilities: TvCapabilities
    ) : ConnectionState
    data class Reconnecting(
        val device: TvDevice,
        val attempt: Int,
        val reason: String
    ) : ConnectionState
    data class Error(
        val device: TvDevice?,
        val message: String,
        val recoverable: Boolean = true
    ) : ConnectionState
}
