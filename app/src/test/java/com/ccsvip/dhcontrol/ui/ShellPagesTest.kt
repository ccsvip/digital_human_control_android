package com.ccsvip.dhcontrol.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ccsvip.dhcontrol.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ShellPagesTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun signageShowsEmptyUntilASnapshotArrives() {
        rule.onNode(hasText("信发") and hasClickAction()).performClick()
        rule.onNodeWithText("设备还没有上报信发状态。").assertIsDisplayed()
        rule.onNodeWithText("刷新状态").assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun routeShowsEmptyUntilASnapshotArrives() {
        rule.onNode(hasText("路线") and hasClickAction()).performClick()
        rule.onNodeWithText("连接并收到任务快照后，这里显示可跳转的导航点。").assertIsDisplayed()
    }

    @Test
    fun talkKeepsBroadcastSendDisabledWhileDisconnected() {
        rule.onNode(hasText("对话") and hasClickAction()).performClick()
        rule.onNodeWithText("设备收到 playText 后自行合成并播报，不经过问答。").assertIsDisplayed()
        rule.onNodeWithText("发送").assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun logsOpenOnAllDirections() {
        rule.onNode(hasText("报文") and hasClickAction()).performClick()
        rule.onNodeWithText("全部").assertIsDisplayed()
        rule.onNodeWithText("接收").assertIsDisplayed()
        rule.onNodeWithText("发送").assertIsDisplayed()
        rule.onNodeWithText("系统").assertIsDisplayed()
    }
}
