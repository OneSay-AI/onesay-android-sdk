<picture><source media="(prefers-color-scheme: dark) and (max-width: 600px)" srcset="assets/banner-dark-640.png"><source media="(prefers-color-scheme: light) and (max-width: 600px)" srcset="assets/banner-light-640.png"><source media="(prefers-color-scheme: dark)" srcset="assets/banner-dark-1280.png"><img alt="OneSay Android SDK：面向Android与Kotlin应用的实时语音" src="assets/banner-light-1280.png" width="100%"></picture>

# OneSay Android SDK

为Android与Kotlin应用接入OneSay实时语音与硬件伴侣能力：基于OpenAPI生成的中枢API契约、直接组合未修改上游LiveKit Android `Room`与`RoomScope`的加入前`ConfigurableTokenSource`、访客内容同意及RFC 8628硬件配对，使用Kotlin编写。

**预览版** · Kotlin 2.1 · Android API 24+ / JVM 11+ · [English](README.md) | [简体中文](README.zh-CN.md)

> 预览期间API可能变化。

## 功能

| 能力 | 说明 |
| --- | --- |
| LiveKit `TokenSource`桥接 | `OneSayTokenSource`直接实现上游`io.livekit.android.token.ConfigurableTokenSource`，可直接传入标准`Room`、`Session`与Jetpack Compose `RoomScope`，不封装也不隐藏原生媒体API |
| 加入前准入模式 | 支持访客通话链接（`POST /v1/agent-calls/join`，内置内存态`rejoin_secret`轮换）、已认证房间准入（`POST /v1/rtc/connections`，内置HTTP 202准备态重试）及设备发起通话（`POST /v1/devices/{deviceId}/agent-calls`） |
| 标准Android音频路由 | LiveKit自带的`AudioSwitchHandler`独占管理`MODE_IN_COMMUNICATION`、音频焦点与蓝牙/耳机/扬声器路由。回声消除由WebRTC按LiveKit的设置完成：Android 10（API 29）及以上才使用设备的硬件回声消除，更低的版本使用WebRTC的软件回声消除 |
| 访客内容同意 | 提供单调`(state, epoch)`状态机`OneSayConsentStateMachine`（`StateFlow`）、非侵入式`OneSayConsentObserver`以及直接席位授予/撤回接口 |
| E2EE媒体通话 | 此版本不支持：SDK会在加入前以不可重试的`sdk.rtc_encryption`错误拒绝，不请求Token，也不准入房间连接（`OneSayE2ee`） |
| 硬件伴侣配对 | 提供RFC 8628二维码URL解析与Crockford Base32规范化（`OneSayHardwarePairing`），支持`lookupDevicePairing`、`claimDevicePairing`与`listMyDevices` |
| 麦克风前台服务示例 | Jetpack Compose示例应用声明`FOREGROUND_SERVICE_MICROPHONE`与`POST_NOTIFICATIONS`，在用户发起通话时启动前台服务，在加入失败或通话结束时停止，并在运行时申请通知权限，通话不等待申请结果 |

## 架构

| 模块 | 目标平台 | 职责 |
| --- | --- | --- |
| `:onesay-control` | Kotlin JVM（Android API 24+ & JVM 11+） | 生成的OpenAPI 3.1契约描述与DTO（`com.onesay.sdk.control.generated`）、`OneSayControlClient`、`OneSayException`、`OneSayCanonicalJson`、`OneSayIdempotency`、`OneSayHttpTransport`与`OneSayHardwarePairing` |
| `:onesay-rtc-core` | Kotlin JVM（Android API 24+ & JVM 11+） | 平台无关的`OneSayTokenSourceCore`、单调`OneSayConsentStateMachine`（`StateFlow`），以及在此版本拒绝E2EE媒体通话的`OneSayE2ee` |
| `:onesay-rtc-android` | Android Library（`minSdk 24`） | 面向未修改上游`io.livekit:livekit-android:2.31.0`的薄桥接层，提供`OneSayTokenSource`与`OneSayConsentObserver` |
| `examples/agent-starter-android` | Jetpack Compose应用 | 结合标准`RoomScope`、`rememberVoiceAssistant()`、`VoiceAssistantBarVisualizer`、访客内容同意、RFC 8628硬件配对与`VoiceCallForegroundService`的完整参考应用 |

## 环境要求

