package com.ccsvip.dhcontrol.client

import com.ccsvip.dhcontrol.protocol.AsrDeviceStatus
import com.ccsvip.dhcontrol.protocol.ConnectionConfig
import com.ccsvip.dhcontrol.protocol.DeviceResources
import com.ccsvip.dhcontrol.protocol.FlowSnapshot
import com.ccsvip.dhcontrol.protocol.PointGroup
import com.ccsvip.dhcontrol.protocol.RuntimeDevice
import com.ccsvip.dhcontrol.protocol.TaskModes
import com.ccsvip.dhcontrol.protocol.VoiceChatResult
import com.ccsvip.dhcontrol.protocol.VoiceTone
import com.ccsvip.dhcontrol.store.DeviceHistory
import com.ccsvip.dhcontrol.store.PresenceAlert
import com.ccsvip.dhcontrol.store.ServerHistory

enum class ConnStatus { Disconnected, Connecting, Reconnecting, Connected }
enum class LogDir { Incoming, Outgoing, System }
enum class AsrPhase { Idle, Starting, Recording, Finishing }
enum class AsrTarget { Broadcast, Question }

data class LogEntry(
    val id: String,
    val direction: LogDir,
    val type: String,
    val raw: String,
    val timestamp: String,
)

data class ChatTurn(
    val id: String,
    val question: String,
    val result: VoiceChatResult?,
    val error: String?,
    val pending: Boolean,
    val timestamp: String,
)

data class PresenceEvent(
    val id: Long,
    val online: Boolean,
    val text: String,
    val deviceName: String,
    val deviceCode: String,
    val at: String,
)

data class Notice(val id: Long, val text: String, val error: Boolean)

data class AsrNote(val id: Long, val target: AsrTarget, val text: String?, val error: String?)

data class UiState(
    val config: ConnectionConfig,
    val activeConfig: ConnectionConfig? = null,
    val status: ConnStatus = ConnStatus.Disconnected,
    val activeUrl: String = "",
    val snapshot: FlowSnapshot? = null,
    val screenOnline: Boolean? = null,
    val deviceOnline: Boolean? = null,
    val error: String? = null,
    val isQuerying: Boolean = false,
    val lastReceivedAt: String? = null,
    val logs: List<LogEntry> = emptyList(),
    val pointGroup: PointGroup? = null,
    val taskModes: TaskModes? = null,
    val pointGroupLoading: Boolean = false,
    val taskModesLoading: Boolean = false,
    val voices: List<VoiceTone> = emptyList(),
    val currentVoice: VoiceTone? = null,
    val voiceLoading: Boolean = false,
    val voiceBinding: Boolean = false,
    val voicePreviewing: Boolean = false,
    val previewText: String? = null,
    val runtimeDevice: RuntimeDevice? = null,
    val deviceHistory: List<DeviceHistory> = emptyList(),
    val serverHistory: List<ServerHistory> = emptyList(),
    val presenceAlert: PresenceAlert = PresenceAlert(),
    val presenceSpeaking: Boolean = false,
    val presenceEvent: PresenceEvent? = null,
    val asrStatus: AsrDeviceStatus? = null,
    val asrError: String? = null,
    val asrLoading: Boolean = false,
    val resources: DeviceResources? = null,
    val resourcesLoading: Boolean = false,
    val chatTurns: List<ChatTurn> = emptyList(),
    val chatSending: Boolean = false,
    val asrPhase: AsrPhase = AsrPhase.Idle,
    val asrTarget: AsrTarget? = null,
    val asrText: String = "",
    val notice: Notice? = null,
    val asrNote: AsrNote? = null,
    val questionHistory: List<String> = emptyList(),
    val broadcastHistory: List<String> = emptyList(),
) {
    val canControl: Boolean
        get() = status == ConnStatus.Connected && screenOnline == true && snapshot != null

    val configDirty: Boolean
        get() = activeConfig != null && activeConfig != config
}
