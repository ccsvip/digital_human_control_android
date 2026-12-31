package com.ccsvip.dhcontrol.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.ccsvip.dhcontrol.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ConnectFormTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun doctorHomeIsDisconnectedConsole() {
        rule.onAllNodesWithText("总览").assertCountEquals(2)
        rule.onAllNodesWithText("总览")[0].assertIsDisplayed()
        rule.onAllNodesWithText("总览")[1].assertIsDisplayed()
        rule.onAllNodesWithText("未连接").assertCountEquals(2)
        rule.onNodeWithText("等待设备").assertIsDisplayed()
    }

    @Test
    fun emptyServerShowsErrorAndStaysDisconnected() {
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("连接") and hasClickAction())
        rule.onNode(hasText("连接") and hasClickAction()).performClick()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("请输入服务器地址"))
        rule.onNodeWithText("请输入服务器地址").assertIsDisplayed()
        rule.onAllNodesWithText("未连接")[0].assertIsDisplayed()
        val evidence = evidenceFile()
        checkNotNull(evidence.parentFile).mkdirs()
        evidence.writeText(
            """
            feature: connect-form
            entry: 总览
            action: click 连接
            server: empty
            observed: 请输入服务器地址
            status: 未连接
            activity: com.ccsvip.dhcontrol.MainActivity
            """.trimIndent() + "\n",
        )
    }
}

internal fun evidenceFile(): File {
    val start = File(checkNotNull(System.getProperty("user.dir")))
    val root = generateSequence(start) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }
    return File(root, "app/build/verify-dhcontrol/connect-empty-server.txt")
}
