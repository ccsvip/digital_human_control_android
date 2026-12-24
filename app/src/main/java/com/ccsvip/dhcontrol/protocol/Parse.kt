package com.ccsvip.dhcontrol.protocol

import org.json.JSONArray
import org.json.JSONObject

private val STATUS_LABELS = mapOf(
    "IDLE" to "空闲",
    "NOT_STARTED" to "尚未开始",
    "PREPARING" to "正在准备",
    "IN_PROGRESS" to "正在执行",
    "PAUSED" to "已暂停",
    "TASK_COMPLETED" to "动作完成，等待后续",
    "WAITING" to "等待中",
    "COMPLETED" to "已完成",
    "SKIPPED" to "已跳过",
)

private val TASK_TYPE_LABELS = mapOf(
    "navigation" to "导航",
    "text" to "讲解",
    "image" to "图片",
    "video" to "视频",
    "command" to "指令",
)

fun statusLabel(status: String?): String {
    if (status.isNullOrBlank()) return "无"
    return STATUS_LABELS[status] ?: status
}

fun taskTypeLabel(task: TaskNode?): String {
    if (task == null) return "任务"
    return TASK_TYPE_LABELS[task.type] ?: "步骤"
}

fun taskDisplayName(task: TaskNode?): String {
    if (task == null) return "无"
    val content = task.content
    return when (task.type) {
        "navigation" -> content.optString("pointName").trim().ifEmpty { "未关联导航点位" }
        "text" -> content.optString("text").trim().ifEmpty { "空讲解" }
        "image", "video", "command" -> content.optString("name").trim().ifEmpty { "未关联资源" }
        else -> "未知步骤：${task.type.ifEmpty { "未提供类型" }}"
    }
}

fun messageType(value: JSONObject): String {
    val type = value.opt("type")
    return if (type is String) type else "unknown"
}

fun readJson(text: String): Any? {
    if (text.isEmpty()) return null
    return try {
        when {
            text.trimStart().startsWith("{") -> JSONObject(text)
            text.trimStart().startsWith("[") -> org.json.JSONArray(text)
            else -> text
        }
    } catch (_: Exception) {
        text
    }
}

fun readCloudError(source: Any?): String {
    if (source !is JSONObject) return ""
    val message = if (source.opt("message") is String) source.getString("message") else ""
    val codeValue = source.opt("code")
    val code = when (codeValue) {
        is String, is Number -> codeValue.toString()
        else -> ""
    }
    if (message.isNotEmpty() && code.isNotEmpty()) return "$message（code=$code）"
    return message.ifEmpty { if (code.isNotEmpty()) "code=$code" else "" }
}

fun isErrorResponse(message: JSONObject): Boolean {
    return message.opt("type") == "error" && message.opt("error") is JSONObject
}

fun errorOf(message: JSONObject): CloudError {
    val error = message.optJSONObject("error") ?: JSONObject()
    val codeValue = error.opt("code")
    val code = when (codeValue) {
        is String, is Number -> codeValue.toString()
        else -> ""
    }
    val text = if (error.opt("message") is String) error.getString("message") else ""
    return CloudError(code, text)
}

private fun requiredObject(value: Any?, label: String): JSONObject {
    if (value !is JSONObject) throw IllegalArgumentException("$label 必须是对象")
    return value
}

private fun requiredBoolean(obj: JSONObject, key: String, label: String): Boolean {
    if (obj.opt(key) !is Boolean) throw IllegalArgumentException("$label 必须是布尔值")
    return obj.getBoolean(key)
}

private fun normalizeIndex(value: Any?, label: String): Int {
    if (value == null || value == JSONObject.NULL) return -1
    if (value is Number && value.toDouble() == -1.0) return -1
    if (value is Number) {
        val number = value.toDouble()
        if (number % 1.0 == 0.0 && number >= 0 && number <= 2_147_483_647.0) return number.toInt()
    }
    throw IllegalArgumentException("${label}索引无效")
}

private fun parseTask(value: Any?, path: String): TaskNode {
    val task = requiredObject(value, path)
    val inner = if (!task.has("inner_tasks") || task.isNull("inner_tasks")) {
        null
    } else {
        val array = task.opt("inner_tasks")
        if (array !is JSONArray) throw IllegalArgumentException("$path.inner_tasks 必须是数组")
        List(array.length()) { index -> parseTask(array.get(index), "$path.inner_tasks[$index]") }
    }
    return TaskNode(task, inner)
}

