# 数字人控制核对地图

先读本索引，再按对应的功能文件驱动。种子运行走的是 JVM 里的 `MainActivity`，不是真机。

## Baseline preconditions

- 仓库根目录是含 `settings.gradle.kts` 和 `gradlew.bat` 的这一层。
- 不需要现场服务器、设备号或登录。默认服务器和设备号是空的，端口框显示 `8880`。
- 运行 `ConnectFormTest.doctorHomeIsDisconnectedConsole`，要求状态条和底栏都是「总览」，两处「未连接」，主卡是「等待设备」。
- 不要去驱动一部不是这次测试启动的手机。JVM 测试不安装 APK。

## Driving conventions

- 每个配方从空偏好里的总览页开始，除非该文件另写前提。
- 用界面上的中文文本定位。底栏页签用「文本且可点击」。
- 命令是字面量。测试类名和方法名不要改写。
- 总览、信发、路线、对话、报文都在 `LazyColumn` 里。断言首屏之外的句子之前，先滚到那个文本。

## Proof and skip reporting

- 记录用户动作和动作之后的状态，不只记录最后一屏。
- 连接表单的证明文件是 `app/build/verify-dhcontrol/connect-empty-server.txt`。清理时留下它。
- 某个入口没有对应的通过测试时，报告未覆盖和原因，不要借另一条路径算它通过。
- 真机安装、`adb` 启动和 `uiautomator` 不在种子运行里。不要把 JVM 通过写成真机通过。

## Feature entry contract

每个功能文件以 H1 开头，后面一段话描述用户看得见的行为，然后严格按这个顺序四个 H2：`Sub-features`、`How to get to it (user POV)`、`Driving it with dh-verify`、`Gotchas`。

## Features

- [连接表单](./connect-form.md) 覆盖空服务器被拒绝，以及状态保持未连接。
- [信发空态](./signage-empty.md) 覆盖没有快照时的说明，以及刷新按钮不可点。
- [路线空态](./route-empty.md) 覆盖没有任务快照时的说明。
- [对话](./talk.md) 覆盖未连接时播报发送不可点。
- [报文](./logs.md) 覆盖四个方向过滤器都在，默认停在全部。
