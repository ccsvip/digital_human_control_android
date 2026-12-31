---
name: verify-send-action
description: "证明数字人控制的 Client.sendAction 在快照未允许或参数不成立时不会把 device.action 帧发出去。改到 Client.sendAction、BUTTON_KEYS、PROGRAM_BUTTON_KEYS、ELEMENT_BUTTON_KEYS 时使用。也用于 /verify-send-action。"
---

# 核对 sendAction 是否把未允许的控制帧留下

一次被禁止的暂停、停止、关机或跳转如果发到正在播的大屏，现场会直接被打断。`Client.sendAction` 负责在帧离开进程前拒绝它。这条技能跑的是这个方法本身，不是一份手写的平行判断。

## 性质

套接字已打开时，`sendAction` 只有在下面全部成立时才调用一次 `WebSocket.send`：动作是 `getState`，或者最新快照存在、屏幕在线，并且按钮名单里的动作在对应的 `buttons` 里严格为 `true`，元素动作对得上该元素自己的按钮和 `elementId`，音量是 0 到 100 的整数，`seekElement` 带 `positionMs` 或 `offsetMs`，提问和播报去掉空白后非空，`jumpToNavigationStep` 对得上可跳转的导航点，`navigateToPoint` 时机器人已连接且点位值和名称都非空。否则抛出 `IllegalArgumentException`，而且 `WebSocket.send` 不被调用。

伤害：未允许的控制帧会作用在正在播放的设备和信发节目上。

## 覆盖

- `app/src/main/java/com/ccsvip/dhcontrol/client/Client.kt` 的 `sendAction`
- `app/src/main/java/com/ccsvip/dhcontrol/protocol/Wire.kt` 的 `BUTTON_KEYS`、`PROGRAM_BUTTON_KEYS`、`ELEMENT_BUTTON_KEYS`
- 同步提交：`f26f38932fa2d3ea4ee06d5e501a82836f979481`
- 这次确认时，上面的产品代码与该提交一致。测试在工作区里，还没有进入该提交。只有新的提交同时包含仍被这条核对描述的产品和测试，并且命令再次通过之后，才把同步提交改成那个新提交。

## 跑

在仓库根目录执行：

```bat
gradlew.bat :app:testDebugUnitTest --tests com.ccsvip.dhcontrol.client.ActionGateTest
```

通过的标准是该测试类为零失败。Robolectric 4.18 会在第一次运行时拉取 SDK 35 的 `android-all-instrumented`。拉取失败是工具问题，不是产品违反了这条性质。

## 工具

用 JUnit 4 直接调用 `Client.sendAction`。这个仓库没有能在 Kotlin/Android 源码上跑的 SMT 或证明器。性质是「这一次调用发不发帧」，删掉源码里的拒绝之后，测试必须失败。单独的 TLA+ 模型在源码被删掉时仍会保持通过，所以不用它。

`ActionGateTest` 用反射把一个只记录 `send(text)` 的 `WebSocket` 放进 `Client` 的 `socket`，并把 `socketOpen`、`activeDeviceCode`、`_state` 设成用例要求的值。这三处就是 `sendAction` 读取的字段。

## 范围

名单里的每个动作都覆盖了「按钮缺失」和「按钮为 false」。屏幕离线再覆盖每个任务按钮和节目按钮。另外覆盖：没有快照、屏幕在线状态未知、元素未上报、元素 id 对不上、元素按钮为 false、`seekElement` 没有位置也没有偏移、音量 -1 / 缺省 / 0 / 100 / 101、空白提问、空白播报、没有路线却跳转、机器人未连接却导航、套接字关闭时的 `getState`，以及上述条件满足时恰好发出一帧。`textQuestion` 和 `playText` 发出去的文本是去掉两端空白之后的值。

不覆盖：并发调用、发送途中套接字关闭、ASR 状态机、HTTP 问答、界面按钮是否可点、`programPageParams` 的字段形状。`sendAction` 不看 `ConnStatus`，只看套接字是否打开；`canControl` 比它更严，通过 `canControl` 推不出这条性质。

## 失败时怎么读

- 失败写着 `sendAction returned instead of rejecting` 或 `rejected but WebSocket.send was called`：产品把不该出的帧放行了，或者拒绝了却仍然发送。这是发现，按产品代码报告，不要放宽测试。
- 失败写着 `expected one frame` 或允许用例抛了 `IllegalArgumentException`：先看 `sendAction` 是不是新增了正当的拒绝。确认是产品规则变了，再改测试，然后重新跑并通过，最后才移动同步提交。
- 失败是找不到 `socket`、`socketOpen`、`activeDeviceCode` 或 `_state`：`Client` 的字段改了名或不再由这些字段决定发送。这是核对脱节，先读 `sendAction` 再改测试，不要把它写成产品已拒绝。
- `Failed to fetch maven artifact org.robolectric:android-all-instrumented`：Robolectric 没拉到 Android 桩。重试拉取。这不是控制帧被放行。

## 故意弄坏再确认

1. 暂时删掉 `sendAction` 里 `BUTTON_KEYS` 那段抛出「最新设备状态已禁止此操作」的判断。
2. 跑上面的命令。`disallowedControlDoesNotSend` 必须失败，并且失败列表包含 `pauseTask absent: sendAction returned instead of rejecting`。
3. 把删掉的判断原样放回。
4. 再跑，必须通过。
5. 不要把弄坏的代码留在工作区。

已在同步提交对应的 `sendAction` 上做过一次：删掉 `BUTTON_KEYS` 判断后，`pauseTask`、`resumeTask`、`endTask`、`skipCurrentTask`、`startDialogue`、`endDialogue`、`interruptDialogue`、`stopNavigation`、`shutdownRobot`、`endRecording` 的缺失和 false 都变成放行；放回之后 `ActionGateTest` 通过。

改完被覆盖的代码却没有重跑这条命令时，用 `/maintain-formal-verification-skill` 把核对拉回代码。
