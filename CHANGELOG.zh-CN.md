# 更新日志

[English](CHANGELOG.md) | [简体中文](CHANGELOG.zh-CN.md)

## 0.2.0（预览版）

### 变更

- **设备模式默认使用Agent预设`call`**。`OneSayTokenSourceConfig.Device`不再要求传入`agentProfile`，默认值为`OneSayTokenSourceConfig.DEFAULT_DEVICE_AGENT_PROFILE`（`call`）：所在环境的实时AI Agent，也是OneSay提供的唯一Agent预设。对于其他预设，服务会在创建任何内容之前拒绝，返回404 `resource_not_found`（`details.resource`为`agent_profile`）。
- **生成的OpenAPI契约与模型更新至接口协议5–8**。重新生成`OneSayGeneratedSpec.kt`与`OneSayGeneratedModels.kt`，包含已提供服务的接口协议`[5, 6, 7, 8]`、`getRTCMediaKeys`协议声明支持、已发布的Agent预设错误码与授权，以及基于代次的`RTCMediaKeysResource`（`key_model`、`current_key`、可空`keys`与`expires_at`）DTO更新。
- **E2EE密钥轮询器空安全处理与`0.2.0`版本标记**。`OneSayE2EEKeyPoller`现可安全处理基于代次的`RTCMediaKeysResource`响应中的可空`keys`列表，导出的`gradle.properties`已标记`version=0.2.0`。

## 0.1.0（预览版）

OneSay Android SDK（`onesay-android-sdk`）首个预览版本。0.x期间API可能变化。

### 新增

- **`:onesay-control`（Kotlin JVM / Android API 24+）：** 确定性OpenAPI 3.1生成的契约描述与可序列化DTO（`com.onesay.sdk.control.generated`）、`OneSayControlClient`、`OneSayException`、`OneSayCanonicalJson`、`OneSayIdempotency`、有界`OneSayHttpTransport`（64 KiB响应上限），以及RFC 8628硬件伴侣配对（`OneSayHardwarePairing`、`lookupDevicePairing`、`claimDevicePairing`、`listMyDevices`）。
- **`:onesay-rtc-core`（Kotlin JVM / Android API 24+）：** 平台无关的`OneSayTokenSourceCore`（支持访客通话链接、带HTTP 202准备重试的已认证房间准入及设备发起通话）、单调`(state, epoch)`状态机`OneSayConsentStateMachine`（`StateFlow`），以及可选`OneSayE2EEKeyPoller`。
- **`:onesay-rtc-android`（Android Library，`minSdk 24`）：** 直接实现未修改上游`io.livekit:livekit-android:2.31.0`的薄桥接层，提供`OneSayTokenSource`（`ConfigurableTokenSource`）、非侵入式`OneSayConsentObserver`及可选`OneSayE2EEKeyProvider`。
- **Jetpack Compose示例应用（`examples/agent-starter-android`）：** 结合标准`RoomScope`、`rememberVoiceAssistant()`、`VoiceAssistantBarVisualizer`、访客内容同意、RFC 8628硬件配对与Android 14+ `VoiceCallForegroundService`的完整参考应用。

### 已知限制

- 当前作为预发布多模块源码仓库通过GitHub分发，尚未发布至Maven Central。
- 核心JVM模块（`:onesay-control`与`:onesay-rtc-core`）及全部契约向量已通过`gradle test --no-daemon`验证。构建`:onesay-rtc-android`与`:examples:agent-starter-android`需配置含Android SDK Platform 35的`ANDROID_HOME`，前台麦克风服务与硬件回声消除行为需在Android真机上验证。
- 移动SDK核心包不包含旧版非LiveKit的Task WebSocket二进制听写通道。
