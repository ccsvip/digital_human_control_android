# 信发空态

没有信发快照时，信发页说明设备还没上报，并且不让用户刷新。

## Sub-features

- `signage-empty-copy` 显示尚未上报的说明。
- `signage-refresh-disabled` 「刷新状态」看得见，但是禁用。

## How to get to it (user POV)

- 在底栏点「信发」。

## Driving it with dh-verify

Preconditions:

- 从空偏好里的总览页开始，还没有连接。

- **打开信发。** 点击「文本为信发且可点击」的底栏节点。
- **看到空态。** 「设备还没有上报信发状态。」可见。
- **刷新不可点。** 「刷新状态」可见，并且语义是禁用。禁用按钮仍可能带有 OnClick。
- **命令。** 在仓库根目录运行 `gradlew.bat :app:testDebugUnitTest --tests com.ccsvip.dhcontrol.ui.ShellPagesTest.signageShowsEmptyUntilASnapshotArrives`。

## Gotchas

- 点过之后，状态条标题也变成「信发」。用空态那句判断页签已经打开，不要再假定「信发」只有一处。
- 未连接时刷新不可点是空态的一部分，不是页面坏了。
- 这条不证明节目按钮、音量或元素控制。那些要有真实快照。
