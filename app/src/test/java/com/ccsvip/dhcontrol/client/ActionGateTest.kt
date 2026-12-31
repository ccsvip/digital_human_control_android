package com.ccsvip.dhcontrol.client

import androidx.test.core.app.ApplicationProvider
import com.ccsvip.dhcontrol.protocol.ActionParams
import com.ccsvip.dhcontrol.protocol.BUTTON_KEYS
import com.ccsvip.dhcontrol.protocol.ConnectionConfig
import com.ccsvip.dhcontrol.protocol.DeviceInfo
import com.ccsvip.dhcontrol.protocol.ELEMENT_BUTTON_KEYS
import com.ccsvip.dhcontrol.protocol.FlowSnapshot
import com.ccsvip.dhcontrol.protocol.PROGRAM_BUTTON_KEYS
import com.ccsvip.dhcontrol.protocol.SignageElement
import com.ccsvip.dhcontrol.protocol.SignageInfo
import com.ccsvip.dhcontrol.protocol.SignageResource
import com.ccsvip.dhcontrol.protocol.TaskState
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 核对 Client.sendAction：快照未允许或参数不成立时，控制帧不得离开进程。
 * 覆盖的就是 Client.kt 里那个方法，不另写一份判断。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ActionGateTest {
    private val sent = mutableListOf<String>()
    private lateinit var client: Client

    @Before
    fun setUp() {
        sent.clear()
        client = Client(ApplicationProvider.getApplicationContext())
        client.openToward("dev-1")
    }

    @After
    fun tearDown() {
        client.shutdown()
    }

    @Test
    fun disallowedControlDoesNotSend() {
        val failures = mutableListOf<String>()
        for (action in BUTTON_KEYS + PROGRAM_BUTTON_KEYS) {
            failures += expectReject("$action absent", action, ActionParams(), snap(emptyMap()), true)
            failures += expectReject("$action false", action, ActionParams(), snap(mapOf(action to false)), true)
            failures += expectReject("$action screen offline", action, ActionParams(), snap(mapOf(action to true)), false)
        }
        failures += expectReject("pauseTask snapshot missing", "pauseTask", ActionParams(), null, true)
        failures += expectReject("pauseTask screen unknown", "pauseTask", ActionParams(), snap(mapOf("pauseTask" to true)), null)
        failures += expectReject("pauseElement no signage", "pauseElement", ActionParams(elementId = "e1"), snap(emptyMap()), true)
        failures += expectReject(
            "pauseElement wrong id",
            "pauseElement",
            ActionParams(elementId = "missing"),
            snap(emptyMap(), signage(mapOf("pauseElement" to true))),
            true,
        )
        for (action in ELEMENT_BUTTON_KEYS) {
            failures += expectReject(
                "$action false",
                action,
                ActionParams(elementId = "e1"),
                snap(emptyMap(), signage(mapOf(action to false))),
                true,
            )
        }
        failures += expectReject(
            "seekElement missing target",
            "seekElement",
            ActionParams(elementId = "e1"),
            snap(emptyMap(), signage(mapOf("seekElement" to true))),
            true,
        )
        failures += expectReject("volume above", "setSystemVolume", ActionParams(volume = 101), snap(emptyMap()), true)
        failures += expectReject("volume below", "setMediaVolume", ActionParams(volume = -1), snap(emptyMap()), true)
        failures += expectReject("volume missing", "setSystemVolume", ActionParams(), snap(emptyMap()), true)
        failures += expectReject("empty question", "textQuestion", ActionParams(text = "  "), snap(emptyMap()), true)
        failures += expectReject("empty broadcast", "playText", ActionParams(text = ""), snap(emptyMap()), true)
        failures += expectReject("jump without route", "jumpToNavigationStep", ActionParams(stepId = 1), snap(emptyMap()), true)
        failures += expectReject(
            "navigate without robot",
            "navigateToPoint",
            ActionParams(point = "p", pointName = "大厅"),
            snap(emptyMap(), robot = false),
            true,
        )
        client.closed()
        failures += expectReject("socket closed", "getState", ActionParams(), snap(emptyMap()), true)
        assertEquals(failures.filterNotNull().joinToString("\n"), emptyList<String>(), failures.filterNotNull())
    }

    @Test
    fun allowedControlSendsOneFrame() {
        val failures = mutableListOf<String>()
        for (action in BUTTON_KEYS + PROGRAM_BUTTON_KEYS) {
            failures += expectSend(action, action, ActionParams(), snap(mapOf(action to true)), true)
        }
        for (action in ELEMENT_BUTTON_KEYS) {
            val params = if (action == "seekElement") {
                ActionParams(elementId = "e1", offsetMs = -10_000)
            } else {
                ActionParams(elementId = "e1", pageNumber = 2)
            }
            failures += expectSend(action, action, params, snap(emptyMap(), signage(mapOf(action to true))), true)
        }
        failures += expectSend(
            "seek by position",
            "seekElement",
            ActionParams(elementId = "e1", positionMs = 500),
            snap(emptyMap(), signage(mapOf("seekElement" to true))),
            true,
        )
        failures += expectSend("volume zero", "setSystemVolume", ActionParams(volume = 0), snap(emptyMap()), true)
        failures += expectSend("volume full", "setMediaVolume", ActionParams(volume = 100), snap(emptyMap()), true)
        failures += expectSend("question", "textQuestion", ActionParams(text = " 你好 "), snap(emptyMap()), true)
        failures += expectSend("broadcast", "playText", ActionParams(text = "你好"), snap(emptyMap()), true)
        failures += expectSend(
            "navigate",
            "navigateToPoint",
            ActionParams(point = "p", pointName = "大厅"),
            snap(emptyMap(), robot = true),
            true,
        )
        failures += expectSend("getState without snapshot", "getState", ActionParams(), null, null)
        assertEquals(failures.filterNotNull().joinToString("\n"), emptyList<String>(), failures.filterNotNull())
    }

    private fun expectReject(
        label: String,
        action: String,
        params: ActionParams,
        snapshot: FlowSnapshot?,
        screenOnline: Boolean?,
    ): String? {
        sent.clear()
        client.show(snapshot, screenOnline)
        return try {
            client.sendAction(action, params)
            "$label: sendAction returned instead of rejecting"
        } catch (_: IllegalArgumentException) {
            if (sent.isNotEmpty()) "$label: rejected but WebSocket.send was called: ${sent.single()}" else null
        } catch (error: Exception) {
            "$label: ${error::class.simpleName}: ${error.message}"
        }
    }

    private fun expectSend(
        label: String,
        action: String,
        params: ActionParams,
        snapshot: FlowSnapshot?,
        screenOnline: Boolean?,
    ): String? {
        sent.clear()
        client.show(snapshot, screenOnline)
        return try {
            client.sendAction(action, params)
            if (sent.size != 1) return "$label: expected one frame, saw ${sent.size}"
            val payload = JSONObject(sent.single()).getJSONObject("payload")
            if (payload.getString("action") != action) return "$label: payload action was ${payload.getString("action")}"
            if (action == "textQuestion" || action == "playText") {
                if (payload.getString("text") != params.text?.trim()) return "$label: text was not trimmed"
            }
            null
        } catch (error: Exception) {
            "$label: ${error::class.simpleName}: ${error.message}"
        }
    }

    private fun Client.openToward(code: String) {
        setField("socket", RecordingSocket(sent))
        setField("socketOpen", true)
        setField("activeDeviceCode", code)
    }

    private fun Client.closed() {
        setField("socket", null)
        setField("socketOpen", false)
    }

    private fun Client.show(snapshot: FlowSnapshot?, screenOnline: Boolean?) {
        @Suppress("UNCHECKED_CAST")
        val flow = getField("_state") as MutableStateFlow<UiState>
        flow.value = flow.value.copy(
            config = ConnectionConfig("10.0.0.8", "8880", "dev-1"),
            status = ConnStatus.Connected,
            snapshot = snapshot,
            screenOnline = screenOnline,
        )
    }

    private fun snap(
        buttons: Map<String, Boolean>,
        signage: SignageInfo? = null,
        robot: Boolean = true,
    ) = FlowSnapshot(
        deviceCode = "dev-1",
        deviceInfo = DeviceInfo(
            deviceName = "大厅",
            robotConnected = robot,
            robotIp = null,
            robotBatteryPercent = 80,
            robotCharging = false,
            robotNormal = true,
            robotErrorMessage = "",
            signage = signage,
        ),
        command = null,
        taskState = TaskState(-1, "IDLE", -1, null),
        buttons = buttons,
    )

    private fun signage(buttons: Map<String, Boolean>) = SignageInfo(
        programStatus = "PLAYING",
        programId = "p1",
        programName = "节目",
        programType = "normal",
        updatedAt = 1L,
        pageId = "page-1",
        pageIndex = 0,
        pageCount = 1,
        playMode = "loop",
        elements = listOf(
            SignageElement(
                elementId = "e1",
                elementType = "MediaElement",
                elementName = "视频",
                playMode = "once",
                resources = listOf(SignageResource("r1", "video", "片")),
                playStatus = null,
                buttons = buttons,
            ),
        ),
    )
}

private class RecordingSocket(private val sent: MutableList<String>) : WebSocket {
    override fun request(): Request = Request.Builder().url("ws://10.0.0.8:8880/ws/realtime/").build()
    override fun queueSize(): Long = 0
    override fun send(text: String): Boolean {
        sent += text
        return true
    }
    override fun send(bytes: ByteString): Boolean = false
    override fun close(code: Int, reason: String?): Boolean = true
    override fun cancel() = Unit
}

private fun Any.setField(name: String, value: Any?) {
    val field = javaClass.getDeclaredField(name)
    field.isAccessible = true
    field.set(this, value)
}

private fun Any.getField(name: String): Any? {
    val field = javaClass.getDeclaredField(name)
    field.isAccessible = true
    return field.get(this)
}

private operator fun MutableList<String>.plusAssign(failure: String?) {
    if (failure != null) add(failure)
}