/**
 * 解析 deviceInfo.signageInfo（信发节目状态）。这是后加的字段，解析必须容错：
 * 结构对不上时返回 null，绝不能让信发字段的问题拖垮整帧状态解析。
 */
fun parseSignageInfo(raw: JSONObject?): SignageInfo? {
    if (raw == null) return null
    return try {
        fun s(key: String): String? = if (raw.opt(key) is String) raw.getString(key).ifBlank { null } else null
        fun longField(obj: JSONObject, key: String): Long? = (obj.opt(key) as? Number)?.toLong()
        fun intField(obj: JSONObject, key: String): Int? = (obj.opt(key) as? Number)?.toInt()
        val elements = mutableListOf<SignageElement>()
        val rawElements = raw.optJSONArray("elements")
        if (rawElements != null) {
            for (index in 0 until rawElements.length()) {
                val el = rawElements.optJSONObject(index) ?: continue
                val elementId = if (el.opt("elementId") is String) el.getString("elementId") else continue
                val resources = mutableListOf<SignageResource>()
                val rawResources = el.optJSONArray("resources")
                if (rawResources != null) {
                    for (r in 0 until rawResources.length()) {
                        val res = rawResources.optJSONObject(r) ?: continue
                        val rid = if (res.opt("resourceId") is String) res.getString("resourceId") else continue
                        resources += SignageResource(
                            resourceId = rid,
                            resourceType = if (res.opt("resourceType") is String) res.getString("resourceType") else "",
                            resourceName = if (res.opt("resourceName") is String) res.getString("resourceName") else null,
                        )
                    }
                }
                val playRaw = el.optJSONObject("playStatus")
                val playStatus = playRaw?.let { ps ->
                    val docRaw = ps.optJSONObject("documentPage")
                    SignagePlayStatus(
                        status = if (ps.opt("status") is String) ps.getString("status") else "",
                        resourceId = if (ps.opt("resourceId") is String) ps.getString("resourceId") else null,
                        positionMs = longField(ps, "positionMs"),
                        durationMs = longField(ps, "durationMs"),
                        documentPage = docRaw?.let { doc ->
                            SignageDocumentPage(
                                pageNumber = intField(doc, "pageNumber"),
                                pageCount = intField(doc, "pageCount"),
                                previousPageNumber = intField(doc, "previousPageNumber"),
                                nextPageNumber = intField(doc, "nextPageNumber"),
                            )
                        },
                    )
                }
                val elButtons = mutableMapOf<String, Boolean>()
                val rawElButtons = el.optJSONObject("buttons")
                if (rawElButtons != null) {
                    for (key in ELEMENT_BUTTON_KEYS) {
                        if (rawElButtons.opt(key) is Boolean) elButtons[key] = rawElButtons.getBoolean(key)
                    }
                }
                elements += SignageElement(
                    elementId = elementId,
                    elementType = if (el.opt("elementType") is String) el.getString("elementType") else "",
                    elementName = if (el.opt("elementName") is String) el.getString("elementName") else elementId,
                    playMode = if (el.opt("playMode") is String) el.getString("playMode") else "",
                    resources = resources,
                    playStatus = playStatus,
                    buttons = elButtons,
                )
            }
        }
        SignageInfo(
            programStatus = s("programStatus") ?: "",
            programId = s("programId"),
            programName = s("programName"),
            programType = s("programType"),
            updatedAt = longField(raw, "updatedAt"),
            pageId = s("pageId"),
            pageIndex = intField(raw, "pageIndex"),
            pageCount = intField(raw, "pageCount"),
            playMode = s("playMode"),
            elements = elements,
        )
    } catch (_: Exception) {
        null
    }
}

