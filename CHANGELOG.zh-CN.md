# 更新日志

[English](CHANGELOG.md) | [简体中文](CHANGELOG.zh-CN.md)

## 0.2.3（预览版）

### 变更

- **接口约定协议12列为已提供服务**。`SDK_CONTRACT_PROTOCOL`仍为`5`，默认情况下SDK发出的请求不变。`OneSayContractProtocol.CURRENT`现在是协议12：如果代码把它传给`contractProtocol`，升级后请求的就是协议12；要继续使用协议11，请传入`OneSayContractProtocol.V11`。
- **新增错误码`OneSayErrorCode.DEVICE_TOOL_REVISION_STALE`**（`device_tool_revision_stale`，HTTP 409，不可重试）。如果代码逐个列出`OneSayErrorCode`或`OneSayContractProtocol`的全部取值，又没有`else`分支，请补上，否则无法编译。

## 0.2.2（预览版）

### 变更

- **由生成的接口元数据驱动协议声明头发送**。`OneSayOperationDescriptor`新增`admitsRegistryDigest`与`isDevicePrincipal`字段，`OneSayControlClient.DEVICE_PRINCIPAL_OPERATION_IDS`与`OneSayControlClient.CONTRACT_PROTOCOL_DECLARATION_OPERATION_IDS`改为直接从`OneSayOperationRegistry.all`派生，不再维护手写接口ID集合。在导出的公开接口注册表中，`DEVICE_PRINCIPAL_OPERATION_IDS`新增`getDeviceAgentAvatar`并移出匿名接口`createDevicePairingSession`与`pollDevicePairingSession`；`CONTRACT_PROTOCOL_DECLARATION_OPERATION_IDS`新增`listDevices`、`getDevice`、`createDevicePairingSession`与`pollDevicePairingSession`，使接口约定协议11下调用`listDevices`与`getDevice`时发送`OneSay-Registry-Digest`并接收`DeviceSummary.callSetup`。
- **生成的模型与契约更新至接口约定协议11**。`SERVED_CONTRACT_PROTOCOLS`现为5到11，`CURRENT_CONTRACT_PROTOCOL`为11，并新增暂未提供服务的`OneSayContractProtocol.V12`（`served = false`）。`DeviceSummary`新增可选属性`lastFirmwareUpdate`（`last_firmware_update`）。
- **快速入门更新访客内容同意的按键交互要求**。`docs/QUICKSTART.md`与`docs/QUICKSTART.zh-CN.md`现将`grantVisitorContentConsent`与`withdrawVisitorContentConsent`放入Compose `Button(onClick = ...)`回调中，明确要求仅由访客自己按下触发、按一次只发一次请求、即使错误标记为可重试也不要用代码自动重发、收到确认前显示为“未确认”而非“未同意”，且仅在撤回成功后显示已撤回。

### 已知限制

- 此版本仍不支持E2EE媒体通话，SDK会在加入前以不可重试的`sdk.rtc_encryption`错误拒绝（`OneSayE2ee.isSupported`为`false`）。未启用E2EE的通话不受影响；如需E2EE媒体通话，请使用OneSay JavaScript SDK。
- 当前作为预发布多模块源码仓库通过GitHub分发，尚未发布到Maven Central。
- Android库与Compose示例应用已编译并通过照README接入的空白消费工程验证，尚未在Android真机上运行过。

## 0.2.1（预览版）

### 变更

