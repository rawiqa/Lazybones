package com.example.protocols

import android.util.Base64
import com.example.core.model.RemoteCommand
import com.example.core.model.TvCapabilities
import com.example.core.model.TvDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.security.CertificatePinStore
import com.example.security.PinningTrustManager
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Real implementation of Samsung Smart TV (Tizen 2016+) Remote Control WebSocket v2:
 * - Info probe: http://<ip>:8001/api/v2/
 * - Secure WebSocket: wss://<ip>:8002/api/v2/channels/samsung.remote.control?name=...&token=...
 * - Fallback WS (older non-token models): ws://<ip>:8001/api/v2/channels/samsung.remote.control?name=...
 */
class SamsungTizenAdapter(
    private val baseClient: OkHttpClient,
    private val pinStore: CertificatePinStore = CertificatePinStore()
) : TvProtocolAdapter {

    override val capabilities = TvCapabilities(
        platformName = "Samsung Smart TV (Tizen)",
        supportsPower = true,
        supportsDpad = true,
        supportsVolume = true,
        supportsChannels = true,
        supportsMediaControls = true,
        supportsNumericKeys = true,
        supportsHardwareCursor = true,
        supportsScroll = false,
        supportsTextInput = true,
        supportsVoiceAssistKey = true,
        requiresPairing = true,
        cursorLimitationNote = "Samsung Tizen отображает указатель мыши (ProcessMouseDevice) в браузере и поддерживающих курсор приложениях; в системных меню используйте переключение на фокус-навигацию D-Pad.",
        voiceLimitationNote = "Кнопка микрофона отправляет KEY_VOICE на ТВ; для ввода запроса голосом используйте экранную клавиатуру с диктовкой."
    )

    private val _events = MutableSharedFlow<AdapterEvent>(extraBufferCapacity = 32)
    override val events: Flow<AdapterEvent> = _events.asSharedFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val lanClient: OkHttpClient = createLanWebSocketClient(baseClient)
    private var currentDevice: TvDevice? = null
    private var socket: WebSocket? = null
    private var isConnected = false
    private var manualDisconnect = false
    @Volatile private var socketGen = 0

    private var cursorX = 960f
    private var cursorY = 540f

    override suspend fun connect(device: TvDevice) {
        disconnect()
        manualDisconnect = false
        currentDevice = device
        _events.emit(AdapterEvent.Connecting(device))

        val tokenAuthSupported = withContext(Dispatchers.IO) { probeTokenSupport(device.ipAddress) }
        val encodedName = Base64.encodeToString("Lazybones".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        val useTls = tokenAuthSupported || device.port == 8002
        val port = if (useTls) 8002 else 8001
        val scheme = if (useTls) "wss" else "ws"
        val tokenParam = if (!device.pairingToken.isNullOrBlank()) "&token=${device.pairingToken}" else ""
        val url = "$scheme://${device.ipAddress}:$port/api/v2/channels/samsung.remote.control?name=$encodedName$tokenParam"

        val request = Request.Builder().url(url).build()
        val gen = ++socketGen
        socket = lanClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (device.pairingToken.isNullOrBlank() && useTls) {
                    scope.launch {
                        _events.emit(
                            AdapterEvent.PairingRequired(
                                device = device,
                                requiresPinInput = false,
                                promptMessage = "Нажмите «Разрешить» на экране телевизора Samsung «${device.name}»"
                            )
                        )
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleMessage(device, text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!manualDisconnect && gen == socketGen) {
                    isConnected = false
                    scope.launch {
                        _events.emit(
                            AdapterEvent.Disconnected(
                                device,
                                "Соединение с Samsung TV закрыто ($reason)",
                                isError = true
                            )
                        )
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (manualDisconnect || gen != socketGen) return
                isConnected = false
                scope.launch {
                    _events.emit(
                        AdapterEvent.Disconnected(
                            device,
                            "Не удалось подключиться к Samsung TV (${device.ipAddress}:$port): ${t.message ?: "нет ответа"}",
                            isError = true
                        )
                    )
                }
            }
        })
    }

    private fun probeTokenSupport(ip: String): Boolean {
        return runCatching {
            val req = Request.Builder().url("http://$ip:8001/api/v2/").build()
            baseClient.newBuilder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(2, TimeUnit.SECONDS)
                .build()
                .newCall(req)
                .execute()
                .use { resp ->
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    json.optJSONObject("device")?.optString("TokenAuthSupport")?.equals("true", ignoreCase = true) ?: true
                }
        }.getOrDefault(true)
    }

    private fun handleMessage(device: TvDevice, text: String) {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (json.optString("event")) {
            "ms.channel.connect" -> {
                isConnected = true
                val data = json.optJSONObject("data")
                val token = data?.optString("token").orEmpty()
                val updated = if (token.isNotBlank()) device.copy(pairingToken = token) else device
                currentDevice = updated
                scope.launch {
                    if (token.isNotBlank()) {
                        _events.emit(AdapterEvent.TokenUpdated(updated, token))
                    }
                    _events.emit(AdapterEvent.Connected(updated, capabilities))
                }
            }
            "ms.channel.unauthorized" -> {
                isConnected = false
                scope.launch {
                    _events.emit(
                        AdapterEvent.Disconnected(
                            device,
                            "Подключение отклонено на телевизоре Samsung. Разрешите доступ в настройках ТВ.",
                            isError = true
                        )
                    )
                }
            }
            "ms.channel.timeOut" -> {
                isConnected = false
                scope.launch {
                    _events.emit(
                        AdapterEvent.Disconnected(
                            device,
                            "Истекло время ожидания подтверждения на экране Samsung TV",
                            isError = true
                        )
                    )
                }
            }
        }
    }

    override suspend fun submitPairingPin(pin: String): Result<Unit> = Result.success(Unit)

    override suspend fun sendCommand(command: RemoteCommand): Result<Unit> {
        val key = mapCommandToSamsungKey(command)
            ?: return Result.failure(UnsupportedOperationException("Команда $command не поддерживается Samsung Tizen"))
        return sendRemoteKey(key)
    }

    override suspend fun longPress(command: RemoteCommand): Result<Unit> {
        val key = mapCommandToSamsungKey(command)
            ?: return Result.failure(UnsupportedOperationException("Команда $command не поддерживается Samsung Tizen"))
        val down = sendRemoteKey(key, "Press")
        if (down.isFailure) return down
        kotlinx.coroutines.delay(700L)
        return sendRemoteKey(key, "Release")
    }

    private fun sendRemoteKey(key: String, cmdType: String = "Click"): Result<Unit> {
        val ws = socket ?: return Result.failure(IllegalStateException("Нет подключения к Samsung TV"))
        if (!isConnected) return Result.failure(IllegalStateException("Подтвердите подключение на экране Samsung TV"))

        val params = JSONObject().apply {
            put("Cmd", cmdType)
            put("DataOfCmd", key)
            put("Option", "false")
            put("TypeOfRemote", "SendRemoteKey")
        }
        val payload = JSONObject().apply {
            put("method", "ms.remote.control")
            put("params", params)
        }
        return if (ws.send(payload.toString())) Result.success(Unit)
        else Result.failure(IllegalStateException("Ошибка отправки команды на Samsung TV"))
    }

    override suspend fun moveCursor(dx: Float, dy: Float, isDown: Boolean): Result<Unit> {
        val ws = socket ?: return Result.failure(IllegalStateException("Нет подключения к Samsung TV"))
        if (!isConnected) return Result.failure(IllegalStateException("Нет активного канала Samsung TV"))

        cursorX = (cursorX + dx).coerceIn(0f, 1920f)
        cursorY = (cursorY + dy).coerceIn(0f, 1080f)

        val position = JSONObject().apply {
            put("x", cursorX.toInt())
            put("y", cursorY.toInt())
            put("Time", System.currentTimeMillis().toString())
        }
        val params = JSONObject().apply {
            put("Cmd", "Move")
            put("Position", position)
            put("TypeOfRemote", "ProcessMouseDevice")
        }
        val payload = JSONObject().apply {
            put("method", "ms.remote.control")
            put("params", params)
        }
        return if (ws.send(payload.toString())) Result.success(Unit)
        else Result.failure(IllegalStateException("Ошибка управления курсором Samsung"))
    }

    override suspend fun clickCursor(rightClick: Boolean): Result<Unit> {
        val ws = socket ?: return Result.failure(IllegalStateException("Нет подключения к Samsung TV"))
        val params = JSONObject().apply {
            put("Cmd", if (rightClick) "RightClick" else "LeftClick")
            put("TypeOfRemote", "ProcessMouseDevice")
        }
        val payload = JSONObject().apply {
            put("method", "ms.remote.control")
            put("params", params)
        }
        return if (ws.send(payload.toString())) Result.success(Unit)
        else Result.failure(IllegalStateException("Ошибка клика мыши Samsung"))
    }

    override suspend fun scrollCursor(dx: Float, dy: Float): Result<Unit> {
        return when {
            kotlin.math.abs(dy) >= 20f -> sendCommand(if (dy > 0) RemoteCommand.DOWN else RemoteCommand.UP)
            kotlin.math.abs(dx) >= 20f -> sendCommand(if (dx > 0) RemoteCommand.RIGHT else RemoteCommand.LEFT)
            else -> Result.success(Unit)
        }
    }

    override suspend fun sendText(text: String): Result<Unit> {
        val ws = socket ?: return Result.failure(IllegalStateException("Нет подключения к Samsung TV"))
        if (!isConnected) return Result.failure(IllegalStateException("Нет активного подключения"))
        val encoded = Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val params = JSONObject().apply {
            put("Cmd", encoded)
            put("DataOfCmd", "base64")
            put("TypeOfRemote", "SendInputString")
        }
        val payload = JSONObject().apply {
            put("method", "ms.remote.control")
            put("params", params)
        }
        return if (ws.send(payload.toString())) Result.success(Unit)
        else Result.failure(IllegalStateException("Ошибка передачи текста на Samsung TV"))
    }

    override suspend fun sendBackspace(): Result<Unit> = sendRemoteKey("KEY_BACKSPACE")

    override suspend fun sendEnter(): Result<Unit> = sendRemoteKey("KEY_ENTER")

    override suspend fun disconnect() {
        manualDisconnect = true
        socketGen++
        isConnected = false
        runCatching { socket?.close(1000, "Disconnect") }
        socket = null
    }

    internal fun mapCommandToSamsungKey(cmd: RemoteCommand): String? = when (cmd) {
        RemoteCommand.POWER -> "KEY_POWER"
        RemoteCommand.HOME -> "KEY_HOME"
        RemoteCommand.BACK -> "KEY_RETURN"
        RemoteCommand.MENU -> "KEY_MENU"
        RemoteCommand.SETTINGS -> "KEY_TOOLS"
        RemoteCommand.OK -> "KEY_ENTER"
        RemoteCommand.UP -> "KEY_UP"
        RemoteCommand.DOWN -> "KEY_DOWN"
        RemoteCommand.LEFT -> "KEY_LEFT"
        RemoteCommand.RIGHT -> "KEY_RIGHT"
        RemoteCommand.VOL_UP -> "KEY_VOLUP"
        RemoteCommand.VOL_DOWN -> "KEY_VOLDOWN"
        RemoteCommand.MUTE -> "KEY_MUTE"
        RemoteCommand.CH_UP -> "KEY_CHUP"
        RemoteCommand.CH_DOWN -> "KEY_CHDOWN"
        RemoteCommand.PLAY -> "KEY_PLAY"
        RemoteCommand.PAUSE -> "KEY_PAUSE"
        RemoteCommand.PLAY_PAUSE -> "KEY_PLAY"
        RemoteCommand.STOP -> "KEY_STOP"
        RemoteCommand.PREVIOUS -> "KEY_REWIND"
        RemoteCommand.NEXT -> "KEY_FF"
        RemoteCommand.REWIND -> "KEY_REWIND"
        RemoteCommand.FAST_FORWARD -> "KEY_FF"
        RemoteCommand.VOICE_ASSIST -> "KEY_VOICE"
        RemoteCommand.RETURN_PREV -> "KEY_PRECH"
        RemoteCommand.DIGIT_0 -> "KEY_0"
        RemoteCommand.DIGIT_1 -> "KEY_1"
        RemoteCommand.DIGIT_2 -> "KEY_2"
        RemoteCommand.DIGIT_3 -> "KEY_3"
        RemoteCommand.DIGIT_4 -> "KEY_4"
        RemoteCommand.DIGIT_5 -> "KEY_5"
        RemoteCommand.DIGIT_6 -> "KEY_6"
        RemoteCommand.DIGIT_7 -> "KEY_7"
        RemoteCommand.DIGIT_8 -> "KEY_8"
        RemoteCommand.DIGIT_9 -> "KEY_9"
        RemoteCommand.DEL -> "KEY_BACKSPACE"
        RemoteCommand.ENTER -> "KEY_ENTER"
    }

    private fun createLanWebSocketClient(base: OkHttpClient): OkHttpClient {
        // Сертификат ТВ самоподписанный: сверяем его с отпечатком, запомненным при первом подключении.
        val trustManager = PinningTrustManager({ currentDevice?.ipAddress }, pinStore)
        val ssl = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
        }
        return base.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .sslSocketFactory(ssl.socketFactory, trustManager)
            .hostnameVerifier { hostname, _ -> hostname == currentDevice?.ipAddress }
            .build()
    }
}