fun parseFlowSnapshot(message: JSONObject): FlowSnapshot {
    if (message.opt("type") != "device.task_flow.state") throw IllegalArgumentException("消息类型不是设备状态")
    val payload = requiredObject(message.opt("payload"), "payload")
    if (!payload.has("command")) throw IllegalArgumentException("payload 缺少 command 字段")
    val rawInfo = requiredObject(payload.opt("deviceInfo"), "deviceInfo")
    val battery = rawInfo.opt("robotBatteryPercent")
    if (battery != null && battery != JSONObject.NULL) {
        val number = (battery as? Number)?.toDouble()
        if (number == null || number % 1.0 != 0.0 || number < 0 || number > 100) {
            throw IllegalArgumentException("robotBatteryPercent 必须是 0–100 的整数或 null")
        }
    }
    if (!rawInfo.isNull("robotIp") && rawInfo.opt("robotIp") !is String) {
        throw IllegalArgumentException("robotIp 必须是字符串或 null")
    }
    if (!rawInfo.isNull("robotCharging") && rawInfo.opt("robotCharging") !is Boolean) {
        throw IllegalArgumentException("robotCharging 必须是布尔值或 null")
    }
    if (rawInfo.opt("deviceName") !is String) throw IllegalArgumentException("deviceName 必须是字符串")
    if (rawInfo.opt("robotErrorMessage") !is String) throw IllegalArgumentException("robotErrorMessage 必须是字符串")

    val volumeInfo = rawInfo.optJSONObject("volumeInfo")
    fun volumeField(name: String): Int? {
        val value = volumeInfo?.opt(name) as? Number ?: return null
        return value.toInt().coerceIn(0, 100)
    }
    val deviceInfo = DeviceInfo(
        deviceName = rawInfo.getString("deviceName"),
        robotConnected = requiredBoolean(rawInfo, "robotConnected", "robotConnected"),
        robotIp = if (rawInfo.isNull("robotIp")) null else rawInfo.getString("robotIp"),
        robotBatteryPercent = if (battery == null || battery == JSONObject.NULL) null else (battery as Number).toInt(),
        robotCharging = if (rawInfo.isNull("robotCharging")) null else rawInfo.getBoolean("robotCharging"),
        robotNormal = requiredBoolean(rawInfo, "robotNormal", "robotNormal"),
        robotErrorMessage = rawInfo.getString("robotErrorMessage"),
        systemVolume = volumeField("systemVolume"),
        mediaVolume = volumeField("mediaVolume"),
        signage = parseSignageInfo(rawInfo.optJSONObject("signageInfo")),
    )

    val command = if (payload.isNull("command")) {
        null
    } else {
        val rawCommand = requiredObject(payload.opt("command"), "command")
        val tasks = rawCommand.opt("tasks")
        if (tasks !is JSONArray) throw IllegalArgumentException("command.tasks 必须是数组")
        val name = rawCommand.opt("name")
        TaskCommand(
            name = if (name is String && name.isNotBlank()) name else "未命名流程",
            tasks = List(tasks.length()) { index -> parseTask(tasks.get(index), "command.tasks[$index]") },
        )
    }

    val rawState = requiredObject(payload.opt("taskState"), "taskState")
    for (key in listOf("taskIndex", "status", "innerTaskIndex", "innerTaskStatus")) {
        if (!rawState.has(key)) throw IllegalArgumentException("taskState 缺少 $key 字段")
    }
    if (rawState.opt("status") !is String) throw IllegalArgumentException("主任务状态必须是字符串")
    if (!rawState.isNull("innerTaskStatus") && rawState.opt("innerTaskStatus") !is String) {
        throw IllegalArgumentException("子任务状态必须是字符串或 null")
    }
    val taskIndex = normalizeIndex(rawState.opt("taskIndex"), "主任务")
    val innerTaskIndex = normalizeIndex(rawState.opt("innerTaskIndex"), "子任务")
    val hasTask = taskIndex >= 0
    val hasInner = innerTaskIndex >= 0
    if (!hasTask) {
        if (rawState.getString("status") != "IDLE") throw IllegalArgumentException("无主任务时状态必须为 IDLE")
        if (hasInner) throw IllegalArgumentException("无主任务时不能存在当前子任务")
    } else {
        if (command == null) throw IllegalArgumentException("有当前任务时 command 不能为 null")
        if (taskIndex >= command.tasks.size) throw IllegalArgumentException("主任务索引超出任务数组范围")
        if (rawState.getString("status") == "IDLE") throw IllegalArgumentException("有主任务时状态不能为 IDLE")
    }
    val innerStatus = if (rawState.isNull("innerTaskStatus")) null else rawState.getString("innerTaskStatus")
    if (!hasInner) {
        if (innerStatus != null) throw IllegalArgumentException("无当前子任务时子状态必须为 null")
    } else {
        if (!hasTask || command == null) throw IllegalArgumentException("有子任务时必须先有主任务")
        val inners = command.tasks[taskIndex].innerTasks ?: emptyList()
        if (innerTaskIndex >= inners.size) throw IllegalArgumentException("子任务索引超出子任务数组范围")
        if (innerStatus == null) throw IllegalArgumentException("当前子任务缺少状态")
    }
    val rawButtons = requiredObject(payload.opt("buttons"), "buttons")
    val buttons = BUTTON_KEYS.associateWith { key -> requiredBoolean(rawButtons, key, "buttons.$key") }.toMutableMap()
    // 节目级信发按钮是后加的字段，老设备不回传时不报错，只在回传了才纳入（sendAction 按此校验）。
    for (key in PROGRAM_BUTTON_KEYS) {
        if (rawButtons.opt(key) is Boolean) buttons[key] = rawButtons.getBoolean(key)
    }
    return FlowSnapshot(
        deviceCode = if (payload.opt("deviceCode") is String) payload.getString("deviceCode") else "",
        deviceInfo = deviceInfo,
        command = command,
        taskState = TaskState(taskIndex, rawState.getString("status"), innerTaskIndex, innerStatus),
        buttons = buttons,
    )
}

