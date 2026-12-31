---
name: verify-dhcontrol
description: "像用户一样打开数字人控制 Android 应用，检查总览、信发、路线、对话和报文。改这些页面或连接表单时使用。也用于 /verify-dhcontrol。"
---

# 核对数字人控制

应用是手机上的 Compose 控制台，包名 `com.ccsvip.dhcontrol`，入口 `com.ccsvip.dhcontrol.MainActivity`，界面标题是「数字人控制」。用户碰到的是六个底栏页签：总览、信发、路线、对话、设备、报文。连接表单在总览页。服务器、端口和设备号由用户填写，包内默认服务器和设备号是空的，端口默认显示 `8880`。

这条技能在 JVM 里启动真正的 `MainActivity` 和 `DhApp`。本机没有模拟器，`adb devices` 也没有设备，所以种子证明没有走真机。真机还要另做的步骤写在「真机尚未覆盖」里。

## Launch

在仓库根目录执行：

```bat
gradlew.bat :app:testDebugUnitTest --tests com.ccsvip.dhcontrol.ui.ConnectFormTest --tests com.ccsvip.dhcontrol.ui.ShellPagesTest
```

就绪的标志是 `ConnectFormTest.doctorHomeIsDisconnectedConsole` 通过：状态条和底栏都有「总览」，两处都显示「未连接」，主卡标题是「等待设备」。测试使用内存里的空 `SharedPreferences`，不迁移、不灌现场地址。进程退出即结束，没有要守着的端口。

两个测试类不要对着用户正在使用的手机跑。它们不安装 APK，也不读写手机上的偏好。

## Doctor

先跑只读检查：

```bat
gradlew.bat :app:testDebugUnitTest --tests com.ccsvip.dhcontrol.ui.ConnectFormTest.doctorHomeIsDisconnectedConsole
```

它不点击「连接」。失败时不要接着做会发控制帧的操作。看 Gradle 报告：`app/build/reports/tests/testDebugUnitTest/index.html`。

## Drive

配方在 `features/`。已经执行过的入口：

- 总览连接表单：`ConnectFormTest.emptyServerShowsErrorAndStaysDisconnected`
- 信发空态：`ShellPagesTest.signageShowsEmptyUntilASnapshotArrives`
- 路线空态：`ShellPagesTest.routeShowsEmptyUntilASnapshotArrives`
- 对话里未连接时播报发送不可点：`ShellPagesTest.talkKeepsBroadcastSendDisabledWhileDisconnected`
- 报文默认「全部」：`ShellPagesTest.logsOpenOnAllDirections`

稳定把手是界面上的中文文本。底栏页签的文字和它的点击在同一个语义节点上。同名文字有多处时，用「文本且可点击」限定按钮，不要用坐标。禁用的 `SoftButton` 仍会带 OnClick，同时带 Disabled。判断不可点时看 Disabled，不要要求 OnClick 消失。

总览是 `LazyColumn`。「连接」在首屏下面。先让可滚动节点滚到「文本为连接且可点击」的节点，再点。点完若断言「请输入服务器地址」不可见，先滚到这句再断言。

## Evidence

连接表单这条会把动作和结果写到：

`app/build/verify-dhcontrol/connect-empty-server.txt`

文件要同时含有 `action: click 连接`、`observed: 请输入服务器地址` 和 `status: 未连接`。只看到最终界面、没有这三行，不算证明。

证明标准：走用户能点的控件，不调用 `client.connect()` 之类的内部方法。连接失败的证明是错误句子出现，并且状态仍是「未连接」。空服务器这条不产生网络请求，也没有要写入的服务器记录。不要把测试替身里的通过，说成已经对真机或现场服务器证明过。

## Cleanup

Gradle 测试进程结束就结束。不要按进程名去结束 `java` 或 `qemu`。没有启动过的设备，不要 `am force-stop`。

清理不删除 `app/build/verify-dhcontrol/`。`gradlew.bat clean` 会清掉它，那不是这条技能的清理。

## 真机尚未覆盖

下面这些步骤种子运行没有做。在真机或模拟器上做通之前，它们仍未验证：

- 安装 Android Emulator 和系统镜像，或接上一部设备。
- `gradlew.bat :app:assembleDebug`
- `adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk`
- `adb -s <serial> shell am start -n com.ccsvip.dhcontrol/.MainActivity`
- `adb -s <serial> shell uiautomator dump /sdcard/dh-verify.xml` 然后 `adb pull`
- 结束时只停这次启动的那台：`adb -s <serial> shell am force-stop com.ccsvip.dhcontrol`

不要对用户自己打开的控制会话做上面的安装和 force-stop。相机扫码、麦克风、前台保活和到现场服务器的 WebSocket，这条 JVM 运行都没有碰到。

界面改完后用 `/maintain-verification-skill` 把 `features/` 和这里的测试拉回当前界面。