- **JDK 11或更高版本**与**Gradle 8.13**（或配置了Android Gradle Plugin 8.7.3与Kotlin 2.1.10的Android Studio）。
- **Android API 24+（`minSdk 24`、`compileSdk 35`）：** 构建`:onesay-rtc-android`与`examples/agent-starter-android`需配置`ANDROID_HOME`或`ANDROID_SDK_ROOT`。核心JVM模块（`:onesay-control`与`:onesay-rtc-core`）无需Android SDK即可编译并运行单元测试。
- **上游LiveKit Android SDK：** `:onesay-rtc-android`依赖`io.livekit:livekit-android:2.31.0`，Compose示例应用使用`io.livekit:livekit-android-compose-components:2.4.2`，两者都从Maven Central解析。
- **为LiveKit的一项依赖配置JitPack：** LiveKit Android SDK依赖`com.github.davidliu:audioswitch`，这个库只发布在JitPack上，所以凡是要解析Android模块的构建都需要配置JitPack仓库（见[安装](#安装)）。
- **OneSay账号和项目。** 默认连接`OneSayEnvironment.Production`（`https://api.onesay.com`）。如需连接其他地域节点，请传入`OneSayEnvironment.Custom(baseUrl)`；实时SFU地址由加入前准入响应动态下发。

## 安装

`v0.2.3`当前作为预发布多模块源码仓库通过GitHub分发（尚未发布到Maven Central）。请通过HTTPS克隆标签`v0.2.3`，并以Gradle复合构建（composite build）引入你的Android工程：

```bash
git clone --branch v0.2.3 https://github.com/OneSay-AI/onesay-android-sdk.git
```

在应用工程的`settings.gradle.kts`中加入：

```kotlin
includeBuild("../onesay-android-sdk")
```

在同一个文件里把JitPack加入仓库列表，并限定它只提供LiveKit需要的那一个组。LiveKit Android SDK要求在Google和Maven Central之外再配置JitPack，因为它的音频路由库`com.github.davidliu:audioswitch`只发布在那里；缺少这个仓库时，Gradle会报`Could not find com.github.davidliu:audioswitch`并停止：

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://jitpack.io")
            content { includeGroup("com.github.davidliu") }
        }
    }
}
```

复合构建用SDK自己的`settings.gradle.kts`解析SDK的模块，那个文件已经声明了同样的仓库；你的应用也要解析LiveKit的依赖，所以应用自己的文件同样需要它。

然后在应用模块的`build.gradle.kts`中添加依赖：

```kotlin
dependencies {
    implementation("com.onesay.sdk:onesay-control:0.2.3")
    implementation("com.onesay.sdk:onesay-rtc-core:0.2.3")
    implementation("com.onesay.sdk:onesay-rtc-android:0.2.3")
}
```

## 快速入门

### 使用标准LiveKit `Room` / `RoomScope`加入访客AI Agent通话

```kotlin
import com.onesay.sdk.control.generated.OneSayEnvironment
import com.onesay.sdk.rtc.android.OneSayTokenSource
import com.onesay.sdk.rtc.core.OneSayConsentStateMachine
import com.onesay.sdk.rtc.core.OneSayTokenSourceConfig

val consentStateMachine = OneSayConsentStateMachine()
val tokenSource = OneSayTokenSource(
    config = OneSayTokenSourceConfig.Guest(
        environment = OneSayEnvironment.Production,
        joinSecret = joinSecret,
        displayName = "Android User",
    ),
    consentStateMachine = consentStateMachine,
)

val credentials = tokenSource.fetchTokenResponse().getOrThrow()
// 直接将 credentials.serverUrl 与 credentials.participantToken 传入标准 RoomScope 或 Room.connect(...)
```

挂断时请调用`tokenSource.clearSecrets()`清空内存中的访客凭据，并为下一次通话创建新的`OneSayTokenSource`与`OneSayConsentStateMachine`。

### 硬件伴侣二维码配对（RFC 8628）

```kotlin
import com.onesay.sdk.control.OneSayAuthConfig
import com.onesay.sdk.control.OneSayControlClient
import com.onesay.sdk.control.OneSayControlConfig
import com.onesay.sdk.control.OneSayHardwarePairing
import com.onesay.sdk.control.generated.DevicePairingConfirmRequest
import com.onesay.sdk.control.generated.OneSayEnvironment

val parsed = OneSayHardwarePairing.parsePairingQrUrl(scannedQrUrl)
val control = OneSayControlClient(
    OneSayControlConfig(
        environment = OneSayEnvironment.Production,
        auth = OneSayAuthConfig.Bearer { fetchShortLivedUserToken() },
    ),
)