fun getCurrentTasks(snapshot: FlowSnapshot?): Pair<TaskNode?, TaskNode?> {
    if (snapshot?.command == null || snapshot.taskState.taskIndex < 0) return null to null
    val task = snapshot.command.tasks.getOrNull(snapshot.taskState.taskIndex)
    val inner = if (task != null && snapshot.taskState.innerTaskIndex >= 0) {
        task.innerTasks?.getOrNull(snapshot.taskState.innerTaskIndex)
    } else {
        null
    }
    return task to inner
}

fun buildRoutePoints(snapshot: FlowSnapshot?, canControl: Boolean): List<RoutePoint> {
    val command = snapshot?.command ?: return emptyList()
    val currentIndex = snapshot.taskState.taskIndex
    return command.tasks.mapIndexedNotNull { rootIndex, task ->
        val stepId = task.stepId
        if (
            task.type != "navigation" ||
            task.isShow == false ||
            stepId == null ||
            stepId <= 0
        ) {
            return@mapIndexedNotNull null
        }
        val point = task.content.optString("command").trim()
        val pointName = task.content.optString("pointName").trim()
        val progress = when {
            currentIndex >= 0 && rootIndex < currentIndex -> RouteProgress.Completed
            rootIndex == currentIndex -> RouteProgress.Active
            else -> RouteProgress.Pending
        }
        RoutePoint(
            key = "step:$stepId",
            name = taskDisplayName(task),
            rootIndex = rootIndex,
            stepId = stepId,
            point = point,
            pointName = pointName,
            progress = progress,
            canNavigate = canControl && snapshot.buttons["pauseTask"] == true && point.isNotEmpty() && pointName.isNotEmpty(),
        )
    }
}

private fun requiredBooleanItem(obj: JSONObject, key: String, path: String): Boolean {
    if (obj.opt(key) !is Boolean) throw IllegalArgumentException("$path.$key 必须是布尔值")
    return obj.getBoolean(key)
}

private fun parsePointItem(value: Any?, path: String): PointItem {
    val obj = requiredObject(value, path)
    return PointItem(
        id = integerField(obj, "id") ?: 0,
        groupId = integerField(obj, "groupId") ?: 0,
        groupName = if (obj.opt("groupName") is String) obj.getString("groupName") else "",
        name = if (obj.opt("name") is String) obj.getString("name") else "",
        command = if (obj.opt("command") is String) obj.getString("command") else "",
        isActive = requiredBooleanItem(obj, "isActive", path),
        isShow = requiredBooleanItem(obj, "isShow", path),
        isChargingPile = requiredBooleanItem(obj, "isChargingPile", path),
        isUiVisible = requiredBooleanItem(obj, "isUiVisible", path),
        sortOrder = integerField(obj, "sortOrder") ?: 0,
    )
}

fun parsePointGroupMessage(message: JSONObject): Pair<String, PointGroup?> {
    if (message.opt("type") != "device.point_group") throw IllegalArgumentException("消息类型不是点位分组")
    val payload = requiredObject(message.opt("payload"), "payload")
    val deviceCode = if (payload.opt("deviceCode") is String) payload.getString("deviceCode") else ""
    if (payload.isNull("pointGroup")) return deviceCode to null
    return deviceCode to parsePointGroupObject(requiredObject(payload.opt("pointGroup"), "pointGroup"))
}

private fun parsePointGroupObject(raw: JSONObject): PointGroup {
    val pointsRaw = raw.opt("points")
    if (pointsRaw !is JSONArray) throw IllegalArgumentException("pointGroup.points 必须是数组")
    val points = List(pointsRaw.length()) { index -> parsePointItem(pointsRaw.get(index), "pointGroup.points[$index]") }
    return PointGroup(
        id = integerField(raw, "id") ?: 0,
        name = if (raw.opt("name") is String) raw.getString("name") else "",
        pointCount = integerField(raw, "pointCount") ?: points.size,
        points = points,
    )
}

