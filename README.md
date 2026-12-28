<picture><source media="(prefers-color-scheme: dark) and (max-width: 600px)" srcset="assets/banner-dark-640.png"><source media="(prefers-color-scheme: light) and (max-width: 600px)" srcset="assets/banner-light-640.png"><source media="(prefers-color-scheme: dark)" srcset="assets/banner-dark-1280.png"><img alt="OneSay Android SDK: realtime voice for Android and Kotlin apps" src="assets/banner-light-1280.png" width="100%"></picture>

# OneSay Android SDK

Add OneSay realtime voice and hardware companion workflows to Android and Kotlin applications: OpenAPI-generated Control API contracts, pre-join `ConfigurableTokenSource` composition with unmodified upstream LiveKit Android `Room` and `RoomScope`, visitor content consent, and RFC 8628 hardware pairing in Kotlin.

**Preview** · Kotlin 2.1 · Android API 24+ / JVM 11+ · [English](README.md) | [简体中文](README.zh-CN.md)

> APIs may change while this SDK is in preview.

## Features

| Capability | Summary |
| --- | --- |
| LiveKit `TokenSource` bridge | `OneSayTokenSource` implements upstream `io.livekit.android.token.ConfigurableTokenSource` and plugs straight into stock `Room`, `Session`, and Jetpack Compose `RoomScope` without wrapping or hiding native media APIs |
| Pre-join admission modes | Guest call links (`POST /v1/agent-calls/join` with automatic in-memory `rejoin_secret` rotation), authenticated Room admission (`POST /v1/rtc/connections` with HTTP 202 preparation retry), and device-initiated calls (`POST /v1/devices/{deviceId}/agent-calls`) |
| Stock Android audio routing | LiveKit's `AudioSwitchHandler` remains the sole owner of `MODE_IN_COMMUNICATION`, audio focus, and Bluetooth/headset/speaker routing. Echo cancellation is WebRTC's, as LiveKit sets it up: the device's hardware echo canceller only from Android 10 (API 29), WebRTC's software one below |
| Visitor content consent | Monotonic `(state, epoch)` `OneSayConsentStateMachine` (`StateFlow`), non-intrusive `OneSayConsentObserver` for stock `Room`, and direct-seat grant and withdraw helpers |
| E2EE media calls | Not supported in this release: the SDK refuses them before the join with a non-retryable `sdk.rtc_encryption` error; no token is requested and no Room connection is admitted (`OneSayE2ee`) |
| Hardware companion pairing | RFC 8628 QR URL parser and Crockford Base32 normalization (`OneSayHardwarePairing`), `lookupDevicePairing`, `claimDevicePairing`, and `listMyDevices` |
| Microphone foreground service starter | The Jetpack Compose starter app declares `FOREGROUND_SERVICE_MICROPHONE` and `POST_NOTIFICATIONS`, starts its foreground service when the user starts a call, stops it when the join fails or the call ends, and asks for the notification permission at run time without making the call wait |

## Architecture

| Module | Target | Purpose |
| --- | --- | --- |
| `:onesay-control` | Kotlin JVM (Android API 24+ & JVM 11+) | Generated OpenAPI 3.1 contract descriptors and DTOs (`com.onesay.sdk.control.generated`), `OneSayControlClient`, `OneSayException`, `OneSayCanonicalJson`, `OneSayIdempotency`, `OneSayHttpTransport`, and `OneSayHardwarePairing` |
| `:onesay-rtc-core` | Kotlin JVM (Android API 24+ & JVM 11+) | Platform-independent `OneSayTokenSourceCore`, monotonic `OneSayConsentStateMachine` (`StateFlow`), and `OneSayE2ee`, which refuses E2EE media calls in this release |
| `:onesay-rtc-android` | Android Library (`minSdk 24`) | Thin bridge implementing upstream `io.livekit.android.token.ConfigurableTokenSource` and `OneSayConsentObserver` against unmodified `io.livekit:livekit-android:2.31.0` |
| `examples/agent-starter-android` | Jetpack Compose App | Reference app combining stock `RoomScope`, `rememberVoiceAssistant()`, `VoiceAssistantBarVisualizer`, visitor content consent, RFC 8628 hardware pairing, and `VoiceCallForegroundService` |

## Requirements

- **JDK 11 or later** and **Gradle 8.13** (or Android Studio with Android Gradle Plugin 8.7.3 and Kotlin 2.1.10).
- **Android API 24+ (`minSdk 24`, `compileSdk 35`)** for `:onesay-rtc-android` and `examples/agent-starter-android` (requires `ANDROID_HOME` or `ANDROID_SDK_ROOT` configured). Core JVM modules (`:onesay-control` and `:onesay-rtc-core`) build and test without the Android SDK installed.
- **Upstream LiveKit Android SDK:** `:onesay-rtc-android` depends on `io.livekit:livekit-android:2.31.0`, and the Compose starter uses `io.livekit:livekit-android-compose-components:2.4.2`, both from Maven Central.
- **JitPack for one LiveKit dependency:** LiveKit's Android SDK depends on `com.github.davidliu:audioswitch`, which is published on JitPack only, so every build that resolves the Android modules needs the JitPack repository (see [Installation](#installation)).
- **OneSay account and project.** Defaults to `OneSayEnvironment.Production` (`https://api.onesay.com`). Pass `OneSayEnvironment.Custom(baseUrl)` for another regional node; realtime SFU URLs come dynamically from pre-join admission.

## Installation