- **E2EE媒体通话在加入前即被拒绝**。此版本不支持E2EE媒体通话。设置`mediaEncryption = "e2ee"`时，`OneSayTokenSourceConfig.Authenticated`在获取Token这一步就会以不可重试的`sdk.rtc_encryption`错误失败，此时既没有请求Token，也没有准入任何房间连接。`OneSayControlClient`同样不会发出加密房间连接的请求（`createRTCConnection`和通用的`execute`方法会以同样的错误失败），`OneSayE2EEKeyProvider`也无法构造（`OneSayE2ee.isSupported`为`false`）。未启用E2EE的通话不受影响。下面几条E2EE相关的变更描述的是随此版本发布、但要到后续版本才开放的代码；如需E2EE媒体通话，请使用OneSay JavaScript SDK。
- **E2EE媒体密钥改为加入时读取，不再轮询**。`OneSayMediaKeyController`（`:onesay-rtc-core`）取代`OneSayE2EEKeyPoller`：加入前读取一次密钥（`refresh()`，失败时加入直接失败），此后只在收到来自LiveKit服务端的轮换通知（话题`onesay.e2ee.rotate`）、房间重连，或在E2EE失败及订阅到尚无密钥的发布者轨道后进行有界自愈时重新读取。移除15秒轮询循环、`pollIntervalMs`选项、`start`/`stop`以及按时间激活发送端密钥的逻辑，密钥判断不再读取设备时钟。`OneSayMediaKeySink`新增`activateSenderKeyIndex`，不再是`fun interface`。`OneSayE2EEKeyProvider`改为接收`roomId`与`CoroutineScope`，提供`refresh()`、`observe(room)`与`dispose()`，并由`getLatestKeyIndex`返回本地发送端当前使用的密钥索引。
- **发送端密钥轮换后重新发布本地轨道**。LiveKit Android 2.31.0只在为本地轨道创建帧加密器时读取发送端密钥索引，之后没有修改它的API；有参与者离开、被撤销或权限被降低时，服务会把其余所有参与者切换到新的密钥轮次。这类轮换改变了当前索引时，`observe(room)`现在会把每条未静音的本地轨道取消发布（`stopOnUnpublish = false`），再按原来的发布选项重新发布，做法与上游自身的`LocalParticipant.republishTracks`相同；之后加入的参与者因此可以解密这条轨道，已被移出的参与者手中的旧密钥也不再能解密它。静音的轨道在取消静音时重新发布。无法重新发布的轨道会通过`failed`报告不可重试的`sdk.rtc_encryption`错误。`observe(room, republishLocalTracks = false)`可关闭此行为。
- **`DevicePairingStartRequest.gatewayHost`可以为空**。类型由`String`改为`String?`，默认值为`null`。把这个属性当作`String`读取的Kotlin代码需要处理`null`。
- **生成的模型与契约更新至接口约定协议9和10**。`SERVED_CONTRACT_PROTOCOLS`现为5到10，`CURRENT_CONTRACT_PROTOCOL`为10。新增可选属性：`DeviceSummary.callSetup`、`DevicePairingStartRequest.applicationType`和`DevicePairingLookupResource.applicationType`。目前已提供服务的接口约定协议都还不会返回`DeviceSummary.callSetup`。新增错误码：`acl_list_full`、`capacity_exceeded`、`no_active_turn`、`unsupported_content`（409），`memory_backend_unavailable`、`memory_config_invalid`、`memory_config_unsupported`（422），以及`sandbox_not_configured`（503）。

### 修复

