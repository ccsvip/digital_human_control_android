package com.ccsvip.dhcontrol.protocol

import org.json.JSONObject

data class DeviceInfo(
    val deviceName: String,
    val robotConnected: Boolean,
    val robotIp: String?,
    val robotBatteryPercent: Int?,
    val robotCharging: Boolean?,
    val robotNormal: Boolean,
    val robotErrorMessage: String,
    val systemVolume: Int? = null,
    val mediaVolume: Int? = null,
)

class TaskNode(
    val raw: JSONObject,
    val innerTasks: List<TaskNode>?,
) {
    val type: String = if (raw.opt("type") is String) raw.getString("type") else ""
    val content: JSONObject = raw.optJSONObject("content") ?: JSONObject()
    val stepId: Int? = integerField(raw, "step_id")
    val isShow: Boolean? = if (raw.opt("is_show") is Boolean) raw.getBoolean("is_show") else null
}

data class TaskCommand(
    val name: String,
    val tasks: List<TaskNode>,
)

data class TaskState(
    val taskIndex: Int,
    val status: String,
    val innerTaskIndex: Int,
    val innerTaskStatus: String?,
)

data class FlowSnapshot(
    val deviceCode: String,
    val deviceInfo: DeviceInfo,
    val command: TaskCommand?,
    val taskState: TaskState,
    val buttons: Map<String, Boolean>,
)

enum class RouteProgress { Completed, Active, Pending }

data class RoutePoint(
    val key: String,
    val name: String,
    val rootIndex: Int,
    val stepId: Int,
    val point: String,
    val pointName: String,
    val progress: RouteProgress,
    val canNavigate: Boolean,
)

data class PointItem(
    val id: Int,
    val groupId: Int,
    val groupName: String,
    val name: String,
    val command: String,
    val isActive: Boolean,
    val isShow: Boolean,
    val isChargingPile: Boolean,
    val isUiVisible: Boolean,
    val sortOrder: Int,
)

data class PointGroup(
    val id: Int,
    val name: String,
    val pointCount: Int,
    val points: List<PointItem>,
)

data class TaskModes(
    val guide: List<String>,
    val explain: List<String>,
    val unassigned: List<String>,
)

data class VoiceTone(
    val id: Int,
    val displayName: String,
    val voiceCode: String,
    val audioUrl: String,
    val iconUrl: String,
    val speechRate: Double,
    val pitchRate: Double,
    val volume: Double,
    val customTestText: String,
    val gender: String,
    val isDefault: Boolean,
)

data class DeviceVoiceInfo(
    val id: Int,
    val name: String,
    val voiceCode: String,
)

data class RuntimeDevice(
    val deviceCode: String,
    val name: String,
    val location: String,
    val tenantName: String,
    val groupName: String,
    val applicationName: String,
    val authorizationType: String,
    val authorizationTypeLabel: String,
    val expiresAt: String,
    val authorizationExpired: Boolean,
    val isEnabled: Boolean?,
    val isSoftwareTrial: Boolean,
    val softwareVersion: String,
    val systemVersion: String,
    val lastHeartbeat: String,
    val lastAuthAt: String,
    val status: String,
    val agentName: String,
    val llmModelName: String,
    val openingMessage: String,
    val suggestedQuestions: List<String>,
    val wakeWords: List<String>,
    val hasLogArchive: Boolean,
    val logArchiveFileName: String,
    val logArchiveUploadedAt: String,
)

data class AsrDeviceStatus(
    val configured: Boolean,
    val isActive: Boolean,
    val model: String,
    val protocol: String,
    val vadThreshold: Double?,
    val vadSilenceDurationMs: Double?,
    val updatedAt: String,
)

data class DeviceResourceItem(
    val id: String,
    val name: String,
    val extra: String,
    val url: String,
    val thumb: String,
)

data class DeviceResources(
    val images: List<DeviceResourceItem>,
    val videos: List<DeviceResourceItem>,
    val models: List<DeviceResourceItem>,
    val voiceTones: List<DeviceResourceItem>,
) {
    fun of(kind: String): List<DeviceResourceItem> = when (kind) {
        "images" -> images
        "videos" -> videos
        "models" -> models
        else -> voiceTones
    }
}

val RESOURCE_KINDS = listOf(
    "images" to "图片",
    "videos" to "视频",
    "models" to "数字人模型",
    "voiceTones" to "音色",
)

data class VoiceChatResult(
    val sessionId: String,
    val questionText: String,
    val answerText: String,
    val followUpSuggestedQuestions: List<String>,
    val audioBase64: String?,
    val audioContentType: String,
)

data class CloudError(
    val code: String,
    val message: String,
)

internal fun integerField(raw: JSONObject, key: String): Int? {
    if (!raw.has(key) || raw.isNull(key)) return null
    val value = raw.get(key)
    if (value !is Number) return null
    val number = value.toDouble()
    if (number % 1.0 != 0.0 || number < Int.MIN_VALUE.toDouble() || number > Int.MAX_VALUE.toDouble()) return null
    return number.toInt()
}
