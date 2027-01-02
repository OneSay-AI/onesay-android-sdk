# Quickstart: AI Agent call and hardware pairing on Android

[English](QUICKSTART.md) | [简体中文](QUICKSTART.zh-CN.md)

Connect an Android app to a OneSay AI Agent voice call using unmodified LiveKit Android `Room` / `RoomScope`, observe and update visitor content consent, configure Android 14+ microphone foreground service permissions, and pair OneSay OS hardware via RFC 8628 QR codes.

## Prerequisites

- JDK 11+, Android Studio with Android SDK Platform 35 (`minSdk 24`), and Gradle 8.13.
- A OneSay account and project. Defaults to `OneSayEnvironment.Production` (`https://api.onesay.com`); pass `OneSayEnvironment.Custom(baseUrl)` for another regional node.
- For guest AI Agent calls: a 43-character `join_secret` minted by your backend or Agent Call Link.
- For authenticated Room calls and hardware pairing: a short-lived user bearer token returned by your token provider (never an `osp_*` server API key).

## 1. Include the SDK via Gradle composite build

Clone `v0.2.3` beside your Android project:

```bash
git clone --branch v0.2.3 https://github.com/OneSay-AI/onesay-android-sdk.git
```

Include the repository in your app's `settings.gradle.kts`, add JitPack for the one group LiveKit needs from it, and add the dependencies in `build.gradle.kts`:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // LiveKit's Android SDK depends on com.github.davidliu:audioswitch, published on JitPack only.
        maven {
            url = uri("https://jitpack.io")
            content { includeGroup("com.github.davidliu") }
        }
    }
}
includeBuild("../onesay-android-sdk")
```

Without JitPack, Gradle stops with `Could not find com.github.davidliu:audioswitch`. The SDK's own `settings.gradle.kts` declares the same repository for its modules; your app's file needs it because your app resolves LiveKit's dependencies too.

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("com.onesay.sdk:onesay-control:0.2.3")
    implementation("com.onesay.sdk:onesay-rtc-core:0.2.3")
    implementation("com.onesay.sdk:onesay-rtc-android:0.2.3")
    implementation("io.livekit:livekit-android-compose-components:2.4.2")
}
```

## 2. Declare the microphone permissions and run a foreground service

Declare `RECORD_AUDIO`, `INTERNET`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, and `FOREGROUND_SERVICE_MICROPHONE` in `AndroidManifest.xml`, and declare your call foreground service with `android:foregroundServiceType="microphone"` (see `examples/agent-starter-android/src/main/AndroidManifest.xml`).

Declaring the service does not run it. Start it with `ContextCompat.startForegroundService(...)` when the user starts the call, while your app is visible and after the microphone permission was granted. Do not wait for the join's answer: Android refuses a microphone foreground service that is started from the background. Stop it when the join fails and when the call ends, after it has entered the foreground: the starter sends the service a stop command and keeps `stopService(...)` as the fallback. On Android 13 and later, ask for `POST_NOTIFICATIONS` at run time without making the call wait. The starter's `VoiceCallScreen.kt`, `VoiceCallForegroundService.kt` and `MainActivity.kt` show all of it.

## 3. Join a guest AI Agent call

Create a `OneSayTokenSource`, fetch pre-join credentials, and pass `serverUrl` and `participantToken` straight into stock LiveKit `RoomScope` or `Room.connect(...)`:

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
// Connect stock LiveKit Room / RoomScope using credentials.serverUrl and credentials.participantToken
```

## 4. Observe and update visitor content consent

Attach `OneSayConsentObserver` to your stock LiveKit `Room` coroutine scope and trigger direct-seat updates through `tokenSource`:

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

// The visitor's own press sends one request; a failure is shown and never repeated by code.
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

**Only the visitor's own press gives or withdraws Consent.** Call the grant and withdraw methods only in the handler of that press: never at the join, on a reconnect, on a timer or in the background. One press sends one request. When it fails or no answer arrives, say that it is not confirmed and let the visitor press again; code never repeats it, even when the error is marked retryable. Until then, show Consent as unconfirmed, not as declined: the request may already have taken effect. Show Consent as withdrawn only after the request has succeeded.

## 5. End the call cleanly

Cancel the observer, disconnect the stock LiveKit `Room`, zeroize in-memory seat secrets, and allocate a fresh `OneSayTokenSource` + `OneSayConsentStateMachine` for the next call:

```kotlin
observerJob.cancel()
room.disconnect()
tokenSource.clearSecrets()
```

## 6. Hardware companion QR pairing (RFC 8628)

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

## 7. Run JVM unit and conformance tests

```bash
gradle test --no-daemon
```

With `ANDROID_HOME` configured, build the Android library and Compose starter app:

```bash
gradle assembleDebug test --no-daemon
```

## Troubleshooting

| Error / symptom | Meaning and action |
| --- | --- |
| `token_invalid` or `authentication_required` | A server `osp_*` API key or missing bearer token was supplied — return a short-lived user token from `OneSayAuthConfig.Bearer` |
| `grant_missing` (403) or `room_closed` (409) | Admission was refused or the Room closed — obtain fresh authorization instead of retrying |
| `pairing_code_invalid` (400) or `pairing_session_expired` (410) | The 6-character pairing code is invalid or expired — restart pairing on the hardware device |
| `device_already_claimed` (409) | The device is already bound to another owner — revoke or unbind it first |
| Audio echo or broken Bluetooth routing | Ensure your app does not call `android.media.AudioManager.setMode(...)`; let LiveKit's `AudioSwitchHandler` manage audio routing |

## Next

- [Jetpack Compose starter example](../examples/agent-starter-android/README.md)
- [OneSay Developer Portal & API Reference](https://developers.onesay.com)
- [OneSay Swift SDK](https://github.com/OneSay-AI/onesay-swift-sdk)
- [OneSay React Native SDK](https://github.com/OneSay-AI/onesay-react-native-sdk)