fun parseTaskModes(message: JSONObject): Pair<String, TaskModes> {
    if (message.opt("type") != "device.task_mode") throw IllegalArgumentException("消息类型不是任务模式")
    val payload = requiredObject(message.opt("payload"), "payload")
    val deviceCode = if (payload.opt("deviceCode") is String) payload.getString("deviceCode") else ""
    val modes = requiredObject(payload.opt("modes"), "modes")
    fun extract(key: String): List<String> {
        val array = modes.opt(key)
        if (array !is JSONArray) return emptyList()
        return List(array.length()) { array.opt(it) }.filterIsInstance<String>()
    }
    return deviceCode to TaskModes(extract("guide"), extract("explain"), extract("unassigned"))
}

private fun toVoiceId(value: Any?): Int? {
    if (value is Number && value.toDouble().isFinite()) return value.toInt()
    if (value is String && value.isNotBlank()) {
        val number = value.toDoubleOrNull()
        if (number != null && number.isFinite()) return number.toInt()
    }
    return null
}

private fun configCandidates(source: Any?): List<JSONObject> {
    val found = mutableListOf<JSONObject>()
    fun push(value: Any?) {
        if (value is JSONObject) found += value
    }
    if (source is JSONObject) {
        push(source)
        push(source.opt("data"))
        push(source.opt("config"))
        val payload = source.optJSONObject("payload")
        if (payload != null) {
            push(payload)
            push(payload.opt("config"))
            push(payload.opt("data"))
        }
    }
    return found
}

private fun looksLikeRuntime(obj: JSONObject): Boolean {
    return obj.opt("device") is JSONObject ||
        obj.opt("voiceConfiguration") is JSONObject ||
        obj.opt("agentApplication") is JSONObject
}

fun extractDeviceVoice(source: Any?): DeviceVoiceInfo? {
    val config = configCandidates(source).firstOrNull(::looksLikeRuntime) ?: return null
    if (!looksLikeRuntime(config) && configCandidates(source).none(::looksLikeRuntime)) return null
    val device = config.optJSONObject("device")
    val deviceVoiceId = toVoiceId(device?.opt("voiceToneId"))
    if (device != null && deviceVoiceId != null) {
        return DeviceVoiceInfo(
            id = deviceVoiceId,
            name = if (device.opt("voiceToneName") is String) device.getString("voiceToneName") else "",
            voiceCode = if (device.opt("voiceToneCode") is String) device.getString("voiceToneCode") else "",
        )
    }
    fun pickFirst(holder: JSONObject?): DeviceVoiceInfo? {
        val tones = holder?.opt("voiceTones") as? JSONArray ?: return null
        if (tones.length() == 0) return null
        val first = tones.opt(0) as? JSONObject ?: return null
        val id = toVoiceId(first.opt("id")) ?: return null
        val name = when {
            first.opt("name") is String -> first.getString("name")
            first.opt("displayName") is String -> first.getString("displayName")
            else -> ""
        }
        return DeviceVoiceInfo(
            id = id,
            name = name,
            voiceCode = if (first.opt("voiceCode") is String) first.getString("voiceCode") else "",
        )
    }
    return pickFirst(config.optJSONObject("voiceConfiguration"))
        ?: pickFirst(config.optJSONObject("resources"))
}

/** null 表示不是运行时配置；用 Optional 语义：返回 Pair(found, voice)。 */
fun readDeviceVoice(source: Any?): Pair<Boolean, DeviceVoiceInfo?> {
    if (configCandidates(source).none(::looksLikeRuntime)) return false to null
    return true to extractDeviceVoice(source)
}

fun extractPointGroup(source: Any?): Pair<Boolean, PointGroup?> {
    val config = configCandidates(source).firstOrNull { obj ->
        val application = obj.opt("application")
        application is JSONObject && application.has("pointGroup")
    } ?: return false to null
    val application = config.getJSONObject("application")
    if (application.isNull("pointGroup")) return true to null
    return true to parsePointGroupObject(requiredObject(application.opt("pointGroup"), "pointGroup"))
}

fun runtimeConfigAction(message: JSONObject): String {
    if (message.opt("action") is String) return message.getString("action")
    val payload = message.optJSONObject("payload")
    if (payload?.opt("action") is String) return payload.getString("action")
    return ""
}

private fun str(value: Any?): String = if (value is String) value.trim() else ""

