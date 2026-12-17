package com.example.protocols

import android.os.Build
import com.example.security.CertificatePinStore
import android.view.KeyEvent
import com.example.core.model.RemoteCommand
import com.example.core.model.TvCapabilities
import com.example.core.model.TvDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.security.cert.X509Certificate
import javax.net.ssl.SSLSocket
import kotlin.math.abs

/**
 * Real implementation of Google Android TV Remote Service v2:
 * - Port 6467: mTLS Pairing (6-hex-digit PIN verification via SHA-256 cert hash)
 * - Port 6466: mTLS Remote Control (RemoteConfigure, RemotePing, RemoteKeyInject, RemoteImeBatchEdit)
 */
class AndroidTvRemoteAdapter(
    private val keyStore: AndroidTvKeyStore,
    private val pinStore: CertificatePinStore = CertificatePinStore()
) : TvProtocolAdapter {

    companion object {
        const val REMOTE_PORT = 6466
        const val PAIRING_PORT = 6467
        private const val PROTOCOL_VERSION = 2
        private const val STATUS_OK = 200
        private const val FEATURES_MASK = 622 // KEY | POWER | VOLUME | IME
        private const val DIRECTION_START_LONG = 1
        private const val DIRECTION_END_LONG = 2
        private const val DIRECTION_SHORT = 3
        private const val LONG_PRESS_HOLD_MS = 700L
    }

    override val capabilities = TvCapabilities(
        platformName = "Android TV / Google TV (Remote v2)",
        supportsPower = true,
        supportsDpad = true,
        supportsVolume = true,
        supportsChannels = true,
        supportsMediaControls = true,
        supportsNumericKeys = true,
        supportsHardwareCursor = false,
        supportsScroll = false,
        supportsTextInput = true,
        supportsVoiceAssistKey = true,
        requiresPairing = true,
        cursorLimitationNote = "Протокол Android TV Remote v2 не поддерживает аппаратный курсор мыши. Тачпад автоматически использует навигацию фокусом (D-Pad).",
        voiceLimitationNote = "Кнопка микрофона активирует голосовой ассистент на самом ТВ; для диктовки с телефона используйте голосовой ввод текста."
    )

    private val _events = MutableSharedFlow<AdapterEvent>(extraBufferCapacity = 32)
    override val events: Flow<AdapterEvent> = _events.asSharedFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()

    private var currentDevice: TvDevice? = null
    private var remoteSocket: SSLSocket? = null
    private var remoteOutput: OutputStream? = null
    private var readerJob: Job? = null

    private var pairingSocket: SSLSocket? = null
    private var pairingOutput: OutputStream? = null
    private var pairingInput: InputStream? = null
    private var pairingServerCert: X509Certificate? = null

    private var imeCounter = 0
    private var fieldCounter = 0
    /** ТВ уже сообщал, что на экране есть поле ввода (ime_key_inject / ime_show_request). */
    @Volatile private var imeFieldSeen = false

    override suspend fun connect(device: TvDevice) {
        disconnect()
        currentDevice = device
        imeCounter = 0
        fieldCounter = 0
        imeFieldSeen = false
        _events.emit(AdapterEvent.Connecting(device))

        withContext(Dispatchers.IO) {
            try {
                openRemoteChannel(device)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                val needsPairing = device.pairingToken.isNullOrBlank() ||
                    msg.contains("bad_certificate", ignoreCase = true) ||
                    msg.contains("certificate", ignoreCase = true) ||
                    msg.contains("handshake", ignoreCase = true) ||
                    msg.contains("closed", ignoreCase = true) ||
                    msg.contains("reset", ignoreCase = true)

                if (needsPairing) {
                    startPairingFlow(device)
                } else {
                    _events.emit(
                        AdapterEvent.Disconnected(
                            device,
                            "Не удалось подключиться к Android TV (${device.ipAddress}:$REMOTE_PORT): $msg",
                            isError = true
                        )
                    )
                }
            }
        }
    }

    private suspend fun openRemoteChannel(device: TvDevice) {
        val port = if (device.port in 1..65535 && device.port != PAIRING_PORT) device.port else REMOTE_PORT
        var capturedServerCert: X509Certificate? = null
        val sslContext = keyStore.createSslContext("${device.ipAddress}:$port", pinStore) { capturedServerCert = it }

        val socket = sslContext.socketFactory.createSocket() as SSLSocket
        socket.soTimeout = 15_000
        socket.connect(InetSocketAddress(device.ipAddress, port), 5_000)
        socket.startHandshake()
        socket.soTimeout = 0

        val input = socket.inputStream
        val output = socket.outputStream
        remoteSocket = socket
        remoteOutput = output

        // Expect RemoteConfigure from TV
        val firstFrame = ProtoWire.readFramedMessage(input)
        val firstFields = ProtoWire.decodeFields(firstFrame)
        val configureField = firstFields.firstOrNull { it.number == 1 }
        if (configureField == null) {
            // If TV immediately closed or rejected un-paired cert
            socket.close()
            throw IllegalStateException("TV did not send RemoteConfigure; pairing required")
        }

        // Send client RemoteConfigure
        val clientConfigure = ProtoWire.Writer().apply {
            writeMessageField(1) {
                writeInt32Field(1, FEATURES_MASK)
                writeMessageField(2) {
                    writeStringField(1, Build.MODEL ?: "Android")
                    writeStringField(2, Build.MANUFACTURER ?: "Lazybones")
                    writeInt32Field(3, 1)
                    writeStringField(4, "1.0")
                    writeStringField(5, "com.aistudio.lazybones")
                }
            }
        }.toByteArray()
        writeMutex.withLock {
            ProtoWire.writeFramedMessage(output, clientConfigure)
        }

        // Wait for RemoteSetActive or RemoteStart, reply RemoteSetActive
        val setActivePayload = ProtoWire.Writer().apply {
            writeMessageField(2) {
                writeInt32Field(1, FEATURES_MASK)
            }
        }.toByteArray()
        writeMutex.withLock {
            ProtoWire.writeFramedMessage(output, setActivePayload)
        }

        val pairedToken = capturedServerCert?.encoded?.let {
            java.security.MessageDigest.getInstance("SHA-256").digest(it)
                .joinToString("") { b -> "%02x".format(b) }
        } ?: "paired"

        val updatedDevice = device.copy(pairingToken = pairedToken, port = port)
        currentDevice = updatedDevice
        _events.emit(AdapterEvent.TokenUpdated(updatedDevice, pairedToken))
        _events.emit(AdapterEvent.Connected(updatedDevice, capabilities))

        // Start background reader for Pings, IME state updates, and disconnect detection
        readerJob = scope.launch {
            try {
                while (true) {
                    val frame = ProtoWire.readFramedMessage(input)
                    handleRemoteMessage(frame, output)
                }
            } catch (_: CancellationException) {
                // Normal disconnect
            } catch (e: Exception) {
                val dev = currentDevice ?: device
                _events.emit(
                    AdapterEvent.Disconnected(
                        dev,
                        "Соединение с Android TV прервано: ${e.message ?: "разрыв связи"}",
                        isError = true
                    )
                )
            }
        }
    }

    private suspend fun handleRemoteMessage(frame: ByteArray, output: OutputStream) {
        val fields = ProtoWire.decodeFields(frame)
        for (field in fields) {
            when (field.number) {
                8 -> { // remote_ping_request
                    val pingFields = ProtoWire.decodeFields(field.bytes)
                    val val1 = pingFields.firstOrNull { it.number == 1 }?.varint?.toInt() ?: 0
                    val pong = ProtoWire.Writer().apply {
                        writeMessageField(9) {
                            writeInt32Field(1, val1)
                        }
                    }.toByteArray()
                    writeMutex.withLock {
                        ProtoWire.writeFramedMessage(output, pong)
                    }
                }
                AndroidTvIme.MSG_IME_KEY_INJECT -> {
                    val c = AndroidTvIme.parseKeyInject(field.bytes)
                    c.imeCounter?.let { imeCounter = it }
                    c.fieldCounter?.let { fieldCounter = it }
                    imeFieldSeen = true
                }
                AndroidTvIme.MSG_IME_SHOW_REQUEST -> {
                    AndroidTvIme.parseShowRequest(field.bytes).fieldCounter?.let { fieldCounter = it }
                    imeFieldSeen = true
                }
                3 -> { // remote_error
                    val errFields = ProtoWire.decodeFields(field.bytes)
                    val errMsg = errFields.firstOrNull { it.number == 2 }?.bytes?.toString(Charsets.UTF_8)
                    if (!errMsg.isNullOrBlank()) {
                        _events.emit(AdapterEvent.InfoNotice("Android TV: $errMsg"))
                    }
                }
            }
        }
    }

    private suspend fun startPairingFlow(device: TvDevice) {
        try {
            closePairingSocket()
            var serverCert: X509Certificate? = null
            val sslContext = keyStore.createSslContext("${device.ipAddress}:$PAIRING_PORT", pinStore) { serverCert = it }

            val socket = sslContext.socketFactory.createSocket() as SSLSocket
            socket.soTimeout = 10_000
            socket.connect(InetSocketAddress(device.ipAddress, PAIRING_PORT), 5_000)
            socket.startHandshake()

            pairingSocket = socket
            pairingInput = socket.inputStream
            pairingOutput = socket.outputStream
            pairingServerCert = serverCert

            // 1. PairingRequest
            val requestMsg = ProtoWire.Writer().apply {
                writeInt32Field(1, PROTOCOL_VERSION)
                writeInt32Field(2, STATUS_OK)
                writeMessageField(10) {
                    writeStringField(1, "Lazybones")
                    writeStringField(2, Build.MODEL ?: "Android Remote")
                }
            }.toByteArray()
            ProtoWire.writeFramedMessage(pairingOutput!!, requestMsg)

            val reqAck = ProtoWire.readFramedMessage(pairingInput!!)
            val reqAckStatus = ProtoWire.decodeFields(reqAck).firstOrNull { it.number == 2 }?.varint?.toInt()
            if (reqAckStatus != null && reqAckStatus != STATUS_OK) {
                throw IllegalStateException("TV rejected pairing request (status=$reqAckStatus)")
            }

            // 2. PairingOption: HEXADECIMAL (3), 6 digits, ROLE_TYPE_INPUT (1)
            val optionMsg = ProtoWire.Writer().apply {
                writeInt32Field(1, PROTOCOL_VERSION)
                writeInt32Field(2, STATUS_OK)
                writeMessageField(20) {
                    writeMessageField(1) { // input_encodings
                        writeInt32Field(1, 3) // ENCODING_TYPE_HEXADECIMAL
                        writeInt32Field(2, 6) // symbol_length
                    }
                    writeInt32Field(3, 1) // preferred_role = ROLE_TYPE_INPUT
                }
            }.toByteArray()
            ProtoWire.writeFramedMessage(pairingOutput!!, optionMsg)
            ProtoWire.readFramedMessage(pairingInput!!) // server PairingOption

            // 3. PairingConfiguration
            val configMsg = ProtoWire.Writer().apply {
                writeInt32Field(1, PROTOCOL_VERSION)
                writeInt32Field(2, STATUS_OK)
                writeMessageField(30) {
                    writeMessageField(1) {
                        writeInt32Field(1, 3) // ENCODING_TYPE_HEXADECIMAL
                        writeInt32Field(2, 6)
                    }
                    writeInt32Field(2, 1) // ROLE_TYPE_INPUT
                }
            }.toByteArray()
            ProtoWire.writeFramedMessage(pairingOutput!!, configMsg)
            ProtoWire.readFramedMessage(pairingInput!!) // PairingConfigurationAck

            _events.emit(
                AdapterEvent.PairingRequired(
                    device = device,
                    requiresPinInput = true,
                    promptMessage = "Введите 6-значный HEX-код с экрана телевизора «${device.name}»"
                )
            )
        } catch (e: Exception) {
            closePairingSocket()
            _events.emit(
                AdapterEvent.Disconnected(
                    device,
                    "Ошибка сопряжения Android TV (${device.ipAddress}:$PAIRING_PORT): ${e.message ?: "тайм-аут"}",
                    isError = true
                )
            )
        }
    }

    override suspend fun submitPairingPin(pin: String): Result<Unit> = withContext(Dispatchers.IO) {
        val device = currentDevice ?: return@withContext Result.failure(IllegalStateException("Нет активного устройства"))
        val output = pairingOutput ?: return@withContext Result.failure(IllegalStateException("Сессия сопряжения закрыта"))
        val input = pairingInput ?: return@withContext Result.failure(IllegalStateException("Сессия сопряжения закрыта"))
        val serverCert = pairingServerCert ?: return@withContext Result.failure(IllegalStateException("Отсутствует сертификат ТВ"))

        val normalized = pin.trim().uppercase()
        if (normalized.length != 6 || !normalized.all { it in '0'..'9' || it in 'A'..'F' }) {
            return@withContext Result.failure(IllegalArgumentException("Код должен состоять из 6 символов (0-9, A-F)"))
        }

        return@withContext runCatching {
            val clientCert = keyStore.getOrCreateIdentity().certificate
            val pinBytes = hexToBytes(normalized)
            val nonce = pinBytes.copyOfRange(1, 3) // last 4 hex chars = 2 bytes nonce
            val secretHash = keyStore.computePairingSecretHash(clientCert, serverCert, nonce)

            if (secretHash[0] != pinBytes[0]) {
                throw IllegalArgumentException("Неверный PIN-код сопряжения")
            }

            val secretMsg = ProtoWire.Writer().apply {
                writeInt32Field(1, PROTOCOL_VERSION)
                writeInt32Field(2, STATUS_OK)
                writeMessageField(40) {
                    writeBytesField(1, secretHash)
                }
            }.toByteArray()
            ProtoWire.writeFramedMessage(output, secretMsg)

            val secretAck = ProtoWire.readFramedMessage(input)
            val status = ProtoWire.decodeFields(secretAck).firstOrNull { it.number == 2 }?.varint?.toInt()
            if (status != STATUS_OK) {
                throw IllegalStateException("Телевизор отклонил код сопряжения (status=$status)")
            }

            closePairingSocket()
            openRemoteChannel(device)
        }.onFailure { err ->
            _events.emit(AdapterEvent.InfoNotice(err.message ?: "Ошибка проверки PIN"))
        }
    }

    override suspend fun sendCommand(command: RemoteCommand): Result<Unit> = withContext(Dispatchers.IO) {
        val keyCode = mapCommandToKeyCode(command)
            ?: return@withContext Result.failure(UnsupportedOperationException("Команда $command не поддерживается Android TV"))
        sendKeyCode(keyCode)
    }

    override suspend fun longPress(command: RemoteCommand): Result<Unit> = withContext(Dispatchers.IO) {
        val keyCode = mapCommandToKeyCode(command)
            ?: return@withContext Result.failure(UnsupportedOperationException("Команда $command не поддерживается Android TV"))
        // Нажали → держим → отпустили: ТВ сам распознаёт долгое нажатие по времени удержания.
        val down = sendKeyCode(keyCode, DIRECTION_START_LONG)
        if (down.isFailure) return@withContext down
        kotlinx.coroutines.delay(LONG_PRESS_HOLD_MS)
        sendKeyCode(keyCode, DIRECTION_END_LONG)
    }

    private suspend fun sendKeyCode(keyCode: Int, direction: Int = DIRECTION_SHORT): Result<Unit> {
        val output = remoteOutput ?: return Result.failure(IllegalStateException("Нет подключения к телевизору"))
        return runCatching {
            val payload = ProtoWire.Writer().apply {
                writeMessageField(10) { // remote_key_inject
                    writeInt32Field(1, keyCode)
                    writeInt32Field(2, direction)
                }
            }.toByteArray()
            writeMutex.withLock {
                ProtoWire.writeFramedMessage(output, payload)
            }
        }
    }

    override suspend fun moveCursor(dx: Float, dy: Float, isDown: Boolean): Result<Unit> {
        // Android TV Remote v2 does not expose a native hardware mouse pointer;
        // fallback cleanly to D-Pad focus navigation when significant movement accumulates.
        val threshold = 24f
        return when {
            abs(dx) >= abs(dy) && abs(dx) >= threshold -> {
                sendCommand(if (dx > 0) RemoteCommand.RIGHT else RemoteCommand.LEFT)
            }
            abs(dy) > abs(dx) && abs(dy) >= threshold -> {
                sendCommand(if (dy > 0) RemoteCommand.DOWN else RemoteCommand.UP)
            }
            else -> Result.success(Unit)
        }
    }

    override suspend fun clickCursor(rightClick: Boolean): Result<Unit> {
        return if (rightClick) sendCommand(RemoteCommand.BACK) else sendCommand(RemoteCommand.OK)
    }

    override suspend fun scrollCursor(dx: Float, dy: Float): Result<Unit> {
        val threshold = 20f
        return when {
            abs(dy) >= abs(dx) && abs(dy) >= threshold -> {
                sendCommand(if (dy > 0) RemoteCommand.DOWN else RemoteCommand.UP)
            }
            abs(dx) > threshold -> {
                sendCommand(if (dx > 0) RemoteCommand.RIGHT else RemoteCommand.LEFT)
            }
            else -> Result.success(Unit)
        }
    }

    override suspend fun sendText(text: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (remoteOutput == null) return@withContext Result.failure(IllegalStateException("Нет подключения к ТВ"))
        if (text.isEmpty()) return@withContext Result.success(Unit)
        if (!imeFieldSeen) {
            // ТВ не прислал данные поля ввода (часто после переподключения): печатаем клавишами.
            val plan = AndroidTvTextKeys.plan(text)
            if (plan != null) return@withContext typeViaKeys(plan)
            _events.emit(
                AdapterEvent.InfoNotice(
                    "На ТВ не выбрано поле ввода. Откройте поле на экране ТВ (нажмите OK на нём) и отправьте текст ещё раз."
                )
            )
        }
        return@withContext sendBatchEdit(text)
    }

    private suspend fun sendBatchEdit(text: String): Result<Unit> {
        val output = remoteOutput ?: return Result.failure(IllegalStateException("Нет подключения к ТВ"))
        return runCatching {
            val batchPayload = AndroidTvIme.buildBatchEdit(imeCounter, fieldCounter, text)
            writeMutex.withLock {
                ProtoWire.writeFramedMessage(output, batchPayload)
            }
        }
    }

    private suspend fun typeViaKeys(plan: List<KeyStroke>): Result<Unit> {
        for (stroke in plan) {
            if (stroke.shift) sendKeyCode(KeyEvent.KEYCODE_SHIFT_LEFT, DIRECTION_START_LONG)
            val r = sendKeyCode(stroke.keyCode, DIRECTION_SHORT)
            if (stroke.shift) sendKeyCode(KeyEvent.KEYCODE_SHIFT_LEFT, DIRECTION_END_LONG)
            if (r.isFailure) return r
            kotlinx.coroutines.delay(25)
        }
        return Result.success(Unit)
    }

    override suspend fun sendBackspace(): Result<Unit> = sendKeyCode(KeyEvent.KEYCODE_DEL)

    override suspend fun sendEnter(): Result<Unit> = sendKeyCode(KeyEvent.KEYCODE_ENTER)

    override suspend fun disconnect() {
        readerJob?.cancel()
        readerJob = null
        closePairingSocket()
        runCatching { remoteSocket?.close() }
        remoteSocket = null
        remoteOutput = null
    }

    private fun closePairingSocket() {
        runCatching { pairingSocket?.close() }
        pairingSocket = null
        pairingInput = null
        pairingOutput = null
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    internal fun mapCommandToKeyCode(cmd: RemoteCommand): Int? = when (cmd) {
        RemoteCommand.POWER -> KeyEvent.KEYCODE_POWER
        RemoteCommand.HOME -> KeyEvent.KEYCODE_HOME
        RemoteCommand.BACK -> KeyEvent.KEYCODE_BACK
        RemoteCommand.MENU -> KeyEvent.KEYCODE_MENU
        RemoteCommand.SETTINGS -> KeyEvent.KEYCODE_SETTINGS
        RemoteCommand.OK -> KeyEvent.KEYCODE_DPAD_CENTER
        RemoteCommand.UP -> KeyEvent.KEYCODE_DPAD_UP
        RemoteCommand.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
        RemoteCommand.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
        RemoteCommand.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
        RemoteCommand.VOL_UP -> KeyEvent.KEYCODE_VOLUME_UP
        RemoteCommand.VOL_DOWN -> KeyEvent.KEYCODE_VOLUME_DOWN
        RemoteCommand.MUTE -> KeyEvent.KEYCODE_VOLUME_MUTE
        RemoteCommand.CH_UP -> KeyEvent.KEYCODE_CHANNEL_UP
        RemoteCommand.CH_DOWN -> KeyEvent.KEYCODE_CHANNEL_DOWN
        RemoteCommand.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
        RemoteCommand.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
        RemoteCommand.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        RemoteCommand.STOP -> KeyEvent.KEYCODE_MEDIA_STOP
        RemoteCommand.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        RemoteCommand.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
        RemoteCommand.REWIND -> KeyEvent.KEYCODE_MEDIA_REWIND
        RemoteCommand.FAST_FORWARD -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
        RemoteCommand.VOICE_ASSIST -> KeyEvent.KEYCODE_VOICE_ASSIST
        RemoteCommand.RETURN_PREV -> KeyEvent.KEYCODE_LAST_CHANNEL
        RemoteCommand.DIGIT_0 -> KeyEvent.KEYCODE_0
        RemoteCommand.DIGIT_1 -> KeyEvent.KEYCODE_1
        RemoteCommand.DIGIT_2 -> KeyEvent.KEYCODE_2
        RemoteCommand.DIGIT_3 -> KeyEvent.KEYCODE_3
        RemoteCommand.DIGIT_4 -> KeyEvent.KEYCODE_4
        RemoteCommand.DIGIT_5 -> KeyEvent.KEYCODE_5
        RemoteCommand.DIGIT_6 -> KeyEvent.KEYCODE_6
        RemoteCommand.DIGIT_7 -> KeyEvent.KEYCODE_7
        RemoteCommand.DIGIT_8 -> KeyEvent.KEYCODE_8
        RemoteCommand.DIGIT_9 -> KeyEvent.KEYCODE_9
        RemoteCommand.DEL -> KeyEvent.KEYCODE_DEL
        RemoteCommand.ENTER -> KeyEvent.KEYCODE_ENTER
    }
}
