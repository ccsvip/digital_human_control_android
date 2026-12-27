package com.ccsvip.dhcontrol.protocol

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    @Test
    fun defaultsDoNotEmbedFieldCredentials() {
        assertEquals("", Defaults.SERVER)
        assertEquals("", Defaults.DEVICE_CODE)
        assertEquals("", ConnectionConfig().server)
        assertEquals("", ConnectionConfig().deviceCode)
    }

    @Test
    fun parseFlowSnapshotKeepsControlWhenOptionalFieldsMissing() {
        val message = JSONObject(
            """
            {
              "type": "device.task_flow.state",
              "payload": {
                "deviceCode": "dev-1",
                "deviceInfo": {},
                "command": null,
                "taskState": {},
                "buttons": { "pauseTask": true }
              }
            }
            """.trimIndent(),
        )
        val snapshot = parseFlowSnapshot(message)
        assertEquals("dev-1", snapshot.deviceCode)
        assertEquals("", snapshot.deviceInfo.deviceName)
        assertFalse(snapshot.deviceInfo.robotConnected)
        assertTrue(snapshot.deviceInfo.robotNormal)
        assertEquals("", snapshot.deviceInfo.robotErrorMessage)
        assertEquals(-1, snapshot.taskState.taskIndex)
        assertEquals("IDLE", snapshot.taskState.status)
        assertEquals(true, snapshot.buttons["pauseTask"])
        assertNull(snapshot.buttons["resumeTask"])
    }

    @Test
    fun parseFlowSnapshotAcceptsFullFrame() {
        val message = JSONObject(
            """
            {
              "type": "device.task_flow.state",
              "payload": {
                "deviceCode": "dev-1",
                "deviceInfo": {
                  "deviceName": "大厅",
                  "robotConnected": true,
                  "robotNormal": true,
                  "robotErrorMessage": "",
                  "robotBatteryPercent": 80
                },
                "command": {
                  "name": "迎宾",
                  "tasks": [{ "type": "text", "content": { "text": "你好" } }]
                },
                "taskState": {
                  "taskIndex": 0,
                  "status": "IN_PROGRESS",
                  "innerTaskIndex": -1,
                  "innerTaskStatus": null
                },
                "buttons": {
                  "pauseTask": true,
                  "resumeTask": false,
                  "endTask": true,
                  "skipCurrentTask": false,
                  "startDialogue": false,
                  "endDialogue": false,
                  "interruptDialogue": false,
                  "stopNavigation": false,
                  "shutdownRobot": true,
                  "endRecording": false
                }
              }
            }
            """.trimIndent(),
        )
        val snapshot = parseFlowSnapshot(message)
        assertEquals("大厅", snapshot.deviceInfo.deviceName)
        assertTrue(snapshot.deviceInfo.robotConnected)
        assertEquals(0, snapshot.taskState.taskIndex)
        assertEquals("迎宾", snapshot.command?.name)
        assertEquals(true, snapshot.buttons["pauseTask"])
        assertEquals(false, snapshot.buttons["resumeTask"])
    }

    @Test
    fun parseFlowSnapshotClampsOutOfRangeTaskIndex() {
        val message = JSONObject(
            """
            {
              "type": "device.task_flow.state",
              "payload": {
                "deviceInfo": { "deviceName": "x" },
                "command": { "name": "a", "tasks": [{ "type": "text" }] },
                "taskState": { "taskIndex": 9, "status": "IN_PROGRESS" }
              }
            }
            """.trimIndent(),
        )
        val snapshot = parseFlowSnapshot(message)
        assertEquals(-1, snapshot.taskState.taskIndex)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parseFlowSnapshotRejectsWrongType() {
        parseFlowSnapshot(JSONObject("""{"type":"device.point_group","payload":{}}"""))
    }

    @Test
    fun parseDevicePresenceUsesExactTypeAndStatus() {
        val online = JSONObject(
            """{"type":"device.online","payload":{"deviceCode":"abc","status":"online"}}""",
        )
        assertEquals(true, parseDevicePresence(online, "abc"))

        val notConnected = JSONObject(
            """{"type":"devices.events","payload":{"deviceCode":"abc","status":"not_connected"}}""",
        )
        assertEquals(false, parseDevicePresence(notConnected, "abc"))

        val devicesList = JSONObject(
            """{"type":"devices.list","payload":{"deviceCode":"abc","status":"online"}}""",
        )
        assertNull(parseDevicePresence(devicesList, "abc"))

        val containsTrap = JSONObject(
            """{"type":"device.offline","payload":{"deviceCode":"abc","status":"not_connected"}}""",
        )
        assertEquals(false, parseDevicePresence(containsTrap, "abc"))
    }

    @Test
    fun signageParamsOmitsPlayModeExceptResume() {
        val info = SignageInfo(
            programStatus = "PLAYING",
            programId = "p1",
            programName = "节目",
            programType = "normal",
            updatedAt = 1L,
            pageId = "page-1",
            pageIndex = 0,
            pageCount = 2,
            playMode = "loop",
            elements = emptyList(),
        )
        val program = signageParams(info)
        assertEquals("p1", program.programId)
        assertEquals("page-1", program.pageId)
        assertNull(program.playMode)

        val resume = signageParams(info).copy(playMode = info.playMode)
        assertEquals("loop", resume.playMode)

        val element = SignageElement(
            elementId = "e1",
            elementType = "MediaElement",
            elementName = "视频",
            playMode = "once",
            resources = listOf(SignageResource("r1", "video", "片")),
            playStatus = SignagePlayStatus("PLAYING", "r1", 0, 1000, null),
            buttons = emptyMap(),
        )
        val el = signageParams(info, element)
        assertEquals("e1", el.elementId)
        assertEquals("r1", el.resourceId)
        assertNull(el.playMode)
    }

    @Test
    fun programPageParamsMatchesCapturedShape() {
        val info = SignageInfo(
            programStatus = "PLAYING",
            programId = "p1",
            programName = null,
            programType = null,
            updatedAt = 99L,
            pageId = "should-not-appear",
            pageIndex = 1,
            pageCount = 3,
            playMode = "loop",
            elements = emptyList(),
        )
        val params = programPageParams(info, 2)
        val json = createDeviceAction("dev", "setProgramPage", params).getJSONObject("payload")
        assertEquals("p1", json.getString("programId"))
        assertEquals(99L, json.getLong("updatedAt"))
        assertEquals(2, json.getInt("pageIndex"))
        assertFalse(json.has("pageId"))
        assertFalse(json.has("playMode"))
    }

    @Test
    fun createDeviceActionPutsPlayModeOnlyWhenPresent() {
        val without = createDeviceAction("dev", "pauseProgram", signageParams(sampleSignage())).getJSONObject("payload")
        assertFalse(without.has("playMode"))
        val with = createDeviceAction(
            "dev",
            "resumeProgram",
            signageParams(sampleSignage()).copy(playMode = "loop"),
        ).getJSONObject("payload")
        assertEquals("loop", with.getString("playMode"))
    }

    @Test
    fun setDocumentPageUsesPageNumber() {
        val json = createDeviceAction("dev", "setDocumentPage", ActionParams(pageNumber = 3)).getJSONObject("payload")
        assertEquals(3, json.getInt("pageNumber"))
        assertEquals("setDocumentPage", json.getString("action"))
    }

    private fun sampleSignage() = SignageInfo(
        programStatus = "PLAYING",
        programId = "p1",
        programName = "节目",
        programType = null,
        updatedAt = 1L,
        pageId = "page-1",
        pageIndex = 0,
        pageCount = 1,
        playMode = "loop",
        elements = emptyList(),
    )
}
