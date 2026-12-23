package com.example.protocols

import com.example.core.model.RemoteCommand
import com.example.core.model.TvCapabilities
import com.example.core.model.TvDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import com.example.security.CertificatePinStore
import com.example.security.PinningTrustManager
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Real implementation of LG webOS SSAP WebSocket protocol (ports 3000 / 3001)
 * including the dedicated PointerInputSocket for real Magic Remote cursor movement, clicks, and scroll.
 */
class LgWebOsAdapter(
    baseClient: OkHttpClient,
    private val pinStore: CertificatePinStore = CertificatePinStore()
) : TvProtocolAdapter {

    override val capabilities = TvCapabilities(
        platformName = "LG Smart TV (webOS SSAP)",
        supportsPower = true,
        supportsDpad = true,
        supportsVolume = true,
        supportsChannels = true,
        supportsMediaControls = true,
        supportsNumericKeys = true,
        supportsHardwareCursor = true,
        supportsScroll = true,
        supportsTextInput = true,
        supportsVoiceAssistKey = false,
        requiresPairing = true,
        voiceLimitationNote = "Протокол LG webOS SSAP не принимает потоковый микрофон сторонних пультов; используйте ввод текста с телефона или диктовку в поле ввода."
    )

    private val _events = MutableSharedFlow<AdapterEvent>(extraBufferCapacity = 32)
    override val events: Flow<AdapterEvent> = _events.asSharedFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val lanClient: OkHttpClient = createLanWebSocketClient(baseClient)
    private val msgSeq = AtomicInteger(1)

    private var currentDevice: TvDevice? = null
    private var ssapSocket: WebSocket? = null
    private var pointerSocket: WebSocket? = null
    private var pointerSocketRequestId: String? = null
    private var isRegistered = false
    private var manualDisconnect = false
    @Volatile private var socketGen = 0
    @Volatile private var keyboardFocused: Boolean? = null
    private var keyboardSubId: String? = null
    private val pendingCalls = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()

    override suspend fun connect(device: TvDevice) {
        disconnect()
        manualDisconnect = false
        currentDevice = device
        _events.emit(AdapterEvent.Connecting(device))

        val port = if (device.port == 3001 || device.port == 3000) device.port else 3000
        openSsapSocket(device, port, fallbackOnFailure = (port == 3000))
    }

    private fun openSsapSocket(device: TvDevice, port: Int, fallbackOnFailure: Boolean) {
        val scheme = if (port == 3001) "wss" else "ws"
        val request = Request.Builder()
            .url("$scheme://${device.ipAddress}:$port")
            .build()

        // Поколение сокета: события старых (закрывающихся / отвалившихся) сокетов игнорируем,
        // иначе они затирают состояние нового подключения и запускают цикл переподключений.
        // Счётчик, а не сравнение ссылок: onFailure может прийти до присвоения ssapSocket.
        val gen = ++socketGen
        ssapSocket = lanClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                sendRegister(webSocket, device.pairingToken)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleSsapMessage(webSocket, device, text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!manualDisconnect && gen == socketGen) {
                    scope.launch {
                        _events.emit(
                            AdapterEvent.Disconnected(
                                device,
                                "Соединение с LG TV закрыто ($reason)",
                                isError = true
                            )
                        )
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (manualDisconnect || gen != socketGen) return
                if (fallbackOnFailure) {
                    openSsapSocket(device.copy(port = 3001), 3001, fallbackOnFailure = false)
                } else {
                    scope.launch {
                        _events.emit(
                            AdapterEvent.Disconnected(
                                device,
                                "Не удалось подключиться к LG webOS (${device.ipAddress}:$port): ${t.message ?: "нет ответа"}",
                                isError = true
                            )
                        )
                    }
                }
            }
        })
    }

    private fun sendRegister(webSocket: WebSocket, savedClientKey: String?) {
        val permissions = JSONArray(
            listOf(
                "LAUNCH",
                "CONTROL_AUDIO",
                "CONTROL_DISPLAY",
                "CONTROL_INPUT_TEXT",
                "CONTROL_INPUT_MEDIA_PLAYBACK",
                "CONTROL_POWER",
                "CONTROL_INPUT_TV",
                "CONTROL_MOUSE_AND_KEYBOARD",
                "READ_INSTALLED_APPS"
            )
        )
        val manifest = JSONObject().apply {
            put("manifestVersion", 1)
            put("permissions", permissions)
        }
        val payload = JSONObject().apply {
            put("forcePairing", false)
            put("pairingType", "PROMPT")
            put("manifest", manifest)
            if (!savedClientKey.isNullOrBlank()) {
                put("client-key", savedClientKey)
            }
        }
        val envelope = JSONObject().apply {
            put("type", "register")
            put("id", "reg_${msgSeq.getAndIncrement()}")
            put("payload", payload)
        }
        webSocket.send(envelope.toString())
    }

    private fun handleSsapMessage(webSocket: WebSocket, device: TvDevice, text: String) {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return
        val type = json.optString("type")
        val id = json.optString("id")
        val payload = json.optJSONObject("payload")

        if ((type == "response" || type == "error") && id.isNotEmpty()) {
            pendingCalls.remove(id)?.complete(json)
        }
        if (type == "response" && id == keyboardSubId) {
            LgImeLogic.keyboardFocus(json)?.let { keyboardFocused = it }
        }

        when (type) {
            "response" -> {
                if (payload?.optString("pairingType") == "PROMPT") {
                    scope.launch {
                        _events.emit(
                            AdapterEvent.PairingRequired(
                                device = device,
                                requiresPinInput = false,
                                promptMessage = "Нажмите «Принять / Да» на экране телевизора LG «${device.name}»"
                            )
                        )
                    }
                }
                if (id == pointerSocketRequestId) {
                    val socketPath = payload?.optString("socketPath")
                    if (!socketPath.isNullOrBlank()) {
                        openPointerSocket(socketPath)
                    }
                }
            }
            "registered" -> {
                isRegistered = true
                val newKey = payload?.optString("client-key").orEmpty()
                val updated = if (newKey.isNotBlank()) device.copy(pairingToken = newKey) else device
                currentDevice = updated
                scope.launch {
                    if (newKey.isNotBlank()) {
                        _events.emit(AdapterEvent.TokenUpdated(updated, newKey))
                    }
                    _events.emit(AdapterEvent.Connected(updated, capabilities))
                }
                requestPointerSocket(webSocket)
                subscribeKeyboard(webSocket)
            }
            "error" -> {
                // Ошибки вызовов ввода текста обрабатывает сам вызов (понятное сообщение пользователю).
                if (id.startsWith("ime_") || id == keyboardSubId) return
                val errorText = json.optString("error", "Ошибка протокола LG webOS")
                scope.launch {
                    _events.emit(AdapterEvent.InfoNotice(errorText))
                }
            }
        }
    }

    private fun requestPointerSocket(webSocket: WebSocket) {
        val reqId = "ptr_${msgSeq.getAndIncrement()}"
        pointerSocketRequestId = reqId
        val req = JSONObject().apply {
            put("type", "request")
            put("id", reqId)
            put("uri", "ssap://com.webos.service.networkinput/getPointerInputSocket")
        }
        webSocket.send(req.toString())
    }

    private fun openPointerSocket(socketPath: String) {
        pointerSocket?.close(1000, null)
        val request = Request.Builder().url(socketPath).build()
        pointerSocket = lanClient.newWebSocket(request, object : WebSocketListener() {
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                pointerSocket = null
            }
        })
    }

    override suspend fun submitPairingPin(pin: String): Result<Unit> {
        // LG webOS PROMPT pairing is confirmed directly on the TV screen
        return Result.success(Unit)
    }

    override suspend fun sendCommand(command: RemoteCommand): Result<Unit> {
        val ws = ssapSocket ?: return Result.failure(IllegalStateException("Нет подключения к LG TV"))
        if (!isRegistered) return Result.failure(IllegalStateException("Подтвердите подключение на экране LG TV"))

        return when (command) {
            RemoteCommand.POWER -> sendSsapRequest(ws, "ssap://system/turnOff")
            RemoteCommand.VOL_UP -> sendSsapRequest(ws, "ssap://audio/volumeUp")
            RemoteCommand.VOL_DOWN -> sendSsapRequest(ws, "ssap://audio/volumeDown")
            RemoteCommand.MUTE -> sendSsapRequest(ws, "ssap://audio/setMute", JSONObject().put("mute", true))
            RemoteCommand.CH_UP -> sendSsapRequest(ws, "ssap://tv/channelUp")
            RemoteCommand.CH_DOWN -> sendSsapRequest(ws, "ssap://tv/channelDown")
            RemoteCommand.PLAY, RemoteCommand.PLAY_PAUSE -> sendSsapRequest(ws, "ssap://media.controls/play")
            RemoteCommand.PAUSE -> sendSsapRequest(ws, "ssap://media.controls/pause")
            RemoteCommand.STOP -> sendSsapRequest(ws, "ssap://media.controls/stop")
            RemoteCommand.REWIND -> sendSsapRequest(ws, "ssap://media.controls/rewind")
            RemoteCommand.FAST_FORWARD -> sendSsapRequest(ws, "ssap://media.controls/fastForward")
            RemoteCommand.PREVIOUS -> sendPointerButton("REWIND")
            RemoteCommand.NEXT -> sendPointerButton("FASTFORWARD")
            RemoteCommand.HOME -> sendPointerButton("HOME")
            RemoteCommand.BACK -> sendPointerButton("BACK")
            RemoteCommand.MENU -> sendPointerButton("MENU")
            RemoteCommand.SETTINGS -> sendSsapRequest(ws, "ssap://system.launcher/launch", JSONObject().put("id", "com.palm.app.settings"))
            RemoteCommand.OK -> sendPointerButton("ENTER")
            RemoteCommand.UP -> sendPointerButton("UP")
            RemoteCommand.DOWN -> sendPointerButton("DOWN")
            RemoteCommand.LEFT -> sendPointerButton("LEFT")
            RemoteCommand.RIGHT -> sendPointerButton("RIGHT")
            RemoteCommand.RETURN_PREV -> sendPointerButton("BACK")
            RemoteCommand.VOICE_ASSIST -> Result.failure(UnsupportedOperationException("Голосовой поток не поддерживается по SSAP"))
            RemoteCommand.DIGIT_0 -> sendPointerButton("0")
            RemoteCommand.DIGIT_1 -> sendPointerButton("1")
            RemoteCommand.DIGIT_2 -> sendPointerButton("2")
            RemoteCommand.DIGIT_3 -> sendPointerButton("3")
            RemoteCommand.DIGIT_4 -> sendPointerButton("4")
            RemoteCommand.DIGIT_5 -> sendPointerButton("5")
            RemoteCommand.DIGIT_6 -> sendPointerButton("6")
            RemoteCommand.DIGIT_7 -> sendPointerButton("7")
            RemoteCommand.DIGIT_8 -> sendPointerButton("8")
            RemoteCommand.DIGIT_9 -> sendPointerButton("9")
            RemoteCommand.DEL -> sendBackspace()
            RemoteCommand.ENTER -> sendEnter()
        }
    }

    private fun sendSsapRequest(ws: WebSocket, uri: String, payload: JSONObject? = null): Result<Unit> {
        val msg = JSONObject().apply {
            put("type", "request")
            put("id", "cmd_${msgSeq.getAndIncrement()}")
            put("uri", uri)
            if (payload != null) put("payload", payload)
        }
        return if (ws.send(msg.toString())) Result.success(Unit)
        else Result.failure(IllegalStateException("Не удалось отправить SSAP-команду"))
    }

    private fun sendPointerButton(name: String): Result<Unit> {
        val ps = pointerSocket ?: return Result.failure(IllegalStateException("Канал кнопок LG webOS ещё не готов"))
        val packet = "type:button\nname:$name\n\n"
        return if (ps.send(packet)) Result.success(Unit)
        else Result.failure(IllegalStateException("Не удалось отправить кнопку на LG TV"))
    }

    override suspend fun moveCursor(dx: Float, dy: Float, isDown: Boolean): Result<Unit> {
        val ps = pointerSocket ?: return Result.failure(IllegalStateException("Pointer socket LG не инициализирован"))
        val downFlag = if (isDown) 1 else 0
        val packet = "type:move\ndx:${dx.toInt()}\ndy:${dy.toInt()}\ndown:$downFlag\n\n"
        return if (ps.send(packet)) Result.success(Unit)
        else Result.failure(IllegalStateException("Ошибка перемещения курсора LG"))
    }

    override suspend fun clickCursor(rightClick: Boolean): Result<Unit> {
        if (rightClick) return sendCommand(RemoteCommand.BACK)
        val ps = pointerSocket ?: return sendCommand(RemoteCommand.OK)
        return if (ps.send("type:click\n\n")) Result.success(Unit)
        else Result.failure(IllegalStateException("Ошибка клика LG"))
    }

    override suspend fun scrollCursor(dx: Float, dy: Float): Result<Unit> {
        val ps = pointerSocket ?: return Result.failure(IllegalStateException("Pointer socket LG не инициализирован"))
        val packet = "type:scroll\ndx:${dx.toInt()}\ndy:${dy.toInt()}\n\n"
        return if (ps.send(packet)) Result.success(Unit)
        else Result.failure(IllegalStateException("Ошибка прокрутки LG"))
    }

    /** Подписка на состояние экранной клавиатуры ТВ: без неё часть webOS не принимает insertText. */
    private fun subscribeKeyboard(webSocket: WebSocket) {
        val subId = "kbd_${msgSeq.getAndIncrement()}"
        keyboardSubId = subId
        keyboardFocused = null
        val msg = JSONObject().apply {
            put("type", "subscribe")
            put("id", subId)
            put("uri", "ssap://com.webos.service.ime/registerRemoteKeyboard")
        }
        webSocket.send(msg.toString())
    }

    /** Вызов ввода текста с ожиданием ответа ТВ. Нет ответа за 2,5 с — считаем отправленным. */
    private suspend fun imeCall(name: String, payload: JSONObject? = null): Result<Unit> {
        val ws = ssapSocket ?: return Result.failure(IllegalStateException("Нет подключения к LG TV"))
        val id = "ime_${msgSeq.getAndIncrement()}"
        val deferred = CompletableDeferred<JSONObject>()
        pendingCalls[id] = deferred
        val msg = JSONObject().apply {
            put("type", "request")
            put("id", id)
            put("uri", "ssap://com.webos.service.ime/$name")
            if (payload != null) put("payload", payload)
        }
        if (!ws.send(msg.toString())) {
            pendingCalls.remove(id)
            return Result.failure(IllegalStateException("Не удалось отправить команду на LG TV"))
        }
        val reply = withTimeoutOrNull(2500) { deferred.await() }
        pendingCalls.remove(id)
        if (reply == null) return Result.success(Unit)
        val error = LgImeLogic.errorMessage(reply, keyboardFocused)
        return if (error == null) Result.success(Unit) else Result.failure(IllegalStateException(error))
    }

    override suspend fun sendText(text: String): Result<Unit> =
        imeCall("insertText", JSONObject().apply {
            put("text", text)
            put("replace", 0)
        })

    override suspend fun sendBackspace(): Result<Unit> =
        imeCall("deleteCharacters", JSONObject().put("count", 1))

    override suspend fun sendEnter(): Result<Unit> = imeCall("sendEnterKey")

    override suspend fun disconnect() {
        manualDisconnect = true
        socketGen++
        isRegistered = false
        runCatching { pointerSocket?.close(1000, "Disconnect") }
        runCatching { ssapSocket?.close(1000, "Disconnect") }
        pointerSocket = null
        ssapSocket = null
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