- **Android模块可以编译通过**。构建配置现在在Google和Maven Central之外声明了JitPack仓库，并限定它只提供`com.github.davidliu`这一个组。LiveKit Android SDK依赖`com.github.davidliu:audioswitch`，这个库只发布在JitPack上；0.2.0没有声明它，所以`:onesay-rtc-android`和示例应用会报`Could not find com.github.davidliu:audioswitch`并停止，只有两个JVM模块能构建。引入本SDK的应用也需要在自己的`settings.gradle.kts`里声明同样的仓库；README和快速入门现在给出了这段配置并说明了原因。使用0.2.0时，请在克隆下来的`settings.gradle.kts`里也加上同样的`maven { ... }`。
- **示例应用会运行麦克风前台服务**。通话界面现在在用户发起通话、应用可见时用`ContextCompat.startForegroundService(...)`启动`VoiceCallForegroundService`，在加入失败或通话结束时停止它，做法与LiveKit自己的Android示例围绕通话运行服务的方式相同。`startForegroundService(...)`被Android拒绝时，应用不会退出：界面会说明原因，通话照常进行。0.2.0里这个服务只做了声明和实现，没有任何代码启动它；在Android 9及以上版本，应用进入后台后如果没有正在运行的前台服务，就会失去麦克风。示例应用还会在Android 13及以上版本请求`POST_NOTIFICATIONS`，通话不必等待这次请求的结果。
- **文档写清了回声消除由谁负责，以及验证到了哪一步**。音频路由和音频焦点由LiveKit的`AudioSwitchHandler`负责；回声消除由WebRTC按LiveKit的配置完成，只有在Android 10（API 29）及以上版本才使用设备的硬件回声消除器。此前的文字把硬件回声消除归到了`AudioSwitchHandler`名下。README现在直接写明验证范围：Android库和示例应用可以编译通过，但没有在任何Android真机上运行过。
- **正确装入基于轮次的E2EE密钥**。对于接口协议7的响应（`key_model: "generation"`并带`current_key`），SDK此前只读取`keys`，结果什么也没装入却报告成功。现在会先装入每个接收端的`current_key`，再装入本地发送端的密钥；条目缺少有效`current_key`的响应会以`sdk.rtc_encryption`错误直接失败。
- **E2EE帧密钥与其他SDK一致**。`OneSayE2EEKeyProvider`默认的`BaseKeyProvider`现在设置`keyDerivationAlgorithm = FrameCryptorKeyDerivationAlgorithm.HKDF`，帧密钥因此与JavaScript、Swift、Go和C++ SDK一致。此前版本使用LiveKit Android默认的PBKDF2，混合使用不同SDK的E2EE通话中，参与者无法解密彼此的媒体。盐值保持LiveKit默认值；自行传入的`baseKeyProvider`也必须使用HKDF。与JavaScript SDK一样，数据包不加密（`E2EEManager.dataChannelEncryptionEnabled`保持关闭）。本SDK的0.2.1客户端与0.2.0客户端之间无法互相解密：同一E2EE通话中的所有Android参与者需要一起升级。
- **错误消息不再包含响应内容**。中枢API响应无法解码时，`sdk.response_invalid`错误现在使用固定消息，只附带解码器的异常类名，也不再链接原始异常。解码器自身的消息会引用响应正文，而`getRTCMediaKeys`的响应含有密钥材料。`OneSayCanonicalJson.encodeJsonString`也不再在错误中引用格式错误的输入。

### 已知限制

- 此版本不支持E2EE媒体通话：SDK会在加入前拒绝。Android库和示例应用只经过编译，没有在Android真机上运行过。
- 发送端密钥轮换后重新发布本地轨道，订阅方能察觉：这条轨道先被取消发布、再以新的轨道SID发布，期间媒体会短暂中断。静音的轨道在取消静音并重新发布之前，仍使用上一轮次的密钥。

## 0.2.0（预览版）

### 变更

- **设备模式默认使用Agent预设`call`**。`OneSayTokenSourceConfig.Device`不再要求传入`agentProfile`，默认值为`OneSayTokenSourceConfig.DEFAULT_DEVICE_AGENT_PROFILE`（`call`）：所在环境的实时AI Agent，也是OneSay提供的唯一Agent预设。对于其他预设，服务会在创建任何内容之前拒绝，返回404 `resource_not_found`（`details.resource`为`agent_profile`）。
- **生成的OpenAPI契约与模型更新至接口协议5–8**。重新生成`OneSayGeneratedSpec.kt`与`OneSayGeneratedModels.kt`，包含已提供服务的接口协议`[5, 6, 7, 8]`、`getRTCMediaKeys`协议声明支持、已发布的Agent预设错误码与授权，以及基于轮次的`RTCMediaKeysResource`（`key_model`、`current_key`、可空`keys`与`expires_at`）DTO更新。
- **E2EE密钥轮询器空安全处理与`0.2.0`版本标记**。`OneSayE2EEKeyPoller`现可安全处理基于轮次的`RTCMediaKeysResource`响应中的可空`keys`列表，导出的`gradle.properties`已标记`version=0.2.0`。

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
