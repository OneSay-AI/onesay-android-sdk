# OneSay Android Agent Starter

Jetpack Compose voice agent and RFC 8628 hardware companion starter app modeled directly on
`livekit-examples/agent-starter-android`.

## What This Example Demonstrates

- Direct composition with unmodified upstream `io.livekit:livekit-android:2.31.0` and
  `io.livekit:livekit-android-compose-components:2.4.2` (`RoomScope`, `rememberVoiceAssistant()`,
  `VoiceAssistantBarVisualizer`).
- Pre-join admission via `OneSayTokenSource` (`ConfigurableTokenSource`) with configurable
  `OneSayEnvironment` (`OneSayEnvironment.Production` by default, or
  `OneSayEnvironment.Custom(baseUrl)` for regional deployments).
- Clean secret lifecycle: calls `tokenSource.clearSecrets()` on hangup, server disconnect, or
  connection error, and constructs a fresh `OneSayTokenSource` + `OneSayConsentStateMachine` for
  the next call.
- Non-intrusive visitor conversation content consent observation via `OneSayConsentObserver`.
- RFC 8628 60-second hardware companion pairing (`OneSayHardwarePairing`, `lookupDevicePairing`,
  `claimDevicePairing`, and `listMyDevices`).
- Android 14+ microphone foreground service manifest declarations (`FOREGROUND_SERVICE_MICROPHONE`
  and `POST_NOTIFICATIONS`) with `ServiceCompat.startForeground(...)`.

## Audio Ownership

Do not configure `android.media.AudioManager` audio mode, Bluetooth SCO, speakerphone routing, or
audio focus manually. Stock LiveKit `AudioSwitchHandler` owns Android audio routing and hardware
acoustic echo cancellation (`VOICE_COMMUNICATION`).

## Building in Android Studio

1. Open the repository root in Android Studio with Android SDK Platform 35 installed (or export
   `ANDROID_HOME` and run `gradle :examples:agent-starter-android:assembleDebug`).
2. Grant microphone permission on launch.
3. Paste an anonymous guest call `join_secret` (Voice Call tab) or a short-lived user Bearer token
   and 6-character hardware code / QR URL (Hardware Pairing tab). Never embed `osp_*` server API
   keys in mobile applications.