fun extractRuntimeDevice(source: Any?): Pair<Boolean, RuntimeDevice?> {
    val config = configCandidates(source).firstOrNull(::looksLikeRuntime) ?: return false to null
    val device = config.optJSONObject("device") ?: JSONObject()
    val agent = config.optJSONObject("agentApplication") ?: JSONObject()
    fun uniq(values: List<String>) = values.filter { it.isNotEmpty() }.distinct()
    val suggested = uniq(
        ((agent.opt("suggestedQuestions") as? JSONArray)?.let { array ->
            List(array.length()) { str(array.opt(it)).take(120) }
        } ?: emptyList()),
    ).take(20)
    val wake = mutableListOf<String>()
    (config.opt("wakeWords") as? JSONArray)?.let { array ->
        for (index in 0 until array.length()) {
            val item = array.opt(index)
            wake += if (item is JSONObject) str(item.opt("text")) else str(item)
        }
    }
    (config.opt("englishWakeWords") as? JSONArray)?.let { array ->
        for (index in 0 until array.length()) {
            val item = array.opt(index) as? JSONObject ?: continue
            wake += str(item.opt("chineseText"))
            wake += str(item.opt("englishText")).ifEmpty { str(item.opt("text")) }
        }
    }
    val enabled = device.opt("isEnabled")
    return true to RuntimeDevice(
        deviceCode = str(device.opt("deviceCode")).ifEmpty { str(device.opt("id")) },
        name = str(device.opt("name")),
        location = str(device.opt("location")),
        tenantName = str(device.opt("tenantName")),
        groupName = str(device.opt("groupName")),
        applicationName = str(device.opt("applicationName")),
        authorizationType = str(device.opt("authorizationType")),
        authorizationTypeLabel = str(device.opt("authorizationTypeLabel")),
        expiresAt = str(device.opt("expiresAt")).ifEmpty { str(config.opt("expiresAt")) },
        authorizationExpired = config.opt("authorizationExpired") == true,
        isEnabled = if (enabled is Boolean) enabled else null,
        isSoftwareTrial = device.opt("isSoftwareTrial") == true,
        softwareVersion = str(device.opt("softwareVersion")),
        systemVersion = str(device.opt("systemVersion")),
        lastHeartbeat = str(device.opt("lastHeartbeat")),
        lastAuthAt = str(device.opt("lastAuthAt")),
        status = str(device.opt("status")).lowercase(),
        agentName = str(agent.opt("name")).ifEmpty { str(device.opt("agentApplicationName")) },
        llmModelName = str(agent.opt("llmModelName")),
        openingMessage = str(agent.opt("openingMessage")),
        suggestedQuestions = suggested,
        wakeWords = uniq(wake),
        hasLogArchive = device.opt("hasLogArchive") == true,
        logArchiveFileName = str(device.opt("logArchiveFileName")),
        logArchiveUploadedAt = str(device.opt("logArchiveUploadedAt")),
    )
}

fun runtimeStatusOnline(status: String?): Boolean? = when (status?.trim()?.lowercase()) {
    "online" -> true
    "offline" -> false
    else -> null
}

fun parseDevicePresence(message: JSONObject, deviceCode: String): Boolean? {
    val type = (message.opt("type") as? String)?.lowercase() ?: ""
    if (!type.startsWith("device") || type.startsWith("device.runtime_config") || type == "device.task_flow.state") {
        return null
    }
    val payload = message.optJSONObject("payload") ?: message
    val scopes = listOfNotNull(payload, payload.optJSONObject("device"), payload.optJSONObject("data"), payload.optJSONObject("event"))
    fun codeOf(obj: JSONObject): String {
        val value = obj.opt("deviceCode") ?: obj.opt("device_code") ?: obj.opt("code")
        return if (value is String) value.trim() else ""
    }
    val code = scopes.map { codeOf(it) }.firstOrNull { it.isNotEmpty() } ?: ""
    if (code.isEmpty() || code != deviceCode.trim()) return null
    for (scope in scopes) {
        for (key in listOf("isOnline", "is_online", "online")) {
            if (scope.opt(key) is Boolean) return scope.getBoolean(key)
        }
        for (key in listOf("status", "state", "event", "action")) {
            val value = (scope.opt(key) as? String)?.lowercase() ?: ""
            if (Regex("offline|disconnect").containsMatchIn(value)) return false
            if (Regex("online|connected").containsMatchIn(value)) return true
        }
    }
    if (Regex("offline|disconnect").containsMatchIn(type)) return false
    if (Regex("online|connected").containsMatchIn(type)) return true
    return null
}

