# 数字人控制（Android）

手机端控制台，对接方式与 [digital_human_control_web](https://github.com/ccsvip/digital_human_control_web) 相同。WebSocket 路径、HTTP 路径、请求头和 JSON 字段都按该仓库里的实际调用发送，没有改名或改结构。

## 通道

- 实时：`ws(s)://<主机>:<端口>/ws/realtime/`
- 音色列表：`GET /api/v1/ai-models/tts/options/`
- 试听合成：`POST /api/v1/ai-models/tts/runtime/`，正文 `{ text, wrapWav: true, voiceId? }`
- 运行时配置：`GET /api/v1/device-runtime/config/`
- 语音识别状态：`GET /api/v1/ai-models/asr/device-status/`
- 设备资源：`POST /api/v1/device-runtime/resources/`，正文 `{ resourceType: "application" }`
- 问答测试：`POST /api/v1/device/voice-chat/`，正文 `{ text, sessionId? }`

HTTP 请求带 `X-Device-Code`。POST 另带 `Content-Type: application/json`。

连接成功后发送：`device.action` / `getState`、`device.point_group.get`、`device.task_mode.get`、`device.runtime_config.subscribe`、`devices.events.subscribe`。语音输入走 `asr.session.start`，音频是 16 kHz、单声道、16-bit PCM，每片 3200 字节。

## 信发面板（v1.3.0）

底部第二个页签「信发」，遥控大屏正在播的信发节目。协议据 2026-12-24 在 248 服务器抓的实机日志逆向（后端对 `device.action` 只透传，词表由大屏定义）：

- 状态：大屏在 `device.task_flow.state` 的 `deviceInfo.signageInfo` 里上报节目名/类型、当前页/总页数、播放模式，以及每个元素（媒体/文档/直播/音频）的资源、播放进度、文档页码；解析容错，设备不上报时面板显示空态，不影响其他功能。
- 节目级动作：`pauseProgram / resumeProgram / stopProgram / restartProgram`，可用性按状态帧顶层 `buttons` 同名字段渲染与校验。
- 元素级动作：`playElement / pauseElement / resumeElement / stopElement / seekElement`，可用性按每个元素自己的 `buttons` 校验；`seekElement` 支持绝对 `positionMs`（进度滑杆）与相对 `offsetMs`（±10 秒快进快退）两种实测形态。
- 音量：`setSystemVolume / setMediaVolume` 双滑杆（松手才发送），回显 `volumeInfo`。
- 动作帧公共上下文与日志实测一致：节目级带 `programId/updatedAt/pageId`（恢复另带 `playMode`），元素级再带 `elementId/resourceId`。

**确认状态（2026-12-24 15:40 二次抓日志后）**：`setProgramPage` 已实证——真实帧 payload 只有 `programId`/`updatedAt`/`pageIndex`（不带 pageId/playMode），v1.3.1 起用 `programPageParams` 按实证组帧。`pauseProgram`/`stopProgram`/`restartProgram`/`resumeProgram` 也已全部抓到实样（节目级动作在不同控制端有带上下文与裸帧两种形态，本端沿用带上下文形态，后端透传、大屏均可执行）。仅剩 `setDocumentPage`（文档翻页，带目标 `pageNumber`）仍无实样：大屏在 `buttons` 里声明支持（状态帧里大量为 true），但两个日志窗口内都无人按过；字段名与状态帧 `documentPage.pageNumber` 及协议文档的页码命名一致，首次使用请对照服务器日志回帧确认，若大屏不认只需改 `Wire.kt` 里该动作的字段名，UI 不用动。

UI 按 Stitch 设计稿落地（项目「数字人控制 · 信发面板 UI」）：深色 Ink/Cyan 配色不变，卡头一行式（类型·名称 + 右侧状态胶囊），主控制 4 按钮一排、次级动作 2 按钮一排，禁用态灰字无 tint，音量/进度共用同一滑杆样式，元素卡按能力分级厚度（直播卡最薄）。

## 打开工程

用 Android Studio 打开本目录，或在已安装 JDK 17 与 Android SDK 的机器上执行：

```bat
gradlew.bat assembleDebug
```

调试包在 `app/build/outputs/apk/debug/app-debug.apk`。默认服务器、端口和设备号与网页端 `DEFAULT_CONFIG` 相同，可在连接页改掉。
