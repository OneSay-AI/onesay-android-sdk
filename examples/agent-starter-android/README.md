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
- A microphone foreground service (`VoiceCallForegroundService`, declared with
  `FOREGROUND_SERVICE_MICROPHONE`): the call screen starts it with
  `ContextCompat.startForegroundService(...)` in the Start click, while the app is visible and
  before the join's answer, and stops it when the join fails or the call ends (a hang-up, a
  disconnect, a connection error). LiveKit's own Android sample starts its service when its call
  screen opens and stops it when the call is over. When Android refuses
  `startForegroundService(...)`, the app does not end: the screen says so and the call goes on.
  When the service's own entry into the foreground is refused, the service stops itself; the
  screen does not show that, and what Android then does with the app has not been observed on a
  device. The stop is a command to the service, so that it has entered the foreground before it
  stops, and it names the start it belongs to, so that a stop delivered late leaves the next
  call's start alone; `stopService(...)` is the fallback.
- A run-time request for `POST_NOTIFICATIONS` on Android 13 and later that the call does not wait
  for: if it is refused, the service still runs.

## Audio Ownership

Do not configure `android.media.AudioManager` audio mode, Bluetooth SCO, speakerphone routing, or
audio focus manually. Stock LiveKit `AudioSwitchHandler` owns Android audio routing and audio
focus. Echo cancellation is WebRTC's, as LiveKit sets it up: the device's hardware echo canceller
only from Android 10 (API 29), WebRTC's software one below.

## Building in Android Studio

1. Open the repository root in Android Studio with Android SDK Platform 35 installed (or export
   `ANDROID_HOME` and run `gradle :examples:agent-starter-android:assembleDebug`). The build
   downloads its dependencies from Google, Maven Central and, for the one group
   `com.github.davidliu`, JitPack: LiveKit's Android SDK depends on
   `com.github.davidliu:audioswitch`, which is published on JitPack only. An app of your own that
   uses LiveKit's Android SDK needs the same repository in its `settings.gradle.kts`.
2. Grant microphone permission on launch.
3. Paste an anonymous guest call `join_secret` (Voice Call tab) or a short-lived user Bearer token
   and 6-character hardware code / QR URL (Hardware Pairing tab). Never embed `osp_*` server API
   keys in mobile applications.
