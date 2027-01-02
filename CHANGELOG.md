# Changelog

[English](CHANGELOG.md) | [简体中文](CHANGELOG.zh-CN.md)

## 0.2.3 (preview)

### Changed

- **Contract Protocol 12 is listed as served.** `SDK_CONTRACT_PROTOCOL` stays `5`, so the SDK's requests do not change by default. `OneSayContractProtocol.CURRENT` is now protocol 12: a client that passes it to `contractProtocol` asks for protocol 12 after the update. To stay on protocol 11, pass `OneSayContractProtocol.V11`.
- **New error code `OneSayErrorCode.DEVICE_TOOL_REVISION_STALE`** (`device_tool_revision_stale`, HTTP 409, not retryable). If your code lists every case of `OneSayErrorCode` or `OneSayContractProtocol` without `else`, add one, or the build stops.

## 0.2.2 (preview)

### Changed

- **Generated operation descriptors drive protocol header routing.** `OneSayOperationDescriptor` now carries `admitsRegistryDigest` and `isDevicePrincipal`, and `OneSayControlClient.DEVICE_PRINCIPAL_OPERATION_IDS` and `OneSayControlClient.CONTRACT_PROTOCOL_DECLARATION_OPERATION_IDS` are derived directly from `OneSayOperationRegistry.all` instead of hardcoded operation-ID sets. In the exported operation registry, `DEVICE_PRINCIPAL_OPERATION_IDS` adds `getDeviceAgentAvatar` and removes anonymous operations `createDevicePairingSession` and `pollDevicePairingSession`, while `CONTRACT_PROTOCOL_DECLARATION_OPERATION_IDS` adds `listDevices`, `getDevice`, `createDevicePairingSession`, and `pollDevicePairingSession`, so Contract Protocol 11 callers of `listDevices` and `getDevice` send `OneSay-Registry-Digest` and receive `DeviceSummary.callSetup`.
- **Generated models and spec updated for Contract Protocol 11.** `SERVED_CONTRACT_PROTOCOLS` is now 5 to 11, `CURRENT_CONTRACT_PROTOCOL` is 11, and provisional `OneSayContractProtocol.V12` (`served = false`) is added. `DeviceSummary` adds the optional property `lastFirmwareUpdate` (`last_firmware_update`).
- **Quickstart visitor content consent examples require an explicit press.** `docs/QUICKSTART.md` and `docs/QUICKSTART.zh-CN.md` now call `grantVisitorContentConsent` and `withdrawVisitorContentConsent` only inside Compose `Button(onClick = ...)` handlers, with guidance to send one request per press, never auto-retry in code even when an error is marked retryable, show Consent as unconfirmed rather than declined until confirmed, and show Consent as withdrawn only after the request succeeds.

### Known limits

- E2EE media calls remain unsupported in this release and are refused before the join with a non-retryable `sdk.rtc_encryption` error (`OneSayE2ee.isSupported` is `false`). Calls without E2EE are not affected; use the OneSay JavaScript SDK for E2EE media calls.
- Distributed as a pre-release multi-module GitHub source repository; not yet published to Maven Central.
- The Android library and the Compose starter are compiled and verified against a blank consumer project following the README; they have not run on a physical Android device.

## 0.2.1 (preview)

### Changed

- **E2EE media calls are refused before the join.** This release does not support E2EE media calls. With `mediaEncryption = "e2ee"`, the token fetch of `OneSayTokenSourceConfig.Authenticated` fails with a non-retryable `sdk.rtc_encryption` error before a token is requested or a Room connection is admitted. `OneSayControlClient` sends no request for an encrypted Room connection either (`createRTCConnection` and the generic `execute` methods fail with the same error), and `OneSayE2EEKeyProvider` cannot be constructed (`OneSayE2ee.isSupported` is `false`). Calls without E2EE are not affected. The E2EE entries below describe code that ships in this release and stays closed until a later one; use the OneSay JavaScript SDK for E2EE media calls.
- **E2EE media keys are read at join, with no polling.** `OneSayMediaKeyController` (`:onesay-rtc-core`) replaces `OneSayE2EEKeyPoller`: keys are read once before the join (`refresh()`, which fails the join closed) and again only on a server-origin LiveKit rotation notice (topic `onesay.e2ee.rotate`), a Room reconnect, or bounded self-healing after an E2EE failure or a track from a publisher without keys. The 15-second poll loop, its `pollIntervalMs` option, `start`/`stop`, and the scheduled sender-key activation are removed; no key decision reads the device clock. `OneSayMediaKeySink` adds `activateSenderKeyIndex` and is no longer a `fun interface`. `OneSayE2EEKeyProvider` now takes `roomId` and a `CoroutineScope`, provides `refresh()`, `observe(room)` and `dispose()`, and returns the local sender's active key index from `getLatestKeyIndex`.
- **Local tracks are published again after a sender key rotation.** LiveKit Android 2.31.0 reads the sender key index only when it creates a local track's frame cryptor and has no API to change it later, and the service moves every remaining participant to a new key generation when a participant leaves, is revoked or has its permissions reduced. When such a rotation changes the active index, `observe(room)` now calls `unpublishTrack(track, stopOnUnpublish = false)` for each unmuted local track and publishes it again with its original options, the pattern of upstream's own `LocalParticipant.republishTracks`, so participants who join later can decrypt it and a removed participant's earlier key no longer does. A muted track is published again when it is unmuted. A track that cannot be published again is reported through `failed` as a non-retryable `sdk.rtc_encryption` error. `observe(room, republishLocalTracks = false)` turns this off.
- **`DevicePairingStartRequest.gatewayHost` can be null.** Its type is now `String?` with the default `null`; it was `String`. Kotlin code that reads the property as a `String` must handle `null`.
- **Generated models and spec updated for Contract Protocols 9 and 10.** `SERVED_CONTRACT_PROTOCOLS` is now 5 to 10 and `CURRENT_CONTRACT_PROTOCOL` is 10. New optional properties: `DeviceSummary.callSetup`, `DevicePairingStartRequest.applicationType` and `DevicePairingLookupResource.applicationType`. No served Contract Protocol returns `DeviceSummary.callSetup` yet. New error codes: `acl_list_full`, `capacity_exceeded`, `no_active_turn`, `unsupported_content` (409), `memory_backend_unavailable`, `memory_config_invalid`, `memory_config_unsupported` (422) and `sandbox_not_configured` (503).

