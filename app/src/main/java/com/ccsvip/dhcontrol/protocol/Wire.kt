package com.ccsvip.dhcontrol.protocol

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import kotlin.random.Random

/** 与网页端 DEFAULT_CONFIG 相同，不做改写。 */
object Defaults {
    const val SERVER = "http://192.168.3.248"
    const val PORT = "8880"
    const val DEVICE_CODE = "607d8074a632bd819b5a8f99ea714afeefd2d988ad82760350268fa30de42a33"
}

val BUTTON_KEYS = listOf(
    "pauseTask",
    "resumeTask",
    "endTask",
    "skipCurrentTask",
    "startDialogue",
    "endDialogue",
    "interruptDialogue",
    "stopNavigation",
    "shutdownRobot",
    "endRecording",
)

/** 节目级信发动作：可用性由状态帧顶层 buttons 同名字段声明（248 实机日志实测）。 */
val PROGRAM_BUTTON_KEYS = listOf(
    "pauseProgram",
    "resumeProgram",
    "stopProgram",
    "restartProgram",
    "setProgramPage",
)

/** 元素级信发动作：可用性由每个元素自己的 buttons 同名字段声明（248 实机日志实测）。 */
val ELEMENT_BUTTON_KEYS = listOf(
    "playElement",
    "pauseElement",
    "resumeElement",
    "stopElement",
    "seekElement",
    "setDocumentPage",
)

data class ConnectionConfig(
    val server: String = Defaults.SERVER,
    val port: String = Defaults.PORT,
    val deviceCode: String = Defaults.DEVICE_CODE,
)

private data class Endpoint(
    val scheme: String,
    val userInfo: String?,
    val host: String,
    val port: Int,
    val path: String,
    val query: String?,
)

private fun parseEndpoint(serverRaw: String, portRaw: String, allowWs: Boolean): Endpoint {
    val server = serverRaw.trim()
    val port = portRaw.trim().toIntOrNull()
    if (server.isEmpty()) throw IllegalArgumentException("请输入服务器地址")
    if (port == null || port !in 1..65535) throw IllegalArgumentException("端口必须是 1–65535 的整数")
    val withScheme = if (Regex("^[a-zA-Z][a-zA-Z\\d+.-]*://").containsMatchIn(server)) server else "http://$server"
    val uri = try {
        URI(withScheme)
    } catch (_: Exception) {
        throw IllegalArgumentException("服务器地址格式无效")
    }
    val scheme = uri.scheme?.lowercase() ?: throw IllegalArgumentException("服务器地址格式无效")
    val allowed = if (allowWs) setOf("http", "https", "ws", "wss") else setOf("http", "https")
    if (scheme !in allowed) {
        throw IllegalArgumentException(
            if (allowWs) "服务器地址仅支持 HTTP(S) 或 WebSocket 协议" else "服务器地址仅支持 HTTP(S) 协议",
        )
    }
    val host = uri.host ?: throw IllegalArgumentException("服务器地址格式无效")
    return Endpoint(scheme, uri.rawUserInfo, host, port, uri.rawPath ?: "", uri.rawQuery)
}

private fun formatUrl(scheme: String, endpoint: Endpoint, path: String): String {
    val defaultPort = if (scheme == "https" || scheme == "wss") 443 else 80
    val portPart = if (endpoint.port == defaultPort) "" else ":${endpoint.port}"
    val host = if (endpoint.host.contains(':')) "[${endpoint.host}]" else endpoint.host
    val user = if (endpoint.userInfo.isNullOrEmpty()) "" else "${endpoint.userInfo}@"
    val query = if (endpoint.query.isNullOrEmpty()) "" else "?${endpoint.query}"
    val normalized = if (path.isEmpty()) "/" else path
    return "$scheme://$user$host$portPart$normalized$query"
}

/** 对齐 protocol.ts buildWebSocketUrl。默认端口按 URL 序列化规则省略。 */
fun buildWebSocketUrl(config: ConnectionConfig): String {
    val endpoint = parseEndpoint(config.server, config.port, allowWs = true)
    val scheme = if (endpoint.scheme == "https" || endpoint.scheme == "wss") "wss" else "ws"
    val path = if (endpoint.path.isEmpty() || endpoint.path == "/") "/ws/realtime/" else endpoint.path
    return formatUrl(scheme, endpoint, path)
}

