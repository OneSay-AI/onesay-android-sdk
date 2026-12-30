# 快速入门：在Android上接入AI Agent通话与硬件配对

[English](QUICKSTART.md) | [简体中文](QUICKSTART.zh-CN.md)

在Android应用中通过未修改的LiveKit Android `Room` / `RoomScope`接入OneSay AI Agent语音通话，观察并更新访客内容同意，配置Android 14+麦克风前台服务权限，以及使用RFC 8628二维码配对OneSay OS硬件设备。

## 准备工作

- JDK 11+、安装Android SDK Platform 35（`minSdk 24`）的Android Studio以及Gradle 8.13。
- OneSay账号和项目。默认连接`OneSayEnvironment.Production`（`https://api.onesay.com`）；连接其他地域节点时传入`OneSayEnvironment.Custom(baseUrl)`。
- 访客AI Agent通话：由自有后端或通话链接签发的43位`join_secret`。
- 已认证房间通话与硬件配对：由Token提供器返回的短期用户Bearer Token（切勿使用`osp_*`服务端API密钥）。

## 1. 通过Gradle复合构建引入SDK

在Android项目旁克隆`v0.2.2`标签：

```bash
git clone --branch v0.2.2 https://github.com/OneSay-AI/onesay-android-sdk.git
```

在应用工程的`settings.gradle.kts`中引入仓库，为LiveKit需要的那一个组配置JitPack，并在`build.gradle.kts`中添加依赖：

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // LiveKit Android SDK依赖com.github.davidliu:audioswitch，这个库只发布在JitPack上。
        maven {
            url = uri("https://jitpack.io")
            content { includeGroup("com.github.davidliu") }
        }
    }
}
includeBuild("../onesay-android-sdk")
```

没有JitPack时，Gradle会报`Could not find com.github.davidliu:audioswitch`并停止。SDK自己的`settings.gradle.kts`已经为它的模块声明了同样的仓库；你的应用也要解析LiveKit的依赖，所以应用自己的文件同样需要它。

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("com.onesay.sdk:onesay-control:0.2.2")
    implementation("com.onesay.sdk:onesay-rtc-core:0.2.2")
    implementation("com.onesay.sdk:onesay-rtc-android:0.2.2")
    implementation("io.livekit:livekit-android-compose-components:2.4.2")
}
```

## 2. 声明麦克风权限并运行前台服务

在`AndroidManifest.xml`中声明`RECORD_AUDIO`、`INTERNET`、`POST_NOTIFICATIONS`、`FOREGROUND_SERVICE`与`FOREGROUND_SERVICE_MICROPHONE`，并将语音通话前台服务声明为`android:foregroundServiceType="microphone"`（参见`examples/agent-starter-android/src/main/AndroidManifest.xml`）。

只声明服务，它并不会运行。用户发起通话时，在应用可见且已获得麦克风权限的情况下，用`ContextCompat.startForegroundService(...)`启动它。不要等加入请求返回：Android不允许从后台启动麦克风前台服务。加入失败或通话结束时停止它，并且要等它进入前台之后再停：示例应用向服务发送停止命令，`stopService(...)`只作为后备。在Android 13及以上，运行时申请`POST_NOTIFICATIONS`，不要让通话等待结果。示例应用的`VoiceCallScreen.kt`、`VoiceCallForegroundService.kt`与`MainActivity.kt`演示了全部做法。

## 3. 加入访客AI Agent通话

创建`OneSayTokenSource`，拉取加入前凭据，并将`serverUrl`与`participantToken`直接传入标准LiveKit `RoomScope`或`Room.connect(...)`：

```kotlin
import com.onesay.sdk.control.generated.OneSayEnvironment
import com.onesay.sdk.rtc.android.OneSayConsentObserver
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
// 直接将 credentials.serverUrl 与 credentials.participantToken 传入标准 LiveKit RoomScope 或 Room.connect(...)
```

## 4. 观察与更新访客内容同意

将`OneSayConsentObserver`附加到标准LiveKit `Room`的协程作用域，并通过`tokenSource`执行直接席位更新：

```kotlin
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import com.onesay.sdk.control.OneSayException
import com.onesay.sdk.rtc.android.OneSayConsentObserver
import kotlinx.coroutines.launch

val observer = OneSayConsentObserver(consentStateMachine)
val observerJob = observer.observe(room, coroutineScope)

val scope = rememberCoroutineScope()

// 由访客自己按下，按一次只发一次请求；失败时告诉访客，代码不重发。
Button(onClick = {
    scope.launch {
        try {
            tokenSource.grantVisitorContentConsent(noticeVersion = "v1")
        } catch (e: OneSayException) {
            showMessage("We couldn't confirm your choice. Please press again.")
        }
    }
}) { Text("Allow") }
Button(onClick = {
    scope.launch {
        try {
            tokenSource.withdrawVisitorContentConsent()
        } catch (e: OneSayException) {
            showMessage("We couldn't confirm the withdrawal. Please press again.")
        }
    }
}) { Text("Withdraw") }
```

**只有访客自己按下，才能给出或撤回用户同意。** 授予和撤回方法只能在访客按下按钮的处理函数里调用，不能在加入、重连、定时器或后台调用。按一次只发一次请求。请求失败或没有收到答复时，告诉访客尚未确认，由访客再按一次；即使错误标记为可重试，也不要用代码自动重发。收到确认之前，状态应显示为“未确认”，不要显示为“未同意”，因为请求可能已经生效。只有撤回请求成功后，才能显示已撤回。

## 5. 干净结束通话

取消观察协程、断开标准LiveKit `Room`、清空内存中的席位凭据，并为下一次通话创建新的`OneSayTokenSource`与`OneSayConsentStateMachine`：

```kotlin
observerJob.cancel()
room.disconnect()
tokenSource.clearSecrets()
```

## 6. 硬件伴侣二维码配对（RFC 8628）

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

val preview = control.lookupDevicePairing(parsed.userCode)
val claimed = control.claimDevicePairing(
    DevicePairingConfirmRequest(
        userCode = parsed.userCode,
        workspaceMode = "personal_default",
    ),
)
val devices = control.listMyDevices()
```

## 7. 运行JVM单元与契约测试

```bash
gradle test --no-daemon
```

在配置`ANDROID_HOME`的环境下，可构建Android库与Compose示例应用：

```bash
gradle assembleDebug test --no-daemon
```

## 常见问题

| 错误 / 现象 | 含义与处理 |
| --- | --- |
| `token_invalid`或`authentication_required` | 传入了`osp_*`服务端密钥或缺少Bearer Token——请由`OneSayAuthConfig.Bearer`返回短期用户Token |
| `grant_missing`（403）或`room_closed`（409） | 准入被拒绝或房间已关闭——请先重新获取授权，不要直接重试 |
| `pairing_code_invalid`（400）或`pairing_session_expired`（410） | 6位配对码无效或已过期——请在硬件设备上重新发起配对 |
| `device_already_claimed`（409） | 设备已绑定其他所有者——需先解除绑定或撤销原设备 |
| 出现回声或蓝牙路由异常 | 请确保应用未手动调用`android.media.AudioManager.setMode(...)`，由LiveKit的`AudioSwitchHandler`统一接管音频路由 |

## 下一步

- [Jetpack Compose示例应用说明（英文）](../examples/agent-starter-android/README.md)
- [OneSay开发者文档与API参考](https://developers.onesay.com/zh-CN/)
- [OneSay Swift SDK](https://github.com/OneSay-AI/onesay-swift-sdk)
- [OneSay React Native SDK](https://github.com/OneSay-AI/onesay-react-native-sdk)
