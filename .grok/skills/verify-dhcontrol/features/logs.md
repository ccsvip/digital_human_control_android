# 报文

报文页用四个过滤器查看连接后的收发记录。刚打开时停在「全部」。

## Sub-features

- `logs-filters` 全部、接收、发送、系统四个过滤器都在。
- `logs-default-all` 打开页签时停在全部。

## How to get to it (user POV)

- 在底栏点「报文」。

## Driving it with dh-verify

Preconditions:

- 从空偏好里的总览页开始，还没有连接，所以还没有报文。

- **打开报文。** 点击「文本为报文且可点击」的底栏节点。
- **四个过滤器都在。** 「全部」「接收」「发送」「系统」都可见。
- **命令。** 在仓库根目录运行 `gradlew.bat :app:testDebugUnitTest --tests com.ccsvip.dhcontrol.ui.ShellPagesTest.logsOpenOnAllDirections`。

## Gotchas

- 「发送」在报文页是过滤器，不是对话页的发送按钮。先点底栏「报文」，再找这四个词。
- 没有报文时「清空」不可点。
- 这条不证明过滤之后列表里的某一条报文。空列表是起点，不是过滤失败。