/** 对齐 protocol.ts buildHttpBaseUrl，只去掉结尾的一个斜杠。 */
fun buildHttpBaseUrl(config: ConnectionConfig): String {
    val endpoint = parseEndpoint(config.server, config.port, allowWs = false)
    val raw = formatUrl(endpoint.scheme, endpoint, endpoint.path)
    return if (raw.endsWith("/")) raw.dropLast(1) else raw
}

fun buildTtsOptionsUrl(config: ConnectionConfig) = "${buildHttpBaseUrl(config)}/api/v1/ai-models/tts/options/"
fun buildTtsRuntimeUrl(config: ConnectionConfig) = "${buildHttpBaseUrl(config)}/api/v1/ai-models/tts/runtime/"
fun buildDeviceRuntimeConfigUrl(config: ConnectionConfig) = "${buildHttpBaseUrl(config)}/api/v1/device-runtime/config/"
fun buildAsrDeviceStatusUrl(config: ConnectionConfig) = "${buildHttpBaseUrl(config)}/api/v1/ai-models/asr/device-status/"
fun buildDeviceResourcesUrl(config: ConnectionConfig) = "${buildHttpBaseUrl(config)}/api/v1/device-runtime/resources/"
fun buildVoiceChatUrl(config: ConnectionConfig) = "${buildHttpBaseUrl(config)}/api/v1/device/voice-chat/"

private fun now36(): String = System.currentTimeMillis().toString(36)

private fun rand36(length: Int): String {
    val alphabet = "0123456789abcdefghijklmnopqrstuvwxyz"
    return buildString(length) { repeat(length) { append(alphabet[Random.Default.nextInt(alphabet.length)]) } }
}

fun jnull(value: Any?): Any = value ?: JSONObject.NULL

fun createDeviceAction(deviceCode: String, action: String, params: ActionParams = ActionParams()): JSONObject {
    val code = deviceCode.trim()
    if (code.isEmpty()) throw IllegalArgumentException("设备号不能为空")
    val payload = JSONObject()
        .put("deviceCode", code)
        .put("action", action)
        .put("stepId", jnull(params.stepId))
        .put("text", jnull(params.text))
        .put("point", jnull(params.point))
        .put("pointName", jnull(params.pointName))
    if (params.volume != null) payload.put("volume", params.volume)
    // 信发动作的附加字段，字段名与形态均按 248 实机日志中已出现的 device.action 帧对齐。
    if (params.programId != null) payload.put("programId", params.programId)
    if (params.updatedAt != null) payload.put("updatedAt", params.updatedAt)
    if (params.pageId != null) payload.put("pageId", params.pageId)
    if (params.playMode != null) payload.put("playMode", params.playMode)
    if (params.elementId != null) payload.put("elementId", params.elementId)
    if (params.resourceId != null) payload.put("resourceId", params.resourceId)
    if (params.positionMs != null) payload.put("positionMs", params.positionMs)
    if (params.offsetMs != null) payload.put("offsetMs", params.offsetMs)
    if (params.pageIndex != null) payload.put("pageIndex", params.pageIndex)
    if (params.pageNumber != null) payload.put("pageNumber", params.pageNumber)
    return JSONObject()
        .put("type", "device.action")
        .put("id", "web-${now36()}-${rand36(7)}")
        .put("payload", payload)
}

/**
 * 组装信发动作的公共上下文：与 248 日志中实测的帧一致，
 * 节目级动作带 programId/updatedAt/pageId（resumeProgram 另带 playMode），
 * 元素级动作再带 elementId 与当前 resourceId。
 */
/**
 * setProgramPage 的实证组帧：2026-12-24 15:xx 在 248 日志抓到真实帧，
 * payload 只有 programId/updatedAt/pageIndex，不带 pageId/playMode，
 * 与节目级其他动作不同，单独组装。
 */
fun programPageParams(info: SignageInfo, pageIndex: Int): ActionParams {
    return ActionParams(
        programId = info.programId,
        updatedAt = info.updatedAt,
        pageIndex = pageIndex,
    )
}

