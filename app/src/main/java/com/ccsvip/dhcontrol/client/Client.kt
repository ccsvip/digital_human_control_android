package com.ccsvip.dhcontrol.client

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.ccsvip.dhcontrol.KeepAliveService
import com.ccsvip.dhcontrol.audio.LocalPlayer
import com.ccsvip.dhcontrol.audio.PcmCapture
import com.ccsvip.dhcontrol.protocol.ActionParams
import com.ccsvip.dhcontrol.protocol.BUTTON_KEYS
import com.ccsvip.dhcontrol.protocol.ELEMENT_BUTTON_KEYS
import com.ccsvip.dhcontrol.protocol.PROGRAM_BUTTON_KEYS
import com.ccsvip.dhcontrol.protocol.ConnectionConfig
import com.ccsvip.dhcontrol.protocol.DeviceVoiceInfo
import com.ccsvip.dhcontrol.protocol.FlowSnapshot
import com.ccsvip.dhcontrol.protocol.VoiceTone
import com.ccsvip.dhcontrol.protocol.buildAsrDeviceStatusUrl
import com.ccsvip.dhcontrol.protocol.buildDeviceResourcesUrl
import com.ccsvip.dhcontrol.protocol.buildDeviceRuntimeConfigUrl
import com.ccsvip.dhcontrol.protocol.buildRoutePoints
import com.ccsvip.dhcontrol.protocol.buildTtsOptionsUrl
import com.ccsvip.dhcontrol.protocol.buildTtsRuntimeUrl
import com.ccsvip.dhcontrol.protocol.buildVoiceChatUrl
import com.ccsvip.dhcontrol.protocol.buildWebSocketUrl
import com.ccsvip.dhcontrol.protocol.createAsrCommand
import com.ccsvip.dhcontrol.protocol.createDeviceAction
import com.ccsvip.dhcontrol.protocol.createDeviceEventsSubscribe
import com.ccsvip.dhcontrol.protocol.createPointGroupRequest
import com.ccsvip.dhcontrol.protocol.createRuntimeConfigSubscribeRequest
import com.ccsvip.dhcontrol.protocol.createTaskModeRequest
import com.ccsvip.dhcontrol.protocol.createVoiceBindRequest
import com.ccsvip.dhcontrol.protocol.errorOf
import com.ccsvip.dhcontrol.protocol.extractDeviceResources
import com.ccsvip.dhcontrol.protocol.extractPointGroup
import com.ccsvip.dhcontrol.protocol.extractRuntimeDevice
import com.ccsvip.dhcontrol.protocol.isAsrDone
import com.ccsvip.dhcontrol.protocol.isErrorResponse
import com.ccsvip.dhcontrol.protocol.isVoiceBound
import com.ccsvip.dhcontrol.protocol.maskDeviceCode
import com.ccsvip.dhcontrol.protocol.messageType
import com.ccsvip.dhcontrol.protocol.parseDeviceCodeFromScan
import com.ccsvip.dhcontrol.protocol.newAsrRequestId
import com.ccsvip.dhcontrol.protocol.parseAsrDeviceStatus
import com.ccsvip.dhcontrol.protocol.parseAsrTranscript
import com.ccsvip.dhcontrol.protocol.parseDevicePresence
import com.ccsvip.dhcontrol.protocol.parseFlowSnapshot
import com.ccsvip.dhcontrol.protocol.parsePointGroupMessage
import com.ccsvip.dhcontrol.protocol.parseTaskModes
import com.ccsvip.dhcontrol.protocol.parseTtsOptions
import com.ccsvip.dhcontrol.protocol.parseVoiceChatResult
import com.ccsvip.dhcontrol.protocol.readAsrError
import com.ccsvip.dhcontrol.protocol.readCloudError
import com.ccsvip.dhcontrol.protocol.readDeviceVoice
import com.ccsvip.dhcontrol.protocol.readJson
import com.ccsvip.dhcontrol.protocol.renderPresenceText
import com.ccsvip.dhcontrol.protocol.resourcesBody
import com.ccsvip.dhcontrol.protocol.runtimeConfigAction
import com.ccsvip.dhcontrol.protocol.runtimeStatusOnline
import com.ccsvip.dhcontrol.protocol.ttsBody
import com.ccsvip.dhcontrol.protocol.voiceChatBody
import com.ccsvip.dhcontrol.store.DeviceHistory
import com.ccsvip.dhcontrol.store.Prefs
import com.ccsvip.dhcontrol.store.PresenceAlert
import com.ccsvip.dhcontrol.store.ServerHistory
import com.ccsvip.dhcontrol.store.serverKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.Buffer
import okio.ByteString
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * 控制端会话。请求路径、Header、JSON 字段和 WebSocket 报文与
 * digital_human_control_web 的 useController.ts / protocol.ts 保持一致。
 */
