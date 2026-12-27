package com.ccsvip.dhcontrol.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ccsvip.dhcontrol.AppModel
import com.ccsvip.dhcontrol.client.AsrTarget
import com.ccsvip.dhcontrol.client.ConnStatus
import com.ccsvip.dhcontrol.client.LogDir
import com.ccsvip.dhcontrol.client.UiState
import com.ccsvip.dhcontrol.protocol.ActionParams
import com.ccsvip.dhcontrol.protocol.ConnectionConfig
import com.ccsvip.dhcontrol.protocol.SignageElement
import com.ccsvip.dhcontrol.protocol.SignageInfo
import com.ccsvip.dhcontrol.protocol.getCurrentTasks
import com.ccsvip.dhcontrol.protocol.programPageParams
import com.ccsvip.dhcontrol.protocol.signageParams
import com.ccsvip.dhcontrol.protocol.maskDeviceCode
import com.ccsvip.dhcontrol.protocol.statusLabel
import com.ccsvip.dhcontrol.protocol.taskDisplayName
import com.ccsvip.dhcontrol.protocol.taskTypeLabel
import com.ccsvip.dhcontrol.store.DeviceHistory

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("总览", Icons.Filled.Home),
    Signage("信发", Icons.Filled.PlayArrow),
    Route("路线", Icons.Filled.Place),
    Talk("对话", Icons.Filled.Call),
    Device("设备", Icons.Filled.Settings),
    Logs("报文", Icons.AutoMirrored.Filled.List),
}

private data class Confirm(val title: String, val body: String, val ok: String, val danger: Boolean, val run: () -> Unit)

@Composable
fun DhApp(model: AppModel) {
    val state by model.client.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var micTarget by remember { mutableStateOf<AsrTarget?>(null) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val target = micTarget
        micTarget = null
        if (granted && target != null) model.client.startAsr(target)
        else if (!granted) model.client.toast("麦克风权限被拒绝，请在系统设置中允许使用麦克风", true)
    }
    LaunchedEffect(state.notice?.id) {
        val notice = state.notice ?: return@LaunchedEffect
        snack.showSnackbar(notice.text)
    }
    val ask: (String, String, String, Boolean, () -> Unit) -> Unit = { title, body, ok, danger, run ->
        confirm = Confirm(title, body, ok, danger, run)
    }
    val mic: (AsrTarget) -> Unit = { target ->
        micTarget = target
        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
    Scaffold(
        containerColor = Ink,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snack) },
        topBar = { StatusStrip(state, Tab.entries[tab].label) },
        bottomBar = { CompactTabBar(tab) { tab = it } },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).background(Ink)) {
            when (Tab.entries[tab]) {
                Tab.Home -> HomePage(state, model, ask)
                Tab.Signage -> SignagePage(state, model, ask)
                Tab.Route -> RoutePage(state, model, ask)
                Tab.Talk -> TalkPage(state, model, ask, mic)
                Tab.Device -> DevicePage(state, model)
                Tab.Logs -> LogPage(state, model)
            }
        }
    }
    confirm?.let { item ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = Card,
            titleContentColor = TextMain,
            textContentColor = TextMuted,
            title = { Text(item.title, fontWeight = FontWeight.SemiBold) },
            text = { Text(item.body, fontSize = 15.sp) },
            confirmButton = {
                SoftButton(item.ok, true, danger = item.danger, filled = true) {
                    confirm = null
                    item.run()
                }
            },
            dismissButton = { SoftButton("取消", true) { confirm = null } },
        )
    }
}

