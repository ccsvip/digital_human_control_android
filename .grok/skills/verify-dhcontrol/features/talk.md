# 对话

对话页能写播报和提问。未连接时，播报的「发送」不可点。

## Sub-features

- `talk-broadcast-hint` 说明播报走 playText，不经过问答。
- `talk-broadcast-send-disabled` 未连接且输入为空时，「发送」可见但是禁用。

## How to get to it (user POV)

- 在底栏点「对话」。

## Driving it with dh-verify

Preconditions:

- 从空偏好里的总览页开始，还没有连接，播报内容是空的。

- **打开对话。** 点击「文本为对话且可点击」的底栏节点。
- **看到播报说明。** 「设备收到 playText 后自行合成并播报，不经过问答。」可见。
- **发送不可点。** 播报卡片上的「发送」可见，并且语义是禁用。禁用按钮仍可能带有 OnClick。
- **命令。** 在仓库根目录运行 `gradlew.bat :app:testDebugUnitTest --tests com.ccsvip.dhcontrol.ui.ShellPagesTest.talkKeepsBroadcastSendDisabledWhileDisconnected`。

## Gotchas

- 播报的「发送」要 `canControl` 并且内容非空。这条只覆盖未连接、内容为空。
- 再往下的「问答测试」里，那个「发送」不看 `canControl`。填了测试问题之后，未连接也会变成可点，点下去会失败。不要用那颗按钮证明播报发送。
- 麦克风按钮在未连接时不可点。这条不打开麦克风。