class Client(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = Prefs(appContext)
    private val main = Handler(Looper.getMainLooper())
    private val player = LocalPlayer(appContext.cacheDir)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    private val wsHttp = http.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json".toMediaType()
    private val lock = Any()

    private val _state = MutableStateFlow(
        UiState(
            config = prefs.loadConfig(),
            deviceHistory = prefs.loadDevices(),
            serverHistory = prefs.loadServers(),
            presenceAlert = prefs.loadPresence(),
            questionHistory = prefs.loadTexts("question"),
            broadcastHistory = prefs.loadTexts("broadcast"),
        ),
    )
    val state: StateFlow<UiState> = _state

    @Volatile private var socket: WebSocket? = null
    @Volatile private var socketOpen = false
    private var generation = 0
    private var shouldReconnect = false
    @Volatile private var activeDeviceCode = ""
    private var activeServer = "" to ""
    private var pointGroupReqId: String? = null
    private var taskModeReqId: String? = null
    private var voiceBindReqId: String? = null
    private var voiceBindPending: VoiceTone? = null
    private var deviceVoice: DeviceVoiceInfo? = null
    private var chatSessionId = ""
    private var chatCounter = 0
    private var logCounter = 0
    private var noticeCounter = 0L
    private var asrNoteCounter = 0L
    private var presenceEventCounter = 0L
    private var lastPresence: Boolean? = null
    private var lastDeviceName = ""
    private var presencePolling = false
    private var presencePollError = ""
    @Volatile private var asr: AsrSession? = null
    private val ttsCache = LinkedHashMap<String, ByteArray>()

    private val reconnectRunnable = Runnable { connect(reconnect = true) }
    private val queryTimeout = Runnable {
        update {
            it.copy(
                isQuerying = false,
                snapshot = null,
                screenOnline = null,
                lastReceivedAt = null,
                error = "状态查询超时（15 秒），请重试",
            )
        }
        log(LogDir.System, "query_timeout", "getState 查询超过 15 秒未收到有效状态")
    }
    private val voiceBindTimeout = Runnable { onVoiceBindTimeout() }
    private val voiceConfirm = Runnable { fetchDeviceVoice(silent = true) }
    private val presencePoll = object : Runnable {
        override fun run() {
            val connected = _state.value.status == ConnStatus.Connected
            if (!connected) return
            pollPresence()
            main.postDelayed(this, 30_000)
        }
    }

    fun setConfig(config: ConnectionConfig) = update { it.copy(config = config) }

    fun bindDeviceCode(raw: String) {
        val code = parseDeviceCodeFromScan(raw)
            ?: throw IllegalArgumentException("二维码里没有设备号")
        applyDeviceCode(code)
        toast("已绑定设备号 ${maskDeviceCode(code)}")
    }

    fun switchDevice(code: String) {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) {
            toast("设备号为空", true)
            return
        }
        val state = _state.value
        val connectedToThis = state.status == ConnStatus.Connected && activeDeviceCode == trimmed
        if (connectedToThis) {
            applyDeviceCode(trimmed)
            toast("当前就是这台设备")
            return
        }
        val linkingThis = (state.status == ConnStatus.Connecting || state.status == ConnStatus.Reconnecting) &&
            activeDeviceCode == trimmed
        if (linkingThis) {
            applyDeviceCode(trimmed)
            toast("正在连接这台设备")
            return
        }
        applyDeviceCode(trimmed)
        toast("正在切换到 ${deviceLabel(trimmed)}")
        connect()
    }

    fun connect(reconnect: Boolean = false) {
        val frozen = _state.value.activeConfig
        val config = if (reconnect && frozen != null) frozen else _state.value.config
        val url = try {
            val built = buildWebSocketUrl(config)
            if (config.deviceCode.trim().isEmpty()) throw IllegalArgumentException("请输入设备号")
            built
        } catch (error: Exception) {
            shouldReconnect = false
            KeepAliveService.stop(appContext)
            update { it.copy(status = ConnStatus.Disconnected, error = error.message ?: "连接配置无效") }
            return
        }
        main.removeCallbacks(reconnectRunnable)
        shouldReconnect = true
        generation += 1
        clearRealtime()
        val deviceCode = config.deviceCode.trim()
        activeDeviceCode = deviceCode
        activeServer = config.server to config.port
        if (!reconnect) prefs.saveConfig(config)
        update {
            it.copy(
                status = if (reconnect) ConnStatus.Reconnecting else ConnStatus.Connecting,
                error = null,
                activeUrl = url,
                activeConfig = config,
            )
        }
        val previous = socket
        socket = null
        socketOpen = false
        previous?.close(1000, "reconnect")
        log(LogDir.System, if (reconnect) "reconnecting" else "connecting", url)
        KeepAliveService.start(appContext)
        val created = try {
            wsHttp.newWebSocket(Request.Builder().url(url).build(), Listener())
        } catch (error: Exception) {
            shouldReconnect = false
            KeepAliveService.stop(appContext)
            update {
                it.copy(status = ConnStatus.Disconnected, error = "无法创建 WebSocket 连接，请检查地址和浏览器安全策略")
            }
            return
        }
        socket = created
    }

    fun disconnect() {
        shouldReconnect = false
        main.removeCallbacks(reconnectRunnable)
        KeepAliveService.stop(appContext)
        activeDeviceCode = ""
        activeServer = "" to ""
        clearRealtime()
        update { it.copy(error = null, status = ConnStatus.Disconnected, activeConfig = null) }
        val current = socket
        socket = null
        socketOpen = false
        current?.close(1000, "bye")
        log(LogDir.System, "disconnected", "用户主动断开连接")
        if (_state.value.status == ConnStatus.Disconnected) lastDeviceName = ""
    }

    fun shutdown() {
        shouldReconnect = false
        main.removeCallbacksAndMessages(null)
        KeepAliveService.stop(appContext)
        asr?.capture?.stop()
        asr = null
        player.stop()
        socket?.close(1000, "bye")
        socket = null
        http.dispatcher.executorService.shutdown()
        wsHttp.dispatcher.executorService.shutdown()
    }

    fun requestState() {
        val current = socket
        if (current == null || !socketOpen) {
            update { it.copy(error = "请先连接服务器") }
            return
        }
        main.removeCallbacks(queryTimeout)
        try {
            sendAction("getState")
            update { it.copy(isQuerying = true, error = null) }
            main.postDelayed(queryTimeout, 15_000)
        } catch (error: Exception) {
            update { it.copy(isQuerying = false, error = error.message ?: "状态查询失败") }
        }
    }

    fun sendAction(action: String, params: ActionParams = ActionParams()): JSONObject {
        val current = socket
        if (current == null || !socketOpen) throw IllegalArgumentException("WebSocket 尚未连接")
        val code = activeDeviceCode.trim()
        if (code.isEmpty()) throw IllegalArgumentException("当前没有已连接的设备")
        val snapshot = _state.value.snapshot
        if (action != "getState") {
            if (snapshot == null || _state.value.screenOnline != true) {
                throw IllegalArgumentException("设备不在可控制状态，请等待最新状态快照")
            }
            if (BUTTON_KEYS.contains(action) && snapshot.buttons[action] != true) {
                throw IllegalArgumentException("最新设备状态已禁止此操作")
            }
            if (PROGRAM_BUTTON_KEYS.contains(action) && snapshot.buttons[action] != true) {
                throw IllegalArgumentException("最新设备状态已禁止此节目操作")
            }
            if (ELEMENT_BUTTON_KEYS.contains(action)) {
                val signage = snapshot.deviceInfo.signage
                    ?: throw IllegalArgumentException("设备未上报信发状态，无法控制元素")
                val element = signage.elements.firstOrNull { it.elementId == params.elementId }
                    ?: throw IllegalArgumentException("目标元素已变化，请等待最新状态后重试")
                if (element.buttons[action] != true) {
                    throw IllegalArgumentException("最新设备状态已禁止对此元素的操作")
                }
            }
        }
        if (action == "jumpToNavigationStep") {
            val target = buildRoutePoints(snapshot, true).any { it.stepId == params.stepId && it.canNavigate }
            if (!target) throw IllegalArgumentException("目标点位已变化或当前不允许跳转，请刷新后重试")
        }
        if (action == "textQuestion" && params.text?.trim().isNullOrEmpty()) throw IllegalArgumentException("问题内容不能为空")
        if (action == "playText" && params.text?.trim().isNullOrEmpty()) throw IllegalArgumentException("播报内容不能为空")
        if (action == "navigateToPoint") {
            if (snapshot?.deviceInfo?.robotConnected != true) throw IllegalArgumentException("机器人尚未连接")
            if (params.point?.trim().isNullOrEmpty() || params.pointName?.trim().isNullOrEmpty()) {
                throw IllegalArgumentException("点位值和点位名称均不能为空")
            }
        }
        if ((action == "setSystemVolume" || action == "setMediaVolume") && (params.volume == null || params.volume !in 0..100)) {
            throw IllegalArgumentException("音量必须是 0–100 的整数")
        }
        if (action == "seekElement" && params.positionMs == null && params.offsetMs == null) {
            throw IllegalArgumentException("seekElement 必须带 positionMs 或 offsetMs")
        }
        var normalized = params
        if (action == "textQuestion" || action == "playText") normalized = params.copy(text = params.text?.trim())
        if (action == "navigateToPoint") {
            normalized = params.copy(point = params.point?.trim(), pointName = params.pointName?.trim())
        }
        val message = createDeviceAction(code, action, normalized)
        val raw = message.toString()
        if (!current.send(raw)) throw IllegalArgumentException("WebSocket 尚未连接")
        log(LogDir.Outgoing, action, raw)
        if (action == "textQuestion" && !normalized.text.isNullOrBlank()) rememberText("question", normalized.text)
        if (action == "playText" && !normalized.text.isNullOrBlank()) rememberText("broadcast", normalized.text)
        return message
    }

    fun fetchPoints() = sendWhenOpen("device.point_group.get") {
        val req = createPointGroupRequest(activeDeviceCode)
        pointGroupReqId = req.getString("id")
        update { it.copy(pointGroupLoading = true) }
        sendJson(req, "device.point_group.get")
    }

    fun fetchTaskModes() = sendWhenOpen("device.task_mode.get") {
        val req = createTaskModeRequest(activeDeviceCode)
        taskModeReqId = req.getString("id")
        update { it.copy(taskModesLoading = true) }
        sendJson(req, "device.task_mode.get")
    }

    fun fetchVoices() {
        val config = activeHttpConfig() ?: return
        update { it.copy(voiceLoading = true) }
        httpJson(config, "GET", buildTtsOptionsUrl(config), null) { code, text ->
            try {
                if (code !in 200..299) throw IllegalArgumentException("HTTP $code")
                val (voices, defaultId) = parseTtsOptions(readJson(text))
                update { state ->
                    val matched = deviceVoice?.let { info -> voices.find { sameVoice(it.id, info.id) } }
                    val current = state.currentVoice?.let { voice -> voices.find { sameVoice(it.id, voice.id) } ?: voice }
                    val placeholder = defaultId?.let { id -> voices.find { sameVoice(it.id, id) } }
                    state.copy(
                        voices = voices,
                        currentVoice = matched ?: current ?: placeholder,
                        voiceLoading = false,
                    )
                }
                fetchDeviceVoice(silent = true)
            } catch (error: Exception) {
                update { it.copy(voiceLoading = false) }
                log(LogDir.System, "voice_options_error", error.message ?: "获取音色列表失败")
            }
        }
    }

    fun bindVoice(voice: VoiceTone) {
        val current = socket
        if (current == null || !socketOpen) throw IllegalArgumentException("WebSocket 尚未连接")
        if (activeDeviceCode.isEmpty()) throw IllegalArgumentException("设备号不能为空")
        val req = createVoiceBindRequest(activeDeviceCode, voice)
        voiceBindReqId = req.getString("id")
        voiceBindPending = voice
        update { it.copy(voiceBinding = true) }
        sendJson(req, "device.voice.bind")
        main.removeCallbacks(voiceBindTimeout)
        main.postDelayed(voiceBindTimeout, 8_000)
    }

    fun previewVoice(voice: VoiceTone, text: String? = null) {
        val config = activeHttpConfig() ?: throw IllegalArgumentException("设备号不能为空")
        val sample = text?.trim().orEmpty().ifEmpty { voice.customTestText }.ifEmpty { "你好，这是一段音色试听。" }
        update { it.copy(voicePreviewing = true, previewText = sample) }
        requestTts(config, sample, voice.id) { bytes, error ->
            if (error != null || bytes == null) {
                update { it.copy(voicePreviewing = false, previewText = null) }
                notify(error ?: "试听失败", true)
                return@requestTts
            }
            player.play(bytes, "audio/wav", {
                update { it.copy(voicePreviewing = false, previewText = null) }
            }, {
                update { it.copy(voicePreviewing = false, previewText = null) }
                notify(it, true)
            })
        }
    }

    fun fetchAsrStatus() {
        val config = activeHttpConfig() ?: return
        update { it.copy(asrLoading = true) }
        httpJson(config, "GET", buildAsrDeviceStatusUrl(config), null) { code, text ->
            val data = readJson(text)
            try {
                if (code !in 200..299) throw IllegalArgumentException(readCloudError(data).ifEmpty { "HTTP $code" })
                update { it.copy(asrStatus = parseAsrDeviceStatus(data), asrError = null, asrLoading = false) }
            } catch (error: Exception) {
                val message = error.message ?: "未知错误"
                update { it.copy(asrStatus = null, asrError = message, asrLoading = false) }
                log(LogDir.System, "asr_status_error", "读取语音识别状态失败：$message")
            }
        }
    }

    fun fetchResources() {
        val config = activeHttpConfig() ?: return
        update { it.copy(resourcesLoading = true) }
        httpJson(config, "POST", buildDeviceResourcesUrl(config), resourcesBody()) { code, text ->
            val data = readJson(text)
            try {
                if (code !in 200..299) throw IllegalArgumentException(readCloudError(data).ifEmpty { "HTTP $code" })
                val resources = extractDeviceResources(data) ?: throw IllegalArgumentException("资源列表格式无法识别")
                update { it.copy(resources = resources, resourcesLoading = false) }
            } catch (error: Exception) {
                update { it.copy(resourcesLoading = false) }
                log(LogDir.System, "resources_error", "读取设备资源失败：${error.message ?: "未知错误"}")
                notify(error.message ?: "读取设备资源失败", true)
            }
        }
    }

    fun sendChat(text: String) {
        val config = activeHttpConfig() ?: throw IllegalArgumentException("设备号不能为空")
        val question = text.trim()
        if (question.isEmpty()) throw IllegalArgumentException("问题内容不能为空")
        chatCounter += 1
        val turnId = "${System.currentTimeMillis()}-$chatCounter"
        val turn = ChatTurn(turnId, question, null, null, true, nowIso())
        update { it.copy(chatTurns = it.chatTurns + turn, chatSending = true) }
        val body = voiceChatBody(question, chatSessionId)
        log(LogDir.Outgoing, "http.voice_chat", body.toString())
        httpJson(config, "POST", buildVoiceChatUrl(config), body) { code, raw ->
            val data = readJson(raw)
            log(LogDir.Incoming, "http.voice_chat", if (data is String) data else raw)
            try {
                if (code !in 200..299) throw IllegalArgumentException(readCloudError(data).ifEmpty { "HTTP $code" })
                val result = parseVoiceChatResult(data)
                if (result.sessionId.isNotEmpty()) chatSessionId = result.sessionId
                update { state ->
                    state.copy(
                        chatSending = false,
                        chatTurns = state.chatTurns.map { item -> if (item.id == turnId) item.copy(result = result, pending = false) else item },
                    )
                }
            } catch (error: Exception) {
                val message = error.message ?: "问答失败"
                update { state ->
                    state.copy(
                        chatSending = false,
                        chatTurns = state.chatTurns.map { item -> if (item.id == turnId) item.copy(error = message, pending = false) else item },
                    )
                }
                notify(message, true)
            }
        }
    }

    fun resetChat() {
        chatSessionId = ""
        update { it.copy(chatTurns = emptyList()) }
    }

    fun playChatAudio(base64: String, contentType: String) {
        val bytes = try {
            android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
        } catch (_: Exception) {
            notify("回答音频无法解码", true)
            return
        }
        player.play(bytes, contentType, {}, { notify(it, true) })
    }

    fun startAsr(target: AsrTarget) {
        if (asr != null) {
            notify("已有语音输入正在进行", true)
            return
        }
        if (socket == null || !socketOpen) {
            notify("WebSocket 尚未连接", true)
            return
        }
        if (activeDeviceCode.isEmpty()) {
            notify("设备号不能为空", true)
            return
        }
        val session = AsrSession(newAsrRequestId(), target)
        asr = session
        update { it.copy(asrTarget = target, asrText = "", asrPhase = AsrPhase.Starting) }
        val capture = PcmCapture { chunk -> onPcm(session, chunk) }
        try {
            capture.start()
        } catch (error: Exception) {
            if (asr === session) endAsr(session, error.message ?: "无法打开麦克风")
            return
        }
        if (asr !== session) {
            capture.stop()
            return
        }
        session.capture = capture
        val id = session.requestId
        if (!sendAsr("asr.session.start", session, id)) {
            endAsr(session, "WebSocket 已断开")
            return
        }
        session.readyTimer = Runnable {
            if (asr !== session || session.ready) return@Runnable
            sendAsr("asr.session.cancel", session, null)
            endAsr(session, "语音识别服务未就绪（8 秒超时）")
        }
        main.postDelayed(session.readyTimer!!, 8_000)
        session.maxTimer = Runnable { if (asr === session) stopAsr() }
        main.postDelayed(session.maxTimer!!, 60_000)
    }

    fun stopAsr() {
        val session = asr ?: return
        if (session.finishRequested) return
        session.finishRequested = true
        session.capture?.stop()
        update { it.copy(asrPhase = AsrPhase.Finishing) }
        if (session.ready) sendAsrFinish(session)
    }

    fun cancelAsr() {
        val session = asr ?: return
        sendAsr("asr.session.cancel", session, null)
        clearAsr(session)
    }

    fun setPresence(alert: PresenceAlert) {
        prefs.savePresence(alert)
        update { it.copy(presenceAlert = alert) }
    }

    fun testPresence(online: Boolean, template: String?) {
        val alert = _state.value.presenceAlert
        val text = renderPresenceText(template ?: if (online) alert.onlineText else alert.offlineText, lastDeviceName)
        speak(text)
    }

    fun stopSpeaking() = player.stop().also { update { it.copy(presenceSpeaking = false, voicePreviewing = false, previewText = null) } }

    fun removeDevice(code: String) = saveDevices(_state.value.deviceHistory.filter { it.code != code })
    fun clearDevices() = saveDevices(emptyList())
    fun removeServer(server: String, port: String) {
        val key = serverKey(server, port)
        saveServers(_state.value.serverHistory.filter { serverKey(it.server, it.port) != key })
    }

    fun clearServers() = saveServers(emptyList())
    fun renameServer(server: String, port: String, name: String) {
        val key = serverKey(server, port)
        saveServers(_state.value.serverHistory.map {
            if (serverKey(it.server, it.port) == key) it.copy(name = name.trim()) else it
        })
    }

    fun saveCurrentServer() {
        val config = _state.value.config
        rememberServer(config.server, config.port, touch = false)
    }

    fun toast(text: String, error: Boolean = false) = notify(text, error)
    fun clearLogs() = update { it.copy(logs = emptyList()) }
    fun clearError() = update { it.copy(error = null) }

    private fun onSocketOpen(webSocket: WebSocket) {
        if (webSocket !== socket) return
        socketOpen = true
        update { it.copy(status = ConnStatus.Connected, error = null) }
        log(LogDir.System, "connected", "已连接 ${_state.value.activeUrl}")
        rememberDevice(activeDeviceCode, null)
        rememberServer(activeServer.first, activeServer.second, touch = true)
        requestState()
        fetchPoints()
        fetchTaskModes()
        fetchVoices()
        fetchAsrStatus()
        try {
            sendJson(createRuntimeConfigSubscribeRequest(activeDeviceCode), "device.runtime_config.subscribe")
        } catch (error: Exception) {
            log(LogDir.System, "runtime_config_subscribe_error", error.message ?: "订阅运行时配置失败")
        }
        if (activeDeviceCode.isNotEmpty()) {
            sendJson(createDeviceEventsSubscribe(activeDeviceCode), "devices.events.subscribe")
        }
        main.removeCallbacks(presencePoll)
        main.post(presencePoll)
    }

    private fun onText(
        webSocket: WebSocket,
        message: JSONObject?,
        type: String,
        shown: String,
        snapshotResult: Result<FlowSnapshot>?,
        presence: Boolean?,
    ) {
        if (webSocket !== socket) return
        if (message == null) {
            log(LogDir.Incoming, "invalid_json", shown)
            update { it.copy(error = "收到无法解析的 JSON 消息") }
            return
        }
        if (type != "asr.transcript") log(LogDir.Incoming, type, shown)
        if (type.startsWith("asr.")) {
            handleAsr(type, message)
            return
        }
        presence?.let { online -> update { it.copy(deviceOnline = online) } }
        if (type == "device.task_flow.state") {
            main.removeCallbacks(queryTimeout)
            val parsed = snapshotResult ?: runCatching { parseFlowSnapshot(message) }
            parsed.fold(
                onSuccess = { snapshot ->
                    update {
                        it.copy(
                            isQuerying = false,
                            snapshot = snapshot,
                            screenOnline = true,
                            deviceOnline = true,
                            lastReceivedAt = nowIso(),
                            error = null,
                        )
                    }
                },
                onFailure = { error ->
                    log(LogDir.System, "snapshot_parse_error", error.message ?: "未知解析错误")
                    update {
                        it.copy(
                            isQuerying = false,
                            error = "本帧状态字段不完整，已保留上一帧：${error.message ?: "未知解析错误"}",
                        )
                    }
                },
            )
            return
        }
        if (type == "device.point_group") {
            try {
                val (_, group) = parsePointGroupMessage(message)
                update { it.copy(pointGroup = group, pointGroupLoading = false) }
            } catch (error: Exception) {
                update { it.copy(pointGroupLoading = false) }
                log(LogDir.System, "point_group_parse_error", error.message ?: "点位分组解析失败")
            }
            pointGroupReqId = null
            return
        }
        if (type == "device.task_mode") {
            try {
                val (_, modes) = parseTaskModes(message)
                update { it.copy(taskModes = modes, taskModesLoading = false) }
            } catch (error: Exception) {
                update { it.copy(taskModesLoading = false) }
                log(LogDir.System, "task_mode_parse_error", error.message ?: "任务模式解析失败")
            }
            taskModeReqId = null
            return
        }
        if (type.startsWith("device.runtime_config") || type.endsWith(".changed")) {
            applyRuntime(message, activeDeviceCode)
            extractDeviceResources(message)?.let { resources -> update { it.copy(resources = resources) } }
            val (found, voice) = readDeviceVoice(message)
            if (found) applyDeviceVoice(voice) else if (type.endsWith(".changed") && type.contains("voice")) fetchDeviceVoice(silent = true)
            val (hasPoints, group) = try {
                extractPointGroup(message)
            } catch (error: Exception) {
                log(LogDir.System, "point_group_parse_error", "运行时配置中的点位分组解析失败：${error.message}")
                false to null
            }
            if (hasPoints) {
                update { it.copy(pointGroup = group, pointGroupLoading = false) }
                if (runtimeConfigAction(message) == "pointGroupChanged") {
                    log(LogDir.System, "point_group_synced", "点位分组已变更，已按运行时配置推送自动刷新")
                }
            } else if (type == "device.point_group.changed" || runtimeConfigAction(message) == "pointGroupChanged") {
                fetchPoints()
            }
            if (type != "device.voice.bound") return
        }
        val id = message.opt("id")
        val bindAck = isVoiceBound(message) || (
            voiceBindReqId != null && id == voiceBindReqId && !isErrorResponse(message) && type != "device.task_flow.state"
            )
        if (bindAck) {
            val voice = message.optJSONObject("payload")?.optJSONObject("voice")
            applyBoundVoice(voice)
            return
        }
        if (isErrorResponse(message)) {
            val err = errorOf(message)
            val errId = if (message.isNull("id")) null else message.opt("id")?.toString()
            val session = asr
            if (session != null && errId != null && errId.startsWith(session.requestId)) {
                val suffix = if (err.code.isEmpty()) "" else "（${err.code}）"
                endAsr(session, "${err.message.ifEmpty { "语音识别失败" }}$suffix")
                return
            }
            when (errId) {
                pointGroupReqId -> {
                    pointGroupReqId = null
                    update { it.copy(pointGroupLoading = false) }
                    log(LogDir.System, "point_group_error", "点位分组请求失败: ${err.message} (code: ${err.code})")
                }
                taskModeReqId -> {
                    taskModeReqId = null
                    update { it.copy(taskModesLoading = false) }
                    log(LogDir.System, "task_mode_error", "任务模式请求失败: ${err.message} (code: ${err.code})")
                }
                voiceBindReqId -> {
                    main.removeCallbacks(voiceBindTimeout)
                    voiceBindReqId = null
                    voiceBindPending = null
                    update { it.copy(voiceBinding = false, error = "音色绑定失败：${err.message}") }
                    log(LogDir.System, "voice_bind_error", "音色绑定失败: ${err.message} (code: ${err.code})")
                }
            }
            return
        }
        if (type == "screen_offline") {
            main.removeCallbacks(queryTimeout)
            update {
                it.copy(
                    isQuerying = false,
                    snapshot = null,
                    screenOnline = false,
                    deviceOnline = false,
                    lastReceivedAt = null,
                    error = "设备已离线，控制动作已禁用",
                )
            }
        } else if (type == "screen_online") {
            update { state ->
                state.copy(deviceOnline = true, screenOnline = if (state.snapshot != null) true else state.screenOnline)
            }
            requestState()
        }
    }

    private fun onBinary(webSocket: WebSocket) {
        if (webSocket !== socket) return
        log(LogDir.System, "ignored_message", "忽略非文本 WebSocket 消息")
    }

    private fun onSocketGone(webSocket: WebSocket, code: Int, failed: Boolean) {
        if (webSocket !== socket) return
        socket = null
        socketOpen = false
        clearRealtime()
        if (failed) update { it.copy(error = "WebSocket 连接异常，请检查服务器地址、端口及服务状态") }
        log(LogDir.System, "disconnected", "连接已关闭（code: $code）")
        if (shouldReconnect) {
            update { it.copy(status = ConnStatus.Reconnecting, error = "连接已断开，3 秒后自动重连") }
            main.postDelayed(reconnectRunnable, 3_000)
        } else {
            KeepAliveService.stop(appContext)
            update { it.copy(status = ConnStatus.Disconnected) }
        }
    }

    private fun clearRealtime() {
        main.removeCallbacks(queryTimeout)
        main.removeCallbacks(voiceBindTimeout)
        main.removeCallbacks(voiceConfirm)
        main.removeCallbacks(presencePoll)
        asr?.let { clearAsr(it) }
        pointGroupReqId = null
        taskModeReqId = null
        voiceBindReqId = null
        voiceBindPending = null
        deviceVoice = null
        chatSessionId = ""
        lastPresence = null
        update {
            it.copy(
                isQuerying = false,
                snapshot = null,
                screenOnline = null,
                deviceOnline = null,
                lastReceivedAt = null,
                pointGroup = null,
                taskModes = null,
                pointGroupLoading = false,
                taskModesLoading = false,
                voices = emptyList(),
                currentVoice = null,
                voiceLoading = false,
                voiceBinding = false,
                voicePreviewing = false,
                previewText = null,
                runtimeDevice = null,
                asrStatus = null,
                asrError = null,
                asrLoading = false,
                resources = null,
                resourcesLoading = false,
                chatTurns = emptyList(),
                chatSending = false,
                asrPhase = AsrPhase.Idle,
                asrTarget = null,
                asrText = "",
            )
        }
    }

    private fun fetchDeviceVoice(silent: Boolean) {
        val config = activeHttpConfig() ?: return
        httpJson(config, "GET", buildDeviceRuntimeConfigUrl(config), null) { code, text ->
            try {
                if (code !in 200..299) throw IllegalArgumentException("HTTP $code")
                val data = readJson(text)
                val (found, voice) = readDeviceVoice(data)
                if (!found) {
                    val message = (data as? JSONObject)?.opt("message")
                    throw IllegalArgumentException(if (message is String && message.isNotEmpty()) message else "运行时配置格式无法识别")
                }
                applyDeviceVoice(voice)
                applyRuntime(data, config.deviceCode)
                extractDeviceResources(data)?.let { resources -> update { it.copy(resources = resources) } }
                val (hasPoints, group) = extractPointGroup(data)
                if (hasPoints) update { it.copy(pointGroup = group, pointGroupLoading = false) }
            } catch (error: Exception) {
                if (!silent) notify(error.message ?: "读取设备当前音色失败", true)
                log(LogDir.System, "runtime_config_error", "读取设备当前音色失败：${error.message ?: "未知错误"}")
            }
        }
    }

    private fun applyDeviceVoice(info: DeviceVoiceInfo?) {
        deviceVoice = info
        if (info == null) return
        val voices = _state.value.voices
        val matched = voices.find { sameVoice(it.id, info.id) }
            ?: info.voiceCode.takeIf { it.isNotEmpty() }?.let { code -> voices.find { it.voiceCode == code } }
        val fallback = VoiceTone(
            id = info.id,
            displayName = info.name.ifEmpty { info.voiceCode }.ifEmpty { "音色 ${info.id}" },
            voiceCode = info.voiceCode,
            audioUrl = "",
            iconUrl = "",
            speechRate = 1.0,
            pitchRate = 1.0,
            volume = 50.0,
            customTestText = "",
            gender = "",
            isDefault = false,
        )
        update { it.copy(currentVoice = matched ?: fallback) }
    }

    private fun applyBoundVoice(voice: JSONObject?) {
        val pending = voiceBindPending
        val boundId = voice?.opt("id")
        val voices = _state.value.voices
        val matched = voices.find { sameVoice(it.id, boundId) }
            ?: if (pending != null && sameVoice(pending.id, boundId)) pending else null
        val fallback = boundId?.let { id ->
            val number = (id as? Number)?.toInt() ?: id.toString().toIntOrNull()
            number?.let {
                VoiceTone(
                    id = it,
                    displayName = voice.optString("name"),
                    voiceCode = voice.optString("voiceCode"),
                    audioUrl = "",
                    iconUrl = "",
                    speechRate = 1.0,
                    pitchRate = 1.0,
                    volume = 50.0,
                    customTestText = "",
                    gender = "",
                    isDefault = false,
                )
            }
        }
        val next = matched ?: fallback ?: pending
        main.removeCallbacks(voiceBindTimeout)
        voiceBindReqId = null
        voiceBindPending = null
        update { it.copy(currentVoice = next ?: it.currentVoice, voiceBinding = false) }
        main.postDelayed(voiceConfirm, 600)
    }

    private fun onVoiceBindTimeout() {
        if (voiceBindReqId == null) return
        val name = voiceBindPending?.displayName ?: "音色"
        log(LogDir.System, "voice_bind_no_ack", "8 秒内未收到音色绑定回执，按已绑定\"$name\"处理")
        applyBoundVoice(null)
    }

    private fun applyRuntime(source: Any?, code: String, updateOnline: Boolean = true) {
        val (found, info) = extractRuntimeDevice(source)
        if (!found || info == null) return
        if (updateOnline) {
            runtimeStatusOnline(info.status)?.let { online -> update { it.copy(deviceOnline = online) } }
        }
        update { it.copy(runtimeDevice = info) }
        if (info.name.isNotEmpty()) {
            lastDeviceName = info.name
            val trimmed = code.trim()
            if (trimmed.isNotEmpty()) {
                saveDevices(_state.value.deviceHistory.map { item ->
                    if (item.code == trimmed && item.name != info.name) item.copy(name = info.name) else item
                })
            }
        }
    }

    private fun pollPresence() {
        if (activeDeviceCode.isEmpty() || activeServer.first.isEmpty() || presencePolling) return
        presencePolling = true
        val code = activeDeviceCode
        val config = ConnectionConfig(activeServer.first, activeServer.second, code)
        val gen = generation
        httpJson(config, "GET", buildDeviceRuntimeConfigUrl(config), null, gen) { status, text ->
            presencePolling = false
            if (gen != generation) return@httpJson
            val data = readJson(text)
            try {
                if (status !in 200..299) throw IllegalArgumentException(readCloudError(data).ifEmpty { "HTTP $status" })
                applyRuntime(data, code, updateOnline = false)
                presencePollError = ""
            } catch (error: Exception) {
                val message = error.message ?: "未知错误"
                if (presencePollError != message) {
                    presencePollError = message
                    log(LogDir.System, "presence_poll_error", "读取设备在线状态失败：$message")
                }
            }
        }
    }

    private fun watchPresence(previous: Boolean?, next: Boolean?) {
        if (_state.value.status != ConnStatus.Connected) return
        if (next == null || previous == next) return
        if (previous == null) {
            log(LogDir.System, "device_presence", "设备当前${if (next) "在线" else "离线"}（基准状态，不播报）")
            return
        }
        val alert = _state.value.presenceAlert
        val text = renderPresenceText(if (next) alert.onlineText else alert.offlineText, lastDeviceName)
        presenceEventCounter += 1
        update {
            it.copy(
                presenceEvent = PresenceEvent(
                    presenceEventCounter,
                    next,
                    text,
                    lastDeviceName,
                    activeDeviceCode,
                    nowIso(),
                ),
            )
        }
        log(LogDir.System, if (next) "device_online" else "device_offline", "设备${if (next) "上线" else "离线"}：$text")
        if (alert.enabled && text.isNotEmpty()) speak(text)
    }

    private fun speak(text: String) {
        val content = text.trim()
        if (content.isEmpty()) return
        val config = activeHttpConfig() ?: return
        val voiceId = _state.value.currentVoice?.id ?: deviceVoice?.id
        val cacheKey = "${serverKey(config.server, config.port)}|${config.deviceCode}|${voiceId ?: "default"}|$content"
        val cached = ttsCache[cacheKey]
        if (cached != null) {
            playAlert(cached)
            return
        }
        requestTts(config, content, voiceId) { bytes, error ->
            if (bytes == null) {
                log(LogDir.System, "presence_alert_error", "上下线语音提醒失败：${error ?: "未知错误"}")
                return@requestTts
            }
            ttsCache[cacheKey] = bytes
            while (ttsCache.size > 20) {
                val oldest = ttsCache.keys.firstOrNull() ?: break
                ttsCache.remove(oldest)
            }
            playAlert(bytes)
        }
    }

    private fun playAlert(bytes: ByteArray) {
        update { it.copy(presenceSpeaking = true) }
        player.play(bytes, "audio/wav", {
            update { it.copy(presenceSpeaking = false) }
        }, {
            update { it.copy(presenceSpeaking = false) }
        })
    }

    private fun requestTts(config: ConnectionConfig, text: String, voiceId: Int?, done: (ByteArray?, String?) -> Unit) {
        val body = ttsBody(text, voiceId)
        val request = Request.Builder()
            .url(buildTtsRuntimeUrl(config))
            .header("X-Device-Code", config.deviceCode.trim())
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        val gen = generation
        http.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                main.post { if (gen == generation) done(null, e.message ?: "网络失败") }
            }

            override fun onResponse(call: Call, response: Response) {
                val bytes = response.body?.bytes() ?: ByteArray(0)
                val failed = !response.isSuccessful
                val message = if (failed) readCloudError(readJson(bytes.toString(Charsets.UTF_8))).ifEmpty { "HTTP ${response.code}" } else null
                response.close()
                main.post { if (gen == generation) done(if (failed) null else bytes, message) }
            }
        })
    }

    private fun onPcm(session: AsrSession, chunk: ByteArray) {
        if (asr !== session || session.finishSent) return
        val current = socket
        if (session.ready && current != null && socketOpen) current.send(chunk.toWsBytes())
        else session.queue.add(chunk)
    }

    private fun sendAsr(type: String, session: AsrSession, id: String?): Boolean {
        val current = socket
        if (current == null || !socketOpen) return false
        val messageId = id ?: "${session.requestId}-${type.substringAfterLast('.')}"
        val raw = createAsrCommand(type, activeDeviceCode, session.requestId, messageId).toString()
        val sent = current.send(raw)
        if (sent) log(LogDir.Outgoing, type, raw)
        return sent
    }

    private fun sendAsrFinish(session: AsrSession) {
        if (session.finishSent) return
        val current = socket
        if (current != null && socketOpen) {
            session.queue.forEach { current.send(it.toWsBytes()) }
            session.queue.clear()
        }
        session.finishSent = true
        sendAsr("asr.session.finish", session, null)
        session.readyTimer?.let { main.removeCallbacks(it) }
        val waiter = Runnable {
            if (asr !== session) return@Runnable
            val text = session.combined().trim()
            endAsr(session, if (text.isEmpty()) "识别超时，未收到识别结果" else null, if (text.isEmpty()) null else text)
        }
        session.resultTimer = waiter
        main.postDelayed(waiter, 15_000)
    }

    private fun handleAsr(type: String, message: JSONObject) {
        val session = asr ?: return
        if (type == "asr.ready") {
            if (session.ready) return
            session.ready = true
            session.readyTimer?.let { main.removeCallbacks(it) }
            val current = socket
            if (current != null && socketOpen) {
                session.queue.forEach { current.send(it.toWsBytes()) }
                session.queue.clear()
            }
            if (session.finishRequested) sendAsrFinish(session) else update { it.copy(asrPhase = AsrPhase.Recording) }
            return
        }
        if (type == "asr.transcript") {
            val transcript = parseAsrTranscript(message) ?: return
            if (transcript.second == true) {
                session.committed.add(transcript.first)
                session.partial = ""
            } else {
                session.partial = transcript.first
            }
            update { it.copy(asrText = session.combined().trim()) }
            return
        }
        if (type == "asr.error") {
            endAsr(session, readAsrError(message).ifEmpty { "语音识别失败" })
            return
        }
        if (isAsrDone(type)) {
            var text = session.combined().trim()
            if (text.isEmpty()) text = parseAsrTranscript(message)?.first?.trim().orEmpty()
            endAsr(session, if (text.isEmpty()) "没有识别到语音内容" else null, text.ifEmpty { null })
        }
    }

    private fun endAsr(session: AsrSession, error: String?, text: String? = null) {
        if (asr !== session && error == null && text == null) return
        clearAsr(session)
        asrNoteCounter += 1
        val note = AsrNote(asrNoteCounter, session.target, text?.trim()?.take(500), error)
        update { it.copy(asrNote = note) }
        if (error != null) {
            notify(error, true)
            return
        }
        val spoken = note.text?.trim().orEmpty()
        if (spoken.isEmpty()) {
            notify("没有识别到语音内容", true)
            return
        }
        val action = if (session.target == AsrTarget.Broadcast) "playText" else "textQuestion"
        try {
            sendAction(action, ActionParams(text = spoken))
            notify("指令已发送，等待设备状态更新", false)
        } catch (sendError: Exception) {
            notify(sendError.message ?: "指令发送失败", true)
        }
    }

    private fun clearAsr(session: AsrSession) {
        if (asr === session) asr = null
        session.readyTimer?.let { main.removeCallbacks(it) }
        session.maxTimer?.let { main.removeCallbacks(it) }
        session.resultTimer?.let { main.removeCallbacks(it) }
        session.capture?.stop()
        update { it.copy(asrPhase = AsrPhase.Idle, asrTarget = null, asrText = "") }
    }

    private fun sendJson(message: JSONObject, type: String) {
        val current = socket ?: return
        val raw = message.toString()
        if (current.send(raw)) log(LogDir.Outgoing, type, raw)
    }

    private fun sendWhenOpen(type: String, block: () -> Unit) {
        if (socket == null || !socketOpen || activeDeviceCode.isEmpty()) return
        try {
            block()
        } catch (error: Exception) {
            log(LogDir.System, "${type}_send_error", error.message ?: "发送失败")
        }
    }

    private fun activeHttpConfig(): ConnectionConfig? {
        val code = activeDeviceCode.trim()
        val server = activeServer.first.trim()
        val port = activeServer.second.trim()
        if (code.isEmpty() || server.isEmpty() || port.isEmpty()) return null
        return ConnectionConfig(server, port, code)
    }

    private fun httpJson(
        config: ConnectionConfig,
        method: String,
        url: String,
        body: JSONObject?,
        gen: Int = generation,
        done: (Int, String) -> Unit,
    ) {
        val builder = Request.Builder().url(url).header("X-Device-Code", config.deviceCode.trim())
        if (body != null) {
            builder.header("Content-Type", "application/json")
            builder.method(method, body.toString().toRequestBody(jsonType))
        } else {
            builder.method(method, null)
        }
        http.newCall(builder.build()).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                main.post { if (gen == generation) done(0, e.message ?: "") }
            }

            override fun onResponse(call: Call, response: Response) {
                val text = response.body?.string().orEmpty()
                val code = response.code
                response.close()
                main.post { if (gen == generation) done(code, text) }
            }
        })
    }

    private fun applyDeviceCode(code: String) {
        val trimmed = code.trim()
        val config = _state.value.config.copy(deviceCode = trimmed)
        prefs.saveConfig(config)
        update { it.copy(config = config) }
        rememberDevice(trimmed, null)
    }

    private fun deviceLabel(code: String): String {
        val name = _state.value.deviceHistory.find { it.code == code }?.name?.trim().orEmpty()
        return name.ifEmpty { maskDeviceCode(code) }
    }

    private fun rememberDevice(code: String, name: String?) {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) return
        val existing = _state.value.deviceHistory.find { it.code == trimmed }
        val entry = DeviceHistory(trimmed, name?.trim().orEmpty().ifEmpty { existing?.name.orEmpty() }, nowIso())
        saveDevices(listOf(entry) + _state.value.deviceHistory.filter { it.code != trimmed })
    }

    private fun rememberServer(server: String, port: String, touch: Boolean) {
        val cleaned = server.trim().trimEnd('/')
        val cleanedPort = port.trim()
        if (cleaned.isEmpty()) return
        val key = serverKey(cleaned, cleanedPort)
        val existing = _state.value.serverHistory.find { serverKey(it.server, it.port) == key }
        val entry = ServerHistory(
            cleaned,
            cleanedPort,
            existing?.name.orEmpty(),
            if (touch) nowIso() else existing?.lastUsedAt.orEmpty(),
        )
        saveServers(listOf(entry) + _state.value.serverHistory.filter { serverKey(it.server, it.port) != key })
    }

    private fun saveDevices(list: List<DeviceHistory>) {
        val next = list.take(20)
        prefs.saveDevices(next)
        update { it.copy(deviceHistory = next) }
    }

    private fun saveServers(list: List<ServerHistory>) {
        val next = list.take(10)
        prefs.saveServers(next)
        update { it.copy(serverHistory = next) }
    }

    private fun rememberText(kind: String, text: String) {
        val value = text.trim()
        if (value.isEmpty()) return
        val current = if (kind == "question") _state.value.questionHistory else _state.value.broadcastHistory
        val next = listOf(value) + current.filter { it != value }.take(19)
        prefs.saveTexts(kind, next)
        update {
            if (kind == "question") it.copy(questionHistory = next) else it.copy(broadcastHistory = next)
        }
    }

    private fun clipLog(raw: String): String {
        return if (raw.length > 8_000) raw.take(8_000) + "…（报文已截断显示）" else raw
    }

    private fun log(direction: LogDir, type: String, raw: String) {
        logCounter += 1
        val entry = LogEntry("${System.currentTimeMillis()}-$logCounter", direction, type, clipLog(raw), nowIso())
        update { it.copy(logs = (listOf(entry) + it.logs).take(50)) }
    }

    private fun notify(text: String, error: Boolean) {
        noticeCounter += 1
        update { it.copy(notice = Notice(noticeCounter, text, error)) }
    }

    private fun update(block: (UiState) -> UiState) {
        val previousOnline = _state.value.deviceOnline
        val next = block(_state.value)
        _state.value = next
        val known = next.runtimeDevice?.name?.ifEmpty { null } ?: next.snapshot?.deviceInfo?.deviceName
        if (!known.isNullOrBlank()) lastDeviceName = known
        if (previousOnline != next.deviceOnline) watchPresence(previousOnline, next.deviceOnline)
    }

    private fun sameVoice(left: Any?, right: Any?): Boolean {
        val a = (left as? Number)?.toDouble() ?: left?.toString()?.toDoubleOrNull()
        val b = (right as? Number)?.toDouble() ?: right?.toString()?.toDoubleOrNull()
        return a != null && b != null && a.isFinite() && b.isFinite() && a == b
    }

    private fun nowIso(): String = Instant.now().toString()

    private fun ByteArray.toWsBytes(): ByteString {
        val buffer = Buffer()
        buffer.write(this)
        return buffer.readByteString()
    }

    private inner class Listener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            response.close()
            main.post { onSocketOpen(webSocket) }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val message = try {
                JSONObject(text)
            } catch (_: Exception) {
                val shown = clipLog(text)
                main.post { onText(webSocket, null, "invalid_json", shown, null, null) }
                return
            }
            val type = messageType(message)
            val shown = clipLog(text)
            val snapshot = if (type == "device.task_flow.state") runCatching { parseFlowSnapshot(message) } else null
            val presence = parseDevicePresence(message, activeDeviceCode)
            main.post { onText(webSocket, message, type, shown, snapshot, presence) }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            main.post { onBinary(webSocket) }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, reason)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            main.post { onSocketGone(webSocket, code, failed = false) }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            response?.close()
            main.post { onSocketGone(webSocket, response?.code ?: 0, failed = true) }
        }
    }

    private class AsrSession(val requestId: String, val target: AsrTarget) {
        @Volatile var ready = false
        @Volatile var finishRequested = false
        @Volatile var finishSent = false
        val queue = ArrayList<ByteArray>()
        var capture: PcmCapture? = null
        val committed = ArrayList<String>()
        var partial = ""
        var readyTimer: Runnable? = null
        var maxTimer: Runnable? = null
        var resultTimer: Runnable? = null
        fun combined() = committed.joinToString("") + partial
    }
}