@Composable
private fun HomePage(state: UiState, model: AppModel, ask: (String, String, String, Boolean, () -> Unit) -> Unit) {
    val client = model.client
    val context = LocalContext.current
    var reveal by remember { mutableStateOf(false) }
    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val raw = result.data?.getStringExtra(QrScanActivity.EXTRA_VALUE).orEmpty()
        runCatching { client.bindDeviceCode(raw) }
            .onFailure { client.toast(it.message ?: "扫码失败", true) }
    }
    val (task, inner) = getCurrentTasks(state.snapshot)
    val busy = state.status == ConnStatus.Connecting || state.status == ConnStatus.Reconnecting
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Panel("设备与机器人") {
                val info = state.snapshot?.deviceInfo
                val runtime = state.runtimeDevice
                Text(info?.deviceName ?: runtime?.name ?: "等待设备", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(linkLabel(state), linkColor(state))
                    Pill(if (info?.robotConnected == true) "机器人已连接" else "机器人未连接", if (info?.robotConnected == true) Green else Coral)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("电量", color = TextMuted, fontSize = 12.sp)
                    Text(
                        info?.robotBatteryPercent?.let { "$it%" } ?: "未知",
                        color = TextMain,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
                Text("${chargeText(info?.robotCharging)}  ·  地址 ${info?.robotIp ?: "—"}", color = TextMuted, fontSize = 14.sp)
                if (info != null && !info.robotNormal) Text(info.robotErrorMessage.ifBlank { "机器人异常" }, color = Coral, fontSize = 14.sp)
                Text("最近快照 ${state.lastReceivedAt ?: "—"}", color = TextMuted, fontSize = 12.sp)
            }
        }
        item { VolumePanel(state, model) }
        item {
            Panel("当前任务") {
                Text(state.snapshot?.command?.name ?: "没有任务流程", color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("主任务  ${taskTypeLabel(task)} · ${taskDisplayName(task)}", color = TextMain, fontSize = 15.sp)
                Text(statusLabel(state.snapshot?.taskState?.status), color = Amber, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("子任务  ${taskTypeLabel(inner)} · ${taskDisplayName(inner)}", color = TextMuted, fontSize = 15.sp)
                Text(statusLabel(state.snapshot?.taskState?.innerTaskStatus), color = TextMuted, fontSize = 14.sp)
            }
        }
        item {
            ControlGrid(state, ask) { action ->
                runCatching { client.sendAction(action) }
                    .onSuccess { client.toast("指令已发送，等待设备状态更新") }
                    .onFailure { client.toast(it.message ?: "指令发送失败", true) }
            }
        }
        item {
            Panel("连接") {
                DhField("服务器", state.config.server) { client.setConfig(state.config.copy(server = it)) }
                DhField("端口", state.config.port) { client.setConfig(state.config.copy(port = it)) }
                DhField("设备号", state.config.deviceCode, secret = !reveal) { client.setConfig(state.config.copy(deviceCode = it)) }
                if (state.configDirty) {
                    Text(
                        "表单尚未生效。已连接动作仍打向 ${maskDeviceCode(state.activeConfig?.deviceCode.orEmpty())}，点重新连接才会切到新设备。",
                        color = Amber,
                        fontSize = 13.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SoftButton("扫码绑定", true, Modifier.weight(1f), filled = true) {
                        scanLauncher.launch(Intent(context, QrScanActivity::class.java))
                    }
                    SoftButton(if (reveal) "隐藏设备号" else "显示设备号", true, Modifier.weight(1f)) { reveal = !reveal }
                    CopyCode(state.config.deviceCode)
                }
                DeviceSwitchList(
                    history = state.deviceHistory,
                    currentCode = state.config.deviceCode,
                    activeCode = state.activeConfig?.deviceCode.orEmpty(),
                    status = state.status,
                    reveal = reveal,
                    onSwitch = { client.switchDevice(it) },
                    onRemove = { entry ->
                        val label = entry.name.ifBlank { maskDeviceCode(entry.code) }
                        ask("移除设备", "从已扫列表去掉 $label？当前连接不受影响。", "移除", true) {
                            client.removeDevice(entry.code)
                        }
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SoftButton(if (state.status == ConnStatus.Connected) "重新连接" else "连接", !busy, Modifier.weight(1.4f), filled = true) { client.connect() }
                    SoftButton("断开", state.status != ConnStatus.Disconnected, Modifier.weight(1f), danger = true) { client.disconnect() }
                    SoftButton(if (state.isQuerying) "查询中" else "刷新状态", state.status == ConnStatus.Connected && !state.isQuerying, Modifier.weight(1f)) {
                        client.requestState()
                    }
                }
                state.error?.let { Text(it, color = Coral, fontSize = 14.sp) }
                if (state.activeUrl.isNotEmpty()) Text(state.activeUrl, color = TextMuted, fontSize = 13.sp)
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

private fun signageStatusLabel(status: String): String = when (status) {
    "PLAYING" -> "播放中"
    "PAUSED" -> "已暂停"
    "STOPPED" -> "已停止"
    "IDLE" -> "空闲"
    else -> status.ifBlank { "未知" }
}

private fun signageElementTypeLabel(type: String): String = when (type) {
    "MediaElement" -> "媒体"
    "DocumentElement" -> "文档"
    "LiveStreamElement" -> "直播"
    "AudioElement" -> "音频"
    "ImageElement" -> "图片"
    "VideoElement" -> "视频"
    "TextElement" -> "文本"
    "WebElement" -> "网页"
    else -> type.ifBlank { "元素" }
}

private fun formatPlayMs(ms: Long?): String {
    if (ms == null || ms < 0) return "--:--"
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

@Composable
private fun SignagePage(state: UiState, model: AppModel, ask: (String, String, String, Boolean, () -> Unit) -> Unit) {
    val client = model.client
    val signage = state.snapshot?.deviceInfo?.signage
    val buttons = state.snapshot?.buttons ?: emptyMap()
    fun send(action: String, params: ActionParams) {
        runCatching { client.sendAction(action, params) }
            .onSuccess { client.toast("指令已发送，等待设备状态更新") }
            .onFailure { client.toast(it.message ?: "指令发送失败", true) }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (signage == null) {
            item {
                Panel("信发节目") {
                    Text("设备还没有上报信发状态。", color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "连上正在播信发节目的设备、收到状态快照后，这里会显示节目、页面和每个元素的播放进度，并按大屏回传的可用按钮开放控制。",
                        color = TextMuted, fontSize = 14.sp,
                    )
                    SoftButton("刷新状态", state.status == ConnStatus.Connected && !state.isQuerying, Modifier.fillMaxWidth(), filled = true) { client.requestState() }
                }
            }
        } else {
            item {
                Panel("信发节目") {
                    Text(signage.programName ?: signage.programId ?: "未命名节目", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(signageStatusLabel(signage.programStatus), if (signage.programStatus == "PLAYING") Green else Amber)
                        if (!signage.programType.isNullOrBlank()) Pill(signage.programType, Cyan)
                        if (!signage.playMode.isNullOrBlank()) Pill(signage.playMode, TextMuted)
                    }
                    val pageIndex = signage.pageIndex
                    val pageCount = signage.pageCount
                    Text(
                        if (pageIndex != null && pageCount != null) "当前第 ${pageIndex + 1} 页 / 共 $pageCount 页" else "页码未知",
                        color = TextMain, fontSize = 15.sp,
                    )
                    // 节目级控制：可用性完全按状态帧顶层 buttons 渲染，false 的直接禁用。小屏四键改 2×2，避免裁切。
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        SoftButton("暂停节目", state.canControl && buttons["pauseProgram"] == true, Modifier.weight(1f)) {
                            send("pauseProgram", signageParams(signage))
                        }
                        SoftButton("恢复节目", state.canControl && buttons["resumeProgram"] == true, Modifier.weight(1f)) {
                            send("resumeProgram", signageParams(signage).copy(playMode = signage.playMode))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        SoftButton("重启节目", state.canControl && buttons["restartProgram"] == true, Modifier.weight(1f)) {
                            send("restartProgram", signageParams(signage))
                        }
                        SoftButton("停止节目", state.canControl && buttons["stopProgram"] == true, Modifier.weight(1f), danger = true) {
                            ask("停止当前节目？", "节目播放将被停止，设备会以新的状态快照确认结果。", "停止", true) {
                                send("stopProgram", signageParams(signage))
                            }
                        }
                    }
                    if (buttons["setProgramPage"] == true && pageIndex != null && pageCount != null && pageCount > 1) {
                        // setProgramPage 已于 2026-12-24 在 248 日志实证：payload 只有
                        // programId/updatedAt/pageIndex，用 programPageParams 单独组装。
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            SoftButton("上一页", state.canControl && pageIndex > 0, Modifier.weight(1f)) {
                                send("setProgramPage", programPageParams(signage, pageIndex - 1))
                            }
                            SoftButton("下一页", state.canControl && pageIndex < pageCount - 1, Modifier.weight(1f)) {
                                send("setProgramPage", programPageParams(signage, pageIndex + 1))
                            }
                        }
                    }
                }
            }
            item { SignageVolumePanel(state, model) }
            items(signage.elements, key = { it.elementId }) { element ->
                SignageElementPanel(state, signage, element, ask) { action, params -> send(action, params) }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun SignageVolumePanel(state: UiState, model: AppModel) {
    val info = state.snapshot?.deviceInfo
    Panel("信发音量") {
        SignageVolumeRow("系统音量", info?.systemVolume, state.canControl) { value ->
            runCatching { model.client.sendAction("setSystemVolume", ActionParams(volume = value)) }
                .onSuccess { model.client.toast("系统音量已设为 $value，等待设备确认") }
                .onFailure { model.client.toast(it.message ?: "音量设置失败", true) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        SignageVolumeRow("媒体音量", info?.mediaVolume, state.canControl) { value ->
            runCatching { model.client.sendAction("setMediaVolume", ActionParams(volume = value)) }
                .onSuccess { model.client.toast("媒体音量已设为 $value，等待设备确认") }
                .onFailure { model.client.toast(it.message ?: "音量设置失败", true) }
        }
    }
}

@Composable
private fun SignageVolumeRow(label: String, reported: Int?, enabled: Boolean, onSend: (Int) -> Unit) {
    var draft by remember { mutableStateOf<Float?>(null) }
    val shown = (draft ?: reported?.toFloat() ?: 50f).toInt().coerceIn(0, 100)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextMain, fontWeight = FontWeight.Medium)
        Text("$shown", color = Cyan, fontSize = 32.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
    }
    Slider(
        value = shown.toFloat(),
        onValueChange = { draft = it },
        onValueChangeFinished = {
            val value = (draft ?: shown.toFloat()).toInt().coerceIn(0, 100)
            draft = null
            onSend(value)
        },
        valueRange = 0f..100f,
        steps = 99,
        enabled = enabled,
        colors = SliderDefaults.colors(
            thumbColor = Cyan,
            activeTrackColor = Cyan,
            inactiveTrackColor = Line,
            disabledThumbColor = TextMuted,
            disabledActiveTrackColor = TextMuted,
            disabledInactiveTrackColor = Line,
        ),
    )
}

@Composable
private fun SignageElementPanel(
    state: UiState,
    signage: SignageInfo,
    element: SignageElement,
    ask: (String, String, String, Boolean, () -> Unit) -> Unit,
    send: (String, ActionParams) -> Unit,
) {
    val play = element.playStatus
    val base = signageParams(signage, element)
    // 卡头按 Stitch 稿：一行式 —— 左「类型 · 名称」、右状态胶囊（Panel 的 action 槽）。
    Panel(
        "${signageElementTypeLabel(element.elementType)} · ${element.elementName}",
        action = { Pill(signageStatusLabel(play?.status ?: ""), if (play?.status == "PLAYING") Green else Amber) },
    ) {
        val resource = element.resources.firstOrNull { it.resourceId == play?.resourceId } ?: element.resources.firstOrNull()
        if (resource?.resourceName != null) Pill(resource.resourceName, TextMuted)
        if (element.elementType == "LiveStreamElement") {
            Text("直播流播放中", color = TextMuted, fontSize = 14.sp)
        }
        if (play != null && (play.durationMs != null || play.positionMs != null)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("进度", color = TextMuted, fontSize = 13.sp)
                Text("${formatPlayMs(play.positionMs)} / ${formatPlayMs(play.durationMs)}", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
        val doc = play?.documentPage
        if (doc?.pageNumber != null) {
            Text("文档第 ${doc.pageNumber} 页${doc.pageCount?.let { " / 共 $it 页" } ?: ""}", color = TextMain, fontSize = 15.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SoftButton("播放", state.canControl && element.buttons["playElement"] == true, Modifier.weight(1f), filled = true) {
                send("playElement", base)
            }
            SoftButton("暂停", state.canControl && element.buttons["pauseElement"] == true, Modifier.weight(1f)) {
                send("pauseElement", base)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SoftButton("继续", state.canControl && element.buttons["resumeElement"] == true, Modifier.weight(1f)) {
                send("resumeElement", base)
            }
            SoftButton("停止", state.canControl && element.buttons["stopElement"] == true, Modifier.weight(1f), danger = true) {
                ask("停止这个元素？", "「${element.elementName}」将被停止，设备会以新的状态快照确认结果。", "停止", true) {
                    send("stopElement", base)
                }
            }
        }
        if (element.buttons["seekElement"] == true) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SoftButton("快退 10 秒", state.canControl, Modifier.weight(1f)) {
                    send("seekElement", base.copy(offsetMs = -10_000))
                }
                SoftButton("快进 10 秒", state.canControl, Modifier.weight(1f)) {
                    send("seekElement", base.copy(offsetMs = 10_000))
                }
            }
            val duration = play?.durationMs
            val position = play?.positionMs
            if (duration != null && duration > 0 && position != null) {
                var draft by remember(element.elementId) { mutableStateOf<Float?>(null) }
                val shown = (draft ?: position.toFloat()).coerceIn(0f, duration.toFloat())
                Slider(
                    value = shown,
                    onValueChange = { draft = it },
                    onValueChangeFinished = {
                        val target = (draft ?: shown).toLong().coerceIn(0, duration)
                        draft = null
                        send("seekElement", base.copy(positionMs = target))
                    },
                    valueRange = 0f..duration.toFloat(),
                    enabled = state.canControl,
                    colors = SliderDefaults.colors(
                        thumbColor = Cyan,
                        activeTrackColor = Cyan,
                        inactiveTrackColor = Line,
                        disabledThumbColor = TextMuted,
                        disabledActiveTrackColor = TextMuted,
                        disabledInactiveTrackColor = Line,
                    ),
                )
            }
        }
        // setDocumentPage 同 setProgramPage：buttons 已声明支持，payload 按文档当前页的
        // previous/next 页码组装，属待真机回帧确认的一项（见仓库 README）。
        if (element.buttons["setDocumentPage"] == true && doc?.pageNumber != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SoftButton("文档上一页", state.canControl && doc.previousPageNumber != null, Modifier.weight(1f)) {
                    send("setDocumentPage", base.copy(pageNumber = doc.previousPageNumber))
                }
                SoftButton("文档下一页", state.canControl && doc.nextPageNumber != null, Modifier.weight(1f)) {
                    send("setDocumentPage", base.copy(pageNumber = doc.nextPageNumber))
                }
            }
        }
    }
}

@Composable
private fun VolumePanel(state: UiState, model: AppModel) {
    val client = model.client
    val info = state.snapshot?.deviceInfo
    val reported = info?.systemVolume
    var draft by remember { mutableStateOf<Float?>(null) }
    val shown = (draft ?: reported?.toFloat() ?: 50f).toInt().coerceIn(0, 100)
    fun send(value: Int) {
        runCatching { client.sendAction("setSystemVolume", ActionParams(volume = value.coerceIn(0, 100))) }
            .onSuccess { client.toast("音量已设为 ${value.coerceIn(0, 100)}，等待设备确认") }
            .onFailure { client.toast(it.message ?: "音量设置失败", true) }
    }
    Panel("设备音量") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("系统音量", color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "设备回传 系统 ${reported?.let { "$it" } ?: "未知"} · 媒体 ${info?.mediaVolume?.let { "$it" } ?: "未知"}",
                    color = TextMuted, fontSize = 13.sp,
                )
            }
            Text("$shown", color = Cyan, fontSize = 32.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
        }
        Slider(
            value = shown.toFloat(),
            onValueChange = { draft = it },
            onValueChangeFinished = {
                val value = (draft ?: shown.toFloat()).toInt().coerceIn(0, 100)
                draft = null
                send(value)
            },
            valueRange = 0f..100f,
            steps = 99,
            enabled = state.canControl,
            colors = SliderDefaults.colors(
                thumbColor = Cyan,
                activeTrackColor = Cyan,
                inactiveTrackColor = Line,
                disabledThumbColor = TextMuted,
                disabledActiveTrackColor = TextMuted,
                disabledInactiveTrackColor = Line,
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SoftButton("静音", state.canControl, Modifier.weight(1f)) { send(0) }
            SoftButton("−10", state.canControl, Modifier.weight(1f)) { send(shown - 10) }
            SoftButton("+10", state.canControl, Modifier.weight(1f)) { send(shown + 10) }
            SoftButton("最大", state.canControl, Modifier.weight(1f)) { send(100) }
        }
        if (!state.canControl) Text("连接设备并收到状态快照后可调节。", color = TextMuted, fontSize = 13.sp)
    }
}

@Composable
private fun DeviceSwitchList(
    history: List<DeviceHistory>,
    currentCode: String,
    activeCode: String,
    status: ConnStatus,
    reveal: Boolean,
    onSwitch: (String) -> Unit,
    onRemove: (DeviceHistory) -> Unit,
) {
    FieldLabel("已扫设备（点一下切换）")
    if (history.isEmpty()) {
        Text("扫过的设备会记在这里，之后点一下就能换过去并连接。", color = TextMuted, fontSize = 13.sp)
        return
    }
    val selected = currentCode.trim()
    val active = activeCode.trim()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        history.forEach { entry ->
            val isActive = active == entry.code && status != ConnStatus.Disconnected
            val isSelected = selected == entry.code
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isActive || isSelected) Cyan.copy(alpha = 0.16f) else CardAlt)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .clickable { onSwitch(entry.code) }
                        .padding(vertical = 4.dp),
                ) {
                    Text(
                        entry.name.ifBlank { "未命名设备" },
                        color = TextMain,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                    )
                    Text(
                        if (reveal) entry.code else maskDeviceCode(entry.code),
                        color = TextMuted,
                        fontSize = 13.sp,
                    )
                }
                when {
                    isActive && status == ConnStatus.Connected -> Pill("当前", Cyan)
                    isActive -> Pill("连接中", Amber)
                    isSelected -> Pill("已选", Blue)
                    else -> Text(
                        "切换",
                        color = Cyan,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { onSwitch(entry.code) },
                    )
                }
                SoftButton("移除", true, danger = true) { onRemove(entry) }
            }
        }
    }
}

@Composable
private fun StatusStrip(state: UiState, title: String) {
    Column(Modifier.fillMaxWidth().background(InkRaised).windowInsetsPadding(WindowInsets.statusBars)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                title,
                color = TextMain,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Pill(linkLabel(state), linkColor(state))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line.copy(alpha = 0.6f)))
    }
}

@Composable
private fun CompactTabBar(selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().background(InkRaised).windowInsetsPadding(WindowInsets.navigationBars)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line.copy(alpha = 0.6f)))
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEachIndexed { index, item ->
                val on = selected == index
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier
                            .width(44.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) CyanDim else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            item.icon,
                            item.label,
                            modifier = Modifier.size(20.dp),
                            tint = if (on) Cyan else TextMuted,
                        )
                    }
                    Text(
                        item.label,
                        color = if (on) Cyan else TextMuted,
                        fontSize = 11.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun ControlGrid(state: UiState, ask: (String, String, String, Boolean, () -> Unit) -> Unit, send: (String) -> Unit) {
    val buttons = state.snapshot?.buttons
    data class Item(val key: String, val label: String, val danger: Boolean = false, val title: String? = null, val body: String? = null)
    val groups = listOf(
        "任务流程" to listOf(
            Item("pauseTask", "暂停任务"),
            Item("resumeTask", "继续任务"),
            Item("skipCurrentTask", "跳过当前"),
            Item("endTask", "结束流程", true, "结束当前任务流程？", "当前任务及其后续执行将被结束，设备会以新的状态快照确认结果。"),
        ),
        "对话与语音" to listOf(
            Item("startDialogue", "开始对话"),
            Item("interruptDialogue", "打断对话"),
            Item("endDialogue", "结束对话"),
            Item("endRecording", "结束录音"),
        ),
        "机器人" to listOf(
            Item("stopNavigation", "停止导航", true, "停止当前导航？", "导航将停止并清理相关任务，请确认机器人当前可以安全停下。"),
            Item("shutdownRobot", "机器人关机", true, "确认将机器人关机？", "整机关机后需要现场重新启动。请确保机器人处于安全环境，且没有正在进行的必要任务。"),
        ),
    )
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        groups.forEach { (title, items) ->
            Panel(title) {
                items.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { item ->
                            val enabled = state.canControl && buttons?.get(item.key) == true
                            SoftButton(item.label, enabled, Modifier.weight(1f), item.danger) {
                                if (item.title != null) {
                                    ask(item.title, item.body.orEmpty(), item.label, true) { send(item.key) }
                                } else {
                                    send(item.key)
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutePage(state: UiState, model: AppModel, ask: (String, String, String, Boolean, () -> Unit) -> Unit) {
    val client = model.client
    var point by remember { mutableStateOf("") }
    var pointName by remember { mutableStateOf("") }
    var showHidden by remember { mutableStateOf(false) }
    val routes = com.ccsvip.dhcontrol.protocol.buildRoutePoints(state.snapshot, state.canControl)
    val points = state.pointGroup?.points.orEmpty().filter { showHidden || it.isUiVisible }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Panel("讲解路线", action = { SoftButton("刷新", state.status == ConnStatus.Connected) { client.requestState() } }) {
                if (routes.isEmpty()) Text("连接并收到任务快照后，这里显示可跳转的导航点。", color = TextMuted, fontSize = 14.sp)
                routes.forEach { route ->
                    val color = when (route.progress) {
                        com.ccsvip.dhcontrol.protocol.RouteProgress.Completed -> Green
                        com.ccsvip.dhcontrol.protocol.RouteProgress.Active -> Cyan
                        com.ccsvip.dhcontrol.protocol.RouteProgress.Pending -> TextMuted
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CardAlt)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).clip(RoundedCornerShape(99.dp)).background(color))
                        Column(Modifier.weight(1f)) {
                            Text(route.name, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("步骤 ${route.stepId} · ${route.point.ifBlank { "无点位值" }}", color = TextMuted, fontSize = 12.sp)
                        }
                        SoftButton(if (route.canNavigate) "跳转" else colorLabel(route.progress), route.canNavigate, filled = route.canNavigate) {
                            ask("跳转到「${route.name}」？", "将结束当前执行，从主任务 ${route.rootIndex + 1}（步骤 ${route.stepId}）重新派发后续任务。", "确认跳转", false) {
                                runCatching { client.sendAction("jumpToNavigationStep", ActionParams(stepId = route.stepId)) }
                                    .onSuccess { client.toast("指令已发送，等待设备状态更新") }
                                    .onFailure { client.toast(it.message ?: "指令发送失败", true) }
                            }
                        }
                    }
                }
            }
        }
        item {
            Panel("任务模式", action = { SoftButton(if (state.taskModesLoading) "读取中" else "刷新", state.status == ConnStatus.Connected) { client.fetchTaskModes() } }) {
                val modes = state.taskModes
                if (modes == null) Text("连接后自动读取带路、讲解和未分配标题。", color = TextMuted, fontSize = 14.sp)
                listOf("explain" to modes?.explain, "guide" to modes?.guide, "unassigned" to modes?.unassigned).forEach { (key, names) ->
                    if (!names.isNullOrEmpty()) {
                        Text(modeLabel(key), color = TextMuted, fontSize = 13.sp)
                        names.forEach { name ->
                            Text(name, color = if (state.canControl) Cyan else TextMuted, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clickable(enabled = state.canControl) {
                                ask("发起任务流程「$name」？", "将通过文本提问方式向设备发送该任务指令，设备会根据当前状态处理。", "确认", false) {
                                    runCatching { client.sendAction("textQuestion", ActionParams(text = name)) }
                                        .onSuccess { client.toast("指令已发送，等待设备状态更新") }
                                        .onFailure { client.toast(it.message ?: "指令发送失败", true) }
                                }
                            })
                        }
                    }
                }
            }
        }
        item {
            Panel(
                state.pointGroup?.name ?: "直达点位",
                action = { SoftButton(if (state.pointGroupLoading) "读取中" else "刷新", state.status == ConnStatus.Connected) { client.fetchPoints() } },
            ) {
                val robot = state.snapshot?.deviceInfo?.robotConnected == true
                val canGo = state.canControl && robot
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton(if (showHidden) "隐藏不可见" else "显示全部", true) { showHidden = !showHidden }
                }
                DhField("点位值", point) { point = it }
                DhField("点位名称", pointName) { pointName = it }
                SoftButton("导航到填写的点位", canGo && point.isNotBlank() && pointName.isNotBlank(), Modifier.fillMaxWidth(), filled = true) {
                    val p = point.trim()
                    val n = pointName.trim()
                    ask("导航到「$n」？", "将使用点位值 $p 发起独立导航，不改变当前任务树中的步骤索引。", "开始导航", false) {
                        runCatching { client.sendAction("navigateToPoint", ActionParams(point = p, pointName = n)) }
                            .onSuccess { client.toast("指令已发送，等待设备状态更新") }
                            .onFailure { client.toast(it.message ?: "指令发送失败", true) }
                    }
                }
                points.forEach { item ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(item.command + (if (item.isChargingPile) " · 充电桩" else "") + (if (!item.isUiVisible) " · 界面隐藏" else ""), color = TextMuted, fontSize = 13.sp)
                        }
                        SoftButton("前往", canGo && item.command.isNotBlank() && item.name.isNotBlank(), filled = true) {
                            ask("导航到「${item.name}」？", "将使用点位值 ${item.command} 发起独立导航，不改变当前任务树中的步骤索引。", "开始导航", false) {
                                runCatching { client.sendAction("navigateToPoint", ActionParams(point = item.command, pointName = item.name)) }
                                    .onSuccess { client.toast("指令已发送，等待设备状态更新") }
                                    .onFailure { client.toast(it.message ?: "指令发送失败", true) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TalkPage(
    state: UiState,
    model: AppModel,
    ask: (String, String, String, Boolean, () -> Unit) -> Unit,
    mic: (AsrTarget) -> Unit,
) {
    val client = model.client
    var broadcast by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var chat by remember { mutableStateOf("") }
    LaunchedEffect(state.asrNote?.id) {
        val note = state.asrNote ?: return@LaunchedEffect
        if (!note.text.isNullOrBlank() && note.error != null) {
            if (note.target == AsrTarget.Broadcast) broadcast = note.text else question = note.text
        }
        if (note.error == null && !note.text.isNullOrBlank()) {
            if (note.target == AsrTarget.Broadcast) broadcast = "" else question = ""
        }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Panel("播报原文") {
                Text("设备收到 playText 后自行合成并播报，不经过问答。", color = TextMuted, fontSize = 13.sp)
                DhField("播报内容", broadcast) { broadcast = it }
                if (state.asrTarget == AsrTarget.Broadcast && state.asrText.isNotEmpty()) Text(state.asrText, color = Amber, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SoftButton("发送", state.canControl && broadcast.isNotBlank(), Modifier.weight(1f), filled = true) {
                        runCatching { client.sendAction("playText", ActionParams(text = broadcast)) }
                            .onSuccess { broadcast = ""; client.toast("指令已发送，等待设备状态更新") }
                            .onFailure { client.toast(it.message ?: "指令发送失败", true) }
                    }
                    SoftButton(micLabel(state, AsrTarget.Broadcast), state.status == ConnStatus.Connected, Modifier.weight(1f)) { mic(AsrTarget.Broadcast) }
                    if (state.asrTarget == AsrTarget.Broadcast) SoftButton("说完了", true, Modifier.weight(1f), filled = true) { client.stopAsr() }
                }
                HistoryRow(state.broadcastHistory, state.canControl) { text ->
                    runCatching { client.sendAction("playText", ActionParams(text = text)) }
                        .onFailure { client.toast(it.message ?: "指令发送失败", true) }
                }
            }
        }
        item {
            Panel("文本提问") {
                DhField("问题", question) { question = it }
                if (state.asrTarget == AsrTarget.Question && state.asrText.isNotEmpty()) Text(state.asrText, color = Amber, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SoftButton("提问", state.canControl && question.isNotBlank(), Modifier.weight(1f), filled = true) {
                        runCatching { client.sendAction("textQuestion", ActionParams(text = question)) }
                            .onSuccess { question = ""; client.toast("指令已发送，等待设备状态更新") }
                            .onFailure { client.toast(it.message ?: "指令发送失败", true) }
                    }
                    SoftButton(micLabel(state, AsrTarget.Question), state.status == ConnStatus.Connected, Modifier.weight(1f)) { mic(AsrTarget.Question) }
                }
                if (state.asrTarget == AsrTarget.Question) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        SoftButton("说完了", true, Modifier.weight(1f), filled = true) { client.stopAsr() }
                        SoftButton("取消", true, Modifier.weight(1f), danger = true) { client.cancelAsr() }
                    }
                }
                state.runtimeDevice?.suggestedQuestions?.forEach { text ->
                    Text(text, color = if (state.canControl) Cyan else TextMuted, fontSize = 15.sp, modifier = Modifier.clickable(enabled = state.canControl) {
                        runCatching { client.sendAction("textQuestion", ActionParams(text = text)) }
                            .onSuccess { client.toast("指令已发送，等待设备状态更新") }
                            .onFailure { client.toast(it.message ?: "指令发送失败", true) }
                    })
                }
            }
        }
        item {
            Panel("问答测试", action = { SoftButton("新会话", true) { client.resetChat() } }) {
                Text("POST /api/v1/device/voice-chat/ ，会写入该设备的对话记录。", color = TextMuted, fontSize = 13.sp)
                DhField("测试问题", chat) { chat = it }
                SoftButton(if (state.chatSending) "等待回答" else "发送", !state.chatSending && chat.isNotBlank(), Modifier.fillMaxWidth(), filled = true) {
                    val text = chat
                    chat = ""
                    runCatching { client.sendChat(text) }.onFailure { chat = text; client.toast(it.message ?: "问答失败", true) }
                }
                state.chatTurns.asReversed().forEach { turn ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardAlt).padding(14.dp)) {
                        Text(turn.question, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        when {
                            turn.pending -> Text("正在生成回答…", color = Amber, fontSize = 14.sp)
                            turn.error != null -> Text(turn.error, color = Coral, fontSize = 14.sp)
                            else -> {
                                Text(turn.result?.answerText?.ifBlank { "（没有文本回答）" } ?: "", color = TextMuted, fontSize = 15.sp)
                                turn.result?.followUpSuggestedQuestions?.forEach { follow ->
                                    Text(follow, color = Cyan, fontSize = 15.sp, modifier = Modifier.clickable { client.sendChat(follow) })
                                }
                                val audio = turn.result?.audioBase64
                                if (!audio.isNullOrEmpty()) {
                                    SoftButton("播放回答", true, filled = true) { client.playChatAudio(audio, turn.result.audioContentType) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DevicePage(state: UiState, model: AppModel) {
    val client = model.client
    val context = LocalContext.current
    var kind by remember { mutableStateOf("images") }
    var onlineText by remember(state.presenceAlert.onlineText) { mutableStateOf(state.presenceAlert.onlineText) }
    var offlineText by remember(state.presenceAlert.offlineText) { mutableStateOf(state.presenceAlert.offlineText) }
    val device = state.runtimeDevice
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Panel("运行信息") {
                if (device == null) Text("连接后从运行时配置读取。", color = TextMuted, fontSize = 14.sp)
                else {
                    Info("名称", device.name.ifBlank { "—" })
                    Info("位置", listOf(device.location, device.groupName).filter { it.isNotBlank() }.joinToString(" / ").ifBlank { "—" })
                    Info("单位", device.tenantName.ifBlank { "—" })
                    Info("应用", device.applicationName.ifBlank { "—" })
                    Info("授权", (device.authorizationTypeLabel.ifBlank { device.authorizationType }).ifBlank { "未知" } + if (device.expiresAt.isBlank()) "" else " · 到期 ${device.expiresAt}")
                    Info("智能体", listOf(device.agentName, device.llmModelName).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "—" })
                    Info("唤醒词", device.wakeWords.joinToString("、").ifBlank { "—" })
                    Info("软件", device.softwareVersion.ifBlank { "—" })
                    Info("系统", device.systemVersion.ifBlank { "—" })
                    Info("心跳", device.lastHeartbeat.ifBlank { "—" })
                    if (device.openingMessage.isNotBlank()) Text(device.openingMessage, color = TextMuted, fontSize = 14.sp)
                }
            }
        }
        item {
            Panel("语音识别", action = { SoftButton(if (state.asrLoading) "读取中" else "刷新", state.status == ConnStatus.Connected) { client.fetchAsrStatus() } }) {
                val asr = state.asrStatus
                if (state.asrError != null) Text(state.asrError, color = Coral, fontSize = 14.sp)
                if (asr == null) Text("尚未读取。", color = TextMuted, fontSize = 14.sp)
                else {
                    Info("已配置", if (asr.configured) "是" else "否")
                    Info("启用", if (asr.isActive) "是" else "否")
                    Info("模型", asr.model.ifBlank { "—" })
                    Info("协议", asr.protocol.ifBlank { "—" })
                    Info("VAD", "${asr.vadThreshold ?: "—"} / ${asr.vadSilenceDurationMs ?: "—"} ms")
                }
            }
        }
        item {
            Panel("音色", action = { SoftButton(if (state.voiceLoading) "读取中" else "刷新", state.status == ConnStatus.Connected) { client.fetchVoices() } }) {
                val current = state.currentVoice
                Text(current?.displayName ?: "尚未知道当前音色", color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (current != null) {
                    SoftButton(if (state.voicePreviewing) "试听中" else "试听当前", !state.voicePreviewing, Modifier.fillMaxWidth()) {
                        runCatching { client.previewVoice(current) }.onFailure { client.toast(it.message ?: "试听失败", true) }
                    }
                }
                state.voices.forEach { voice ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(voice.displayName.ifBlank { voice.voiceCode }, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(listOf(com.ccsvip.dhcontrol.protocol.genderLabel(voice.gender), voice.voiceCode).filter { it.isNotBlank() }.joinToString(" · "), color = TextMuted, fontSize = 13.sp)
                        }
                        SoftButton("试听", !state.voicePreviewing) {
                            runCatching { client.previewVoice(voice) }.onFailure { client.toast(it.message ?: "试听失败", true) }
                        }
                        SoftButton(if (state.voiceBinding && state.currentVoice?.id == voice.id) "绑定中" else "使用", state.status == ConnStatus.Connected && !state.voiceBinding, filled = true) {
                            runCatching { client.bindVoice(voice) }.onFailure { client.toast(it.message ?: "绑定失败", true) }
                        }
                    }
                }
            }
        }
        item {
            Panel("资源", action = { SoftButton(if (state.resourcesLoading) "读取中" else "刷新", state.status == ConnStatus.Connected && !state.resourcesLoading) { client.fetchResources() } }) {
                com.ccsvip.dhcontrol.protocol.RESOURCE_KINDS.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (key, label) ->
                            SoftButton(label, true, Modifier.weight(1f), selected = kind == key) { kind = key }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                val list = state.resources?.of(kind).orEmpty()
                if (list.isEmpty()) Text("这个分类还没有资源。", color = TextMuted, fontSize = 14.sp)
                list.forEach { item ->
                    Column(Modifier.fillMaxWidth().clickable(enabled = item.url.isNotBlank()) {
                        val uri = Uri.parse(item.url)
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    }) {
                        Text(item.name, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        if (item.extra.isNotBlank()) Text(item.extra, color = TextMuted, fontSize = 13.sp)
                    }
                }
            }
        }
        item {
            Panel("上下线提醒") {
                Text("文本里的 {name} 会换成设备名称。播报走 TTS 接口，只在这台手机上播放。", color = TextMuted, fontSize = 13.sp)
                DhField("上线", onlineText) { onlineText = it }
                DhField("离线", offlineText) { offlineText = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SoftButton(if (state.presenceAlert.enabled) "提醒已开" else "提醒已关", true, Modifier.weight(1f), filled = state.presenceAlert.enabled) {
                        client.setPresence(state.presenceAlert.copy(enabled = !state.presenceAlert.enabled, onlineText = onlineText, offlineText = offlineText))
                    }
                    SoftButton("保存文案", true, Modifier.weight(1f), filled = true) {
                        client.setPresence(state.presenceAlert.copy(onlineText = onlineText.ifBlank { "{name}已上线" }, offlineText = offlineText.ifBlank { "{name}已离线，请及时检查" }))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SoftButton("试听上线", true, Modifier.weight(1f)) { client.testPresence(true, onlineText) }
                    SoftButton("停止", state.presenceSpeaking || state.voicePreviewing, Modifier.weight(1f), danger = true) { client.stopSpeaking() }
                }
                state.presenceEvent?.let { event ->
                    Text((if (event.online) "上线  " else "离线  ") + event.text, color = if (event.online) Green else Coral, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun LogPage(state: UiState, model: AppModel) {
    var filter by remember { mutableStateOf("all") }
    var expandedIds by remember { mutableStateOf(setOf<String>()) }
    val logs = state.logs.filter { filter == "all" || it.direction.name.lowercase() == filter }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("all" to "全部", "incoming" to "接收", "outgoing" to "发送", "system" to "系统").forEach { (key, label) ->
                    SoftButton(label, true, Modifier.weight(1f), selected = filter == key) { filter = key }
                }
            }
            Spacer(Modifier.height(8.dp))
            SoftButton("清空", state.logs.isNotEmpty(), Modifier.fillMaxWidth(), danger = true) { model.client.clearLogs() }
        }
        items(logs, key = { it.id }) { entry ->
            val color = when (entry.direction) {
                LogDir.Incoming -> Green
                LogDir.Outgoing -> Blue
                LogDir.System -> TextMuted
            }
            val expanded = entry.id in expandedIds
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Card)
                    .clickable {
                        expandedIds = if (expanded) expandedIds - entry.id else expandedIds + entry.id
                    },
            ) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(color))
                Column(Modifier.weight(1f).padding(14.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(entry.type, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            entry.timestamp.substringAfter("T").take(8),
                            color = TextMuted,
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum", fontFamily = FontFamily.Monospace),
                        )
                    }
                    Text(if (expanded) "收起原文" else "点按查看原文", color = TextMuted, fontSize = 12.sp)
                    if (expanded) {
                        Text(
                            entry.raw,
                            color = TextMuted,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Ink).padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DhField(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label, fontSize = 14.sp) },
        textStyle = TextStyle(fontSize = 16.sp, color = TextMain),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextMain,
            unfocusedTextColor = TextMain,
            focusedBorderColor = Cyan,
            unfocusedBorderColor = Line.copy(alpha = 0.45f),
            focusedLabelColor = Cyan,
            unfocusedLabelColor = TextMuted,
            cursorColor = Cyan,
            focusedContainerColor = CardAlt,
            unfocusedContainerColor = CardAlt.copy(alpha = 0.7f),
        ),
    )
}

@Composable
private fun CopyCode(code: String) {
    val context = LocalContext.current
    SoftButton("复制", code.isNotBlank()) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("device", code))
    }
}

@Composable
private fun HistoryRow(items: List<String>, enabled: Boolean, onSend: (String) -> Unit) {
    items.take(5).forEach { text ->
        Text(
            text,
            color = if (enabled) Cyan else TextMuted,
            fontSize = 14.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(if (enabled) CyanDim else CardAlt)
                .clickable(enabled = enabled) { onSend(text) }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun Info(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = TextMuted, fontSize = 14.sp)
        Text(
            value,
            color = TextMain,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            maxLines = 2,
            modifier = Modifier.weight(1f).padding(start = 12.dp),
        )
    }
}

private fun linkLabel(state: UiState): String = when (state.status) {
    ConnStatus.Disconnected -> "未连接"
    ConnStatus.Connecting -> "正在连接"
    ConnStatus.Reconnecting -> "等待重连"
    ConnStatus.Connected -> when (state.deviceOnline) {
        true -> "设备在线"
        false -> "设备离线"
        null -> "服务已连接"
    }
}

private fun linkColor(state: UiState) = when {
    state.status != ConnStatus.Connected -> Amber
    state.deviceOnline == true -> Green
    state.deviceOnline == false -> Coral
    else -> Amber
}

private fun chargeText(charging: Boolean?) = when (charging) {
    true -> "充电中"
    false -> "未充电"
    null -> "充电未知"
}

private fun colorLabel(progress: com.ccsvip.dhcontrol.protocol.RouteProgress) = when (progress) {
    com.ccsvip.dhcontrol.protocol.RouteProgress.Completed -> "已过"
    com.ccsvip.dhcontrol.protocol.RouteProgress.Active -> "当前"
    com.ccsvip.dhcontrol.protocol.RouteProgress.Pending -> "未到"
}

private fun modeLabel(key: String) = when (key) {
    "explain" -> "讲解"
    "guide" -> "带路"
    else -> "未分配"
}

private fun micLabel(state: UiState, target: AsrTarget): String {
    if (state.asrTarget != target) return "语音"
    return when (state.asrPhase) {
        com.ccsvip.dhcontrol.client.AsrPhase.Starting -> "准备中"
        com.ccsvip.dhcontrol.client.AsrPhase.Recording -> "录音中"
        com.ccsvip.dhcontrol.client.AsrPhase.Finishing -> "识别中"
        com.ccsvip.dhcontrol.client.AsrPhase.Idle -> "语音"
    }
}