fun parseAsrDeviceStatus(source: Any?): AsrDeviceStatus {
    val data = if (source is JSONObject && source.opt("data") is JSONObject && (source.optJSONObject("data")?.has("configured") == true)) {
        source.getJSONObject("data")
    } else {
        source
    }
    if (data !is JSONObject || data.opt("configured") !is Boolean) {
        throw IllegalArgumentException(readCloudError(source).ifEmpty { "语音识别状态格式无法识别" })
    }
    fun num(value: Any?): Double? = if (value is Number && value.toDouble().isFinite()) value.toDouble() else null
    return AsrDeviceStatus(
        configured = data.getBoolean("configured"),
        isActive = data.opt("isActive") == true,
        model = if (data.opt("model") is String) data.getString("model") else "",
        protocol = if (data.opt("protocol") is String) data.getString("protocol") else "",
        vadThreshold = num(data.opt("vadThreshold")),
        vadSilenceDurationMs = num(data.opt("vadSilenceDurationMs")),
        updatedAt = if (data.opt("updated_at") is String) data.getString("updated_at") else "",
    )
}

private fun normalizeResource(kind: String, raw: Any?, index: Int): DeviceResourceItem? {
    if (raw !is JSONObject) return null
    fun s(key: String) = if (raw.opt(key) is String) raw.getString(key).trim() else ""
    val id = if (raw.isNull("id") || !raw.has("id")) "$kind-$index" else raw.get("id").toString()
    if (kind == "models") {
        val name = s("c_name").ifEmpty { s("e_name") }.ifEmpty { s("file_name") }.ifEmpty { "模型 $id" }
        val extra = listOf(s("gender"), s("direction"), s("e_name")).filter { it.isNotEmpty() }.joinToString(" · ")
        val image = s("image_path")
        return DeviceResourceItem(id, name, extra, image, image)
    }
    if (kind == "voiceTones") {
        return DeviceResourceItem(
            id = id,
            name = s("name").ifEmpty { s("displayName") }.ifEmpty { s("voiceCode") }.ifEmpty { "音色 $id" },
            extra = s("voiceCode"),
            url = s("audioUrl"),
            thumb = s("iconUrl"),
        )
    }
    val url = s("url")
    return DeviceResourceItem(
        id = id,
        name = s("name").ifEmpty { "资源 $id" },
        extra = listOf(s("category"), s("colorTheme")).filter { it.isNotEmpty() }.joinToString(" · "),
        url = url,
        thumb = if (kind == "images") url else "",
    )
}

fun extractDeviceResources(source: Any?): DeviceResources? {
    val holder = configCandidates(source).firstOrNull { it.opt("resources") is JSONObject } ?: return null
    val resources = holder.getJSONObject("resources")
    fun list(kind: String): List<DeviceResourceItem> {
        val array = resources.opt(kind) as? JSONArray ?: return emptyList()
        return List(array.length()) { normalizeResource(kind, array.opt(it), it) }.filterNotNull()
    }
    return DeviceResources(list("images"), list("videos"), list("models"), list("voiceTones"))
}

fun parseTtsOptions(data: Any?): Pair<List<VoiceTone>, Int?> {
    val root = requiredObject(data, "TTS options")
    val rawVoices = root.opt("voices") ?: root.opt("items") ?: root.opt("list")
    if (rawVoices !is JSONArray) throw IllegalArgumentException("音色列表必须是数组")
    val voices = List(rawVoices.length()) { index -> parseVoiceTone(rawVoices.get(index), "voices[$index]") }
    val defaultVoice = voices.firstOrNull { it.isDefault }
    val defaultId = defaultVoice?.id ?: integerField(root, "defaultVoiceId")
    return voices to defaultId
}

private fun parseVoiceTone(value: Any?, path: String): VoiceTone {
    val obj = requiredObject(value, path)
    fun s(key: String) = if (obj.opt(key) is String) obj.getString(key) else ""
    fun n(key: String, fallback: Double) = if (obj.opt(key) is Number) (obj.get(key) as Number).toDouble() else fallback
    val display = s("displayName").ifEmpty { s("name") }
    val icon = s("iconUrl").ifEmpty { s("avatarPath") }
    return VoiceTone(
        id = integerField(obj, "id") ?: 0,
        displayName = display,
        voiceCode = s("voiceCode"),
        audioUrl = s("audioUrl"),
        iconUrl = icon,
        speechRate = n("speechRate", 1.0),
        pitchRate = n("pitchRate", 1.0),
        volume = n("volume", 50.0),
        customTestText = s("customTestText"),
        gender = s("gender"),
        isDefault = obj.opt("isDefault") == true,
    )
}

