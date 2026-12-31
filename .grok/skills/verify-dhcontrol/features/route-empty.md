# 路线空态

没有任务快照时，路线页说明还没有可跳转的导航点。

## Sub-features

- `route-empty-copy` 显示等待任务快照的说明。

## How to get to it (user POV)

- 在底栏点「路线」。

## Driving it with dh-verify

Preconditions:

- 从空偏好里的总览页开始，还没有连接。

- **打开路线。** 点击「文本为路线且可点击」的底栏节点。
- **看到空态。** 「连接并收到任务快照后，这里显示可跳转的导航点。」可见。
- **命令。** 在仓库根目录运行 `gradlew.bat :app:testDebugUnitTest --tests com.ccsvip.dhcontrol.ui.ShellPagesTest.routeShowsEmptyUntilASnapshotArrives`。

## Gotchas

- 卡片标题是「讲解路线」，底栏文字是「路线」。点底栏，不要去点卡片。
- 未连接时卡片上的「刷新」不可点。
- 这条不证明跳转到某个导航点。
