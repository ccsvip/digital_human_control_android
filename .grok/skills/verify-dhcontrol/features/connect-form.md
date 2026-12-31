# 连接表单

总览页的连接表单让用户填写服务器、端口和设备号。服务器空着时点「连接」，界面说出原因，并保持未连接。

## Sub-features

- `connect-empty-server` 拒绝空的服务器地址。
- `connect-stays-offline` 拒绝之后状态仍是未连接。

## How to get to it (user POV)

- 打开应用，停在底栏「总览」。
- 向下滚到标题为「连接」的卡片。

## Driving it with dh-verify

Preconditions:

- `ConnectFormTest.doctorHomeIsDisconnectedConsole` 已通过。
- 服务器和设备号仍是空的。端口框可以显示 `8880`。

- **滚到连接按钮。** 可滚动节点滚到「文本为连接且可点击」的节点。
- **点连接。** 点击那个节点。
- **看到拒绝。** 再滚到「请输入服务器地址」，这句可见。
- **状态未变。** 「未连接」仍然可见。
- **命令。** 在仓库根目录运行 `gradlew.bat :app:testDebugUnitTest --tests com.ccsvip.dhcontrol.ui.ConnectFormTest.emptyServerShowsErrorAndStaysDisconnected`。测试通过，并且 `app/build/verify-dhcontrol/connect-empty-server.txt` 含有 `action: click 连接`、`observed: 请输入服务器地址`、`status: 未连接`。

## Gotchas

- 「连接」同时是卡片标题和按钮。只点带点击语义的那个。
- 空服务器在设备号之前被拒绝。这条路径不会出现「请输入设备号」。
- 错误句子可能在按钮下面、当前视口之外。先滚动再断言可见。
- 「未连接」出现在状态条和设备卡上，不要要求全文只有一处。
- 「断开」在未连接时不可点。