val lookup = control.lookupDevicePairing(parsed.userCode)
val claimed = control.claimDevicePairing(
    DevicePairingConfirmRequest(
        userCode = parsed.userCode,
        workspaceMode = "personal_default",
    ),
)
val devices = control.listMyDevices()
```

关键说明：

- **默认环境：** `OneSayEnvironment.Production`默认连接`https://api.onesay.com`。连接其他地域节点时请传入`OneSayEnvironment.Custom(baseUrl)`。
- **仅使用短期Token：** 移动应用切勿内嵌`osp_*`服务端API密钥。`OneSayControlClient`在构造时与每次`OneSayTokenProvider`返回时均会拒绝`osp_*`凭据。
- **服务端权威校验JWT过期：** SDK不在本地拿设备系统时钟比对JWT有效期。
- **音频控制权：** 切勿直接调用`android.media.AudioManager.setMode(...)`或接管蓝牙/扬声器路由；标准LiveKit `AudioSwitchHandler`独占管理Android语音路由与音频焦点。回声消除由WebRTC按LiveKit的设置完成。

### 端到端加密媒体：此版本不支持

请勿使用此版本进行E2EE媒体通话。SDK会在加入前拒绝：

- 设置`mediaEncryption = "e2ee"`时，`OneSayTokenSourceConfig.Authenticated`在获取Token这一步就会以不可重试的`sdk.rtc_encryption`错误失败，此时既没有请求Token，也没有准入任何房间连接。
- `OneSayControlClient`不会发出加密房间连接的请求：`createRTCConnection`和通用的`execute`方法在请求的`media_encryption`要求加密时，会以同样的错误失败。
- `OneSayE2EEKeyProvider`无法构造，构造时会抛出同样的错误。
- `OneSayE2ee.isSupported`为`false`。

未启用E2EE的通话不受影响。如需E2EE媒体通话，请使用OneSay JavaScript SDK。

包含Jetpack Compose `RoomScope`、麦克风前台服务与访客内容同意的完整步骤请阅读[快速入门](docs/QUICKSTART.zh-CN.md)。

## 验证范围说明

- 核心JVM模块（`:onesay-control`与`:onesay-rtc-core`，包含97条契约向量（79条同意确认摘要向量与18条HTTP幂等键向量）、RFC 8628配对、加入前202重试、同意状态机与E2EE媒体密钥控制器）已通过`gradle test --no-daemon`。
- Android库与Compose示例（`:onesay-rtc-android`与`:examples:agent-starter-android`）可以用`gradle assembleDebug`编译通过。构建需要配置了Android SDK Platform 35的`ANDROID_HOME`，以及[安装](#安装)一节列出的仓库：Google、Maven Central和JitPack。
- 尚未在Android真机上验证：麦克风前台服务、音频路由、蓝牙与回声消除只经过编译，没有在任何设备上运行过；自动化测试不覆盖这些。

## 示例

| 示例 | 说明 |
| --- | --- |
| [`examples/agent-starter-android`](examples/agent-starter-android/README.md) | Jetpack Compose示例应用，结合标准`RoomScope`、`rememberVoiceAssistant()`、`VoiceAssistantBarVisualizer`、访客内容同意、RFC 8628硬件配对与随通话启动和停止的`VoiceCallForegroundService` |

## 文档

- [快速入门：在Android上接入AI Agent通话与硬件配对](docs/QUICKSTART.zh-CN.md)
- [Jetpack Compose示例说明（英文）](examples/agent-starter-android/README.md)
- [OneSay开发者文档与API参考](https://developers.onesay.com/zh-CN/)
- [更新日志](CHANGELOG.zh-CN.md)

## 安全

请假定SDK、APK/AAB包体、协议及设备端处理的连接材料均可被不受信任的客户端观察和复现。客户端内的检查不授予任何权限，所有鉴权、用户同意、委托与额度检查均由OneSay服务端统一执行。

切勿在应用中嵌入平台或服务商密钥，也不要在日志中输出真实凭据。

报告安全漏洞请见[SECURITY.zh-CN.md](SECURITY.zh-CN.md)。

## 参与贡献

请见[CONTRIBUTING.zh-CN.md](CONTRIBUTING.zh-CN.md)。

## 联系方式

- SDK咨询：`sdk@onesay.com`
- 安全报告：`security@onesay.com`（见[SECURITY.zh-CN.md](SECURITY.zh-CN.md)）

## 许可证

OneSay自身源代码采用Apache License 2.0，详见[LICENSE](LICENSE)与[NOTICE](NOTICE)。

第三方软件包保留各自许可证（包括`io.livekit:livekit-android`），列于[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
