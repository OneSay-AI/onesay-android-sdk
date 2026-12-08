# Changelog

[English](CHANGELOG.md) | [简体中文](CHANGELOG.zh-CN.md)

## 0.1.0 (preview)

The initial preview release of OneSay Android SDK (`onesay-android-sdk`). APIs may change during 0.x.

### Added

- **`:onesay-control` (Kotlin JVM / Android API 24+):** Deterministic OpenAPI 3.1 generated contract descriptors and serializable DTOs (`com.onesay.sdk.control.generated`), `OneSayControlClient`, `OneSayException`, `OneSayCanonicalJson`, `OneSayIdempotency`, bounded `OneSayHttpTransport` (64 KiB response limit), and RFC 8628 hardware companion pairing (`OneSayHardwarePairing`, `lookupDevicePairing`, `claimDevicePairing`, `listMyDevices`).
- **`:onesay-rtc-core` (Kotlin JVM / Android API 24+):** Platform-independent `OneSayTokenSourceCore` supporting guest call links, authenticated Room admission (with HTTP 202 preparation retry), and device-initiated calls; monotonic `(state, epoch)` `OneSayConsentStateMachine` (`StateFlow`); and opt-in `OneSayE2EEKeyPoller`.
- **`:onesay-rtc-android` (Android Library, `minSdk 24`):** Thin bridge implementing upstream `io.livekit.android.token.ConfigurableTokenSource` (`OneSayTokenSource`), non-intrusive `OneSayConsentObserver`, and opt-in `OneSayE2EEKeyProvider` against unmodified `io.livekit:livekit-android:2.31.0`.
- **Jetpack Compose starter example (`examples/agent-starter-android`):** Reference app combining stock `RoomScope`, `rememberVoiceAssistant()`, `VoiceAssistantBarVisualizer`, visitor content consent, RFC 8628 hardware pairing, and Android 14+ `VoiceCallForegroundService`.

### Known limits

- Distributed as a pre-release multi-module GitHub source repository; not yet published to Maven Central.
- Core JVM modules (`:onesay-control` and `:onesay-rtc-core`) and conformance suites are verified with `gradle test --no-daemon`. Building `:onesay-rtc-android` and `:examples:agent-starter-android` requires `ANDROID_HOME` (Android SDK Platform 35), and live foreground service / hardware AEC behavior requires a physical Android device.
- Legacy non-LiveKit Task WebSocket binary dictation is intentionally excluded from the mobile SDK core.