fun parseVoiceChatResult(source: Any?): VoiceChatResult {
    val data = if (
        source is JSONObject &&
        source.opt("data") is JSONObject &&
        (source.getJSONObject("data").has("answerText") || source.getJSONObject("data").has("sessionId"))
    ) {
        source.getJSONObject("data")
    } else {
        source
    }
    if (data !is JSONObject || (data.opt("answerText") !is String && data.opt("sessionId") !is String)) {
        throw IllegalArgumentException(readCloudError(source).ifEmpty { "问答结果格式无法识别" })
    }
    fun s(key: String) = if (data.opt(key) is String) data.getString(key) else ""
    var answer = s("answerText")
    if (answer.isBlank() && data.opt("answerBlocks") is JSONArray) {
        val blocks = data.getJSONArray("answerBlocks")
        answer = List(blocks.length()) { index ->
            val block = blocks.opt(index)
            when (block) {
                is String -> block
                is JSONObject -> {
                    val text = if (block.opt("text") is String) block.getString("text") else ""
                    text.ifEmpty { if (block.opt("content") is String) block.getString("content") else "" }
                }
                else -> ""
            }
        }.filter { it.isNotEmpty() }.joinToString("\n")
    }
    val follows = (data.opt("followUpSuggestedQuestions") as? JSONArray)?.let { array ->
        List(array.length()) { array.opt(it) }.filterIsInstance<String>().filter { it.isNotBlank() }
    } ?: emptyList()
    val audio = data.opt("audioBase64")
    return VoiceChatResult(
        sessionId = s("sessionId"),
        questionText = s("questionText"),
        answerText = answer,
        followUpSuggestedQuestions = follows,
        audioBase64 = if (audio is String && audio.isNotEmpty()) audio else null,
        audioContentType = s("audioContentType").ifEmpty { "audio/wav" },
    )
}

fun parseAsrTranscript(message: JSONObject): Pair<String, Boolean?>? {
    val payload = message.optJSONObject("payload") ?: message
    fun pick(holder: JSONObject): String? {
        for (key in listOf("text", "transcript", "sentence")) {
            if (holder.opt(key) is String) return holder.getString(key)
        }
        return null
    }
    val result = payload.optJSONObject("result")
    val text = pick(payload) ?: result?.let(::pick) ?: return null
    val flags = listOf(
        payload.opt("isFinal"),
        payload.opt("final"),
        payload.opt("is_final"),
        payload.opt("sentenceEnd"),
        payload.opt("sentence_end"),
        result?.opt("isFinal"),
        result?.opt("sentenceEnd"),
    )
    val flag = flags.firstOrNull { it is Boolean } as? Boolean
    return text to flag
}

fun readAsrError(message: JSONObject): String {
    val payload = message.optJSONObject("payload") ?: JSONObject()
    val err = when {
        message.opt("error") is JSONObject -> message.getJSONObject("error")
        payload.opt("error") is JSONObject -> payload.getJSONObject("error")
        else -> payload
    }
    val msg = when {
        err.opt("message") is String -> err.getString("message")
        payload.opt("message") is String -> payload.getString("message")
        else -> ""
    }
    val codeValue = err.opt("code")
    val code = when (codeValue) {
        is String, is Number -> codeValue.toString()
        else -> ""
    }
    return if (msg.isNotEmpty() && code.isNotEmpty()) "$msg（$code）" else msg.ifEmpty { code }
}

fun isVoiceBound(message: JSONObject): Boolean {
    return message.opt("type") == "device.voice.bound" && message.opt("payload") is JSONObject
}

private val ASR_DONE = Regex("^asr\\.(done|complete|completed|finished|final|session\\.(done|complete|completed))$")

fun isAsrDone(type: String): Boolean = ASR_DONE.matches(type)

fun genderLabel(gender: String): String {
    val value = gender.trim().lowercase()
    return when (value) {
        "male", "m", "男", "男声" -> "男声"
        "female", "f", "女", "女声" -> "女声"
        "child", "kid", "童", "童声" -> "童声"
        else -> gender.trim()
    }
}

fun maskDeviceCode(code: String): String {
    return if (code.length > 14) "${code.take(6)}…${code.takeLast(4)}" else code
}

fun renderPresenceText(template: String, name: String): String {
    return template.replace("{name}", name.trim().ifEmpty { "设备" }).trim()
}
