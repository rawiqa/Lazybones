package com.example.protocols

import com.example.core.model.RemoteCommand
import com.example.core.model.TvCapabilities
import com.example.core.model.TvDevice
import kotlinx.coroutines.flow.Flow

sealed interface AdapterEvent {
    data class Connecting(val device: TvDevice) : AdapterEvent
    data class PairingRequired(
        val device: TvDevice,
        val requiresPinInput: Boolean,
        val promptMessage: String
    ) : AdapterEvent
    data class TokenUpdated(val device: TvDevice, val newToken: String) : AdapterEvent
    data class Connected(val device: TvDevice, val capabilities: TvCapabilities) : AdapterEvent
    data class Disconnected(val device: TvDevice, val reason: String, val isError: Boolean = false) : AdapterEvent
    data class InfoNotice(val message: String) : AdapterEvent
}

interface TvProtocolAdapter {
    val capabilities: TvCapabilities
    val events: Flow<AdapterEvent>

    suspend fun connect(device: TvDevice)
    suspend fun submitPairingPin(pin: String): Result<Unit>
    suspend fun disconnect()

    suspend fun sendCommand(command: RemoteCommand): Result<Unit>

    /** Долгое нажатие кнопки (как удержание на настоящем пульте). По умолчанию — обычное нажатие. */
    suspend fun longPress(command: RemoteCommand): Result<Unit> = sendCommand(command)
    suspend fun moveCursor(dx: Float, dy: Float, isDown: Boolean = false): Result<Unit>
    suspend fun clickCursor(rightClick: Boolean = false): Result<Unit>
    suspend fun scrollCursor(dx: Float, dy: Float): Result<Unit>

    suspend fun sendText(text: String): Result<Unit>
    suspend fun sendBackspace(): Result<Unit>
    suspend fun sendEnter(): Result<Unit>
}