### Fixed

- **The Android modules compile.** The build now declares the JitPack repository beside Google and Maven Central, limited to the group `com.github.davidliu`. LiveKit's Android SDK depends on `com.github.davidliu:audioswitch`, which is published on JitPack only; 0.2.0 did not declare it, so `:onesay-rtc-android` and the starter stopped with `Could not find com.github.davidliu:audioswitch` while the two JVM modules built. An app that includes the SDK needs the same repository in its own `settings.gradle.kts`; the README and the quickstart now show the block and say why. With 0.2.0, add the same `maven { ... }` block to the clone's `settings.gradle.kts` as well.
- **The starter runs its microphone foreground service.** The call screen now starts `VoiceCallForegroundService` with `ContextCompat.startForegroundService(...)` when the user starts a call, while the app is visible, and stops it when the join fails or the call ends, the way LiveKit's own Android sample runs its service around the call. When Android refuses `startForegroundService(...)`, the app does not end: the screen says so and the call goes on. In 0.2.0 the service was declared and implemented and nothing started it; an app in the background without a running foreground service loses the microphone on Android 9 and later. The starter also asks for `POST_NOTIFICATIONS` on Android 13 and later without making the call wait.
- **The documents say who owns echo cancellation, and what is verified.** Audio routing and audio focus are LiveKit's `AudioSwitchHandler`; echo cancellation is WebRTC's, as LiveKit sets it up, and uses the device's hardware echo canceller only from Android 10 (API 29). Earlier texts credited `AudioSwitchHandler` with hardware echo cancellation. The README now states its verification scope plainly: the Android library and the starter compile, and nothing has run on a physical Android device.
- **Generation-based E2EE keys are installed.** For Contract Protocol 7 responses (`key_model: "generation"` with `current_key`), the SDK read only `keys`, installed nothing and reported success. It now installs every receiver's `current_key` and then the local sender's, and a response whose entries lack a valid `current_key` fails closed with an `sdk.rtc_encryption` error.
- **E2EE frame keys match the other SDKs.** The default `BaseKeyProvider` of `OneSayE2EEKeyProvider` now sets `keyDerivationAlgorithm = FrameCryptorKeyDerivationAlgorithm.HKDF`, so frame keys match the JavaScript, Swift, Go and C++ SDKs. Earlier builds used LiveKit Android's default PBKDF2, so in a mixed E2EE call participants on different SDKs could not decrypt each other's media. The salt stays LiveKit's default; a `baseKeyProvider` you pass yourself must also use HKDF. Data packets stay unencrypted (`E2EEManager.dataChannelEncryptionEnabled` stays off), like the JavaScript SDK. A 0.2.1 client and a 0.2.0 client of this SDK cannot decrypt each other: update every Android participant of an E2EE call together.
- **Error messages carry no response text.** When a Control API response cannot be decoded, the `sdk.response_invalid` error now has a fixed message with only the decoder's exception class and no chained cause. The decoder's own message quotes the response body, which for `getRTCMediaKeys` holds key material. `OneSayCanonicalJson.encodeJsonString` no longer quotes its malformed input either.

### Known limits

- E2EE media calls are not supported in this release: the SDK refuses them before the join. The Android library and the starter are compiled and have not run on a physical Android device.
- Publishing a local track again after a sender key rotation is visible to subscribers: the track leaves and comes back under a new track SID, with a short media gap. A muted track keeps the previous generation's key until it is unmuted and published again.

## 0.2.0 (preview)

### Changed

- **Device mode defaults to the Agent profile `call`.** `OneSayTokenSourceConfig.Device` no longer requires `agentProfile`: it defaults to `OneSayTokenSourceConfig.DEFAULT_DEVICE_AGENT_PROFILE`, `call`, the Environment's realtime AI Agent and the one Agent profile OneSay offers. The service refuses any other profile with 404 `resource_not_found` (`details.resource` is `agent_profile`) before it creates anything.
- **Generated OpenAPI spec and models updated for Contract Protocols 5–8.** Regenerated `OneSayGeneratedSpec.kt` and `OneSayGeneratedModels.kt` with served Contract Protocols `[5, 6, 7, 8]`, `getRTCMediaKeys` protocol declaration support, published Agent Profile error codes and grants, and generation-based `RTCMediaKeysResource` (`key_model`, `current_key`, nullable `keys` and `expires_at`) DTO updates.
- **Null-safe E2EE key poller handling and stamped `0.2.0` artifacts.** `OneSayE2EEKeyPoller` now safely handles nullable `keys` lists in generation-based `RTCMediaKeysResource` responses, and exported Gradle `gradle.properties` stamps `version=0.2.0`.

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