Version `v0.2.1` is distributed as a pre-release multi-module source repository on GitHub (not yet published to Maven Central). Clone tag `v0.2.1` over HTTPS and include it in your Android project via Gradle composite builds:

```bash
git clone --branch v0.2.1 https://github.com/OneSay-AI/onesay-android-sdk.git
```

In your app's `settings.gradle.kts`:

```kotlin
includeBuild("../onesay-android-sdk")
```

In the same file, add JitPack to your repositories, limited to the one group LiveKit needs from it. LiveKit's Android SDK asks for JitPack beside Google and Maven Central because its audio routing library, `com.github.davidliu:audioswitch`, is published there only; without it Gradle stops with `Could not find com.github.davidliu:audioswitch`:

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

A composite build resolves the SDK's own modules with the SDK's `settings.gradle.kts`, which declares the same repository; your app's file needs it because your app resolves LiveKit's dependencies too.

Then declare module dependencies in your app's `build.gradle.kts`:

```kotlin
dependencies {
    implementation("com.onesay.sdk:onesay-control:0.2.1")
    implementation("com.onesay.sdk:onesay-rtc-core:0.2.1")
    implementation("com.onesay.sdk:onesay-rtc-android:0.2.1")
}
```

## Quick start

### Guest AI Agent call with stock LiveKit `Room` / `RoomScope`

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
// Pass credentials.serverUrl and credentials.participantToken directly to stock RoomScope or Room.connect(...)
```

On hangup, zeroize in-memory guest secrets (`tokenSource.clearSecrets()`) and create a fresh `OneSayTokenSource` and `OneSayConsentStateMachine` for the next call.

### Hardware companion QR pairing (RFC 8628)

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

Key notes:

- **Default environment:** `OneSayEnvironment.Production` targets `https://api.onesay.com`. Pass `OneSayEnvironment.Custom(baseUrl)` for another regional node.
- **Short-lived tokens only:** Mobile apps must never embed `osp_*` server API keys. `OneSayControlClient` rejects `osp_*` values both at construction time and whenever returned by `OneSayTokenProvider`.
- **Server-authoritative JWT expiry:** The SDK never compares JWT lifetimes against the local device wall clock.
- **Audio ownership:** Do not call `android.media.AudioManager.setMode(...)` or override Bluetooth/speaker routing directly; stock LiveKit `AudioSwitchHandler` owns Android voice audio routing and audio focus. Echo cancellation is WebRTC's, as LiveKit sets it up.

### End-to-end encrypted media: not supported in this release

Do not use this release for E2EE media calls. The SDK refuses them before the join:

- With `mediaEncryption = "e2ee"`, the token fetch of `OneSayTokenSourceConfig.Authenticated` fails with a non-retryable `sdk.rtc_encryption` error. No token is requested and no Room connection is admitted.
- `OneSayControlClient` sends no request for an encrypted Room connection: `createRTCConnection` and the generic `execute` methods fail with the same error when the request's `media_encryption` asks for encryption.
- `OneSayE2EEKeyProvider` cannot be constructed; it throws the same error.
- `OneSayE2ee.isSupported` is `false`.

Calls without E2EE are not affected. For E2EE media calls, use the OneSay JavaScript SDK.

For a full walkthrough including Jetpack Compose `RoomScope`, the microphone foreground service, and visitor content consent, see the [Quickstart](docs/QUICKSTART.md).

## Verification scope

- Core JVM modules (`:onesay-control` and `:onesay-rtc-core`, including 97 conformance vectors — 79 consent-confirmation digest vectors and 18 HTTP idempotency vectors — RFC 8628 pairing, token source preparation retries, consent state machine, and the E2EE media-key controller) compile and pass `gradle test --no-daemon`.
- The Android library and the Compose starter (`:onesay-rtc-android` and `:examples:agent-starter-android`) compile with `gradle assembleDebug`. The build needs `ANDROID_HOME` with Android SDK Platform 35 and the repositories under [Installation](#installation): Google, Maven Central and JitPack.
- Not verified on a physical Android device: the microphone foreground service, audio routing, Bluetooth and echo cancellation are compiled and have never run on a device. The automated tests do not cover them.

## Examples

| Example | Shows |
| --- | --- |
| [`examples/agent-starter-android`](examples/agent-starter-android/README.md) | Jetpack Compose starter app combining stock `RoomScope`, `rememberVoiceAssistant()`, `VoiceAssistantBarVisualizer`, visitor content consent, RFC 8628 hardware pairing, and `VoiceCallForegroundService`, started and stopped with the call |

## Documentation

- [Quickstart: AI Agent call and hardware pairing on Android](docs/QUICKSTART.md)
- [Jetpack Compose starter example](examples/agent-starter-android/README.md)
- [OneSay Developer Portal & API Reference](https://developers.onesay.com)
- [Changelog](CHANGELOG.md)

## Security

Assume the SDK, APK/AAB package, protocols, and any connection material handled on device can be inspected and reproduced by untrusted clients. Client-side checks grant no authority; OneSay enforces all authorization, consent, delegation, and quota checks on the server.

Never embed platform or provider secrets in an application, and never log real credentials.

To report a vulnerability, see [SECURITY.md](SECURITY.md).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## Contact

- SDK questions: `sdk@onesay.com`
- Security reports: `security@onesay.com` (see [SECURITY.md](SECURITY.md))

## License

OneSay's own source code is licensed under the Apache License 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

Third-party packages retain their own licenses (including `io.livekit:livekit-android`) and are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
