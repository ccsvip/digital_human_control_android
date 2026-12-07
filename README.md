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

## 打开工程

用 Android Studio 打开本目录，或在已安装 JDK 17 与 Android SDK 的机器上执行：

```bat
gradlew.bat assembleDebug
```

调试包在 `app/build/outputs/apk/debug/app-debug.apk`。默认服务器、端口和设备号与网页端 `DEFAULT_CONFIG` 相同，可在连接页改掉。