fun signageParams(info: SignageInfo, element: SignageElement? = null): ActionParams {
    return ActionParams(
        programId = info.programId,
        updatedAt = info.updatedAt,
        pageId = info.pageId,
        playMode = if (element == null) info.playMode else null,
        elementId = element?.elementId,
        resourceId = element?.playStatus?.resourceId ?: element?.resources?.firstOrNull()?.resourceId,
    )
}

fun createPointGroupRequest(deviceCode: String): JSONObject {
    val code = deviceCode.trim()
    if (code.isEmpty()) throw IllegalArgumentException("设备号不能为空")
    return JSONObject()
        .put("type", "device.point_group.get")
        .put("id", "web-pg-${now36()}")
        .put("payload", JSONObject().put("deviceCode", code))
}

fun createTaskModeRequest(deviceCode: String): JSONObject {
    val code = deviceCode.trim()
    if (code.isEmpty()) throw IllegalArgumentException("设备号不能为空")
    return JSONObject()
        .put("type", "device.task_mode.get")
        .put("id", "web-tm-${now36()}")
        .put("payload", JSONObject().put("deviceCode", code))
}

fun createVoiceBindRequest(deviceCode: String, voice: VoiceTone): JSONObject {
    val code = deviceCode.trim()
    if (code.isEmpty()) throw IllegalArgumentException("设备号不能为空")
    val voiceJson = JSONObject()
        .put("id", voice.id)
        .put("name", voice.displayName)
        .put("voiceCode", voice.voiceCode)
    return JSONObject()
        .put("type", "device.voice.bind")
        .put("id", "web-voice-bind-${now36()}")
        .put("payload", JSONObject().put("deviceCode", code).put("voice", voiceJson))
}

fun createRuntimeConfigSubscribeRequest(deviceCode: String): JSONObject {
    val code = deviceCode.trim()
    if (code.isEmpty()) throw IllegalArgumentException("设备号不能为空")
    return JSONObject()
        .put("type", "device.runtime_config.subscribe")
        .put("id", "web-rc-sub-${now36()}")
        .put("payload", JSONObject().put("deviceCode", code))
}

/** 网页用十进制 Date.now()，这里保持一致。 */
fun createDeviceEventsSubscribe(deviceCode: String): JSONObject {
    val code = deviceCode.trim()
    return JSONObject()
        .put("type", "devices.events.subscribe")
        .put("id", "web-devices-events-${System.currentTimeMillis()}")
        .put(
            "payload",
            JSONObject()
                .put("deviceCode", code)
                .put("deviceCodes", JSONArray().put(code)),
        )
}

fun createAsrCommand(type: String, deviceCode: String, requestId: String, id: String): JSONObject {
    return JSONObject()
        .put("type", type)
        .put("id", id)
        .put(
            "payload",
            JSONObject()
                .put("deviceCode", deviceCode)
                .put("requestId", requestId)
                .put("traceId", ""),
        )
}

fun newAsrRequestId(): String = "web-asr-${now36()}-${rand36(6)}"

data class ActionParams(
    val stepId: Int? = null,
    val text: String? = null,
    val point: String? = null,
    val pointName: String? = null,
    val volume: Int? = null,
    // 信发专用（见 PROGRAM_BUTTON_KEYS / ELEMENT_BUTTON_KEYS）
    val programId: String? = null,
    val updatedAt: Long? = null,
    val pageId: String? = null,
    val playMode: String? = null,
    val elementId: String? = null,
    val resourceId: String? = null,
    val positionMs: Long? = null,
    val offsetMs: Long? = null,
    val pageIndex: Int? = null,
    val pageNumber: Int? = null,
)

fun ttsBody(text: String, voiceId: Int?): JSONObject {
    val body = JSONObject().put("text", text).put("wrapWav", true)
    if (voiceId != null) body.put("voiceId", voiceId)
    return body
}

fun voiceChatBody(text: String, sessionId: String): JSONObject {
    val body = JSONObject().put("text", text)
    if (sessionId.isNotEmpty()) body.put("sessionId", sessionId)
    return body
}

fun resourcesBody(): JSONObject = JSONObject().put("resourceType", "application")
