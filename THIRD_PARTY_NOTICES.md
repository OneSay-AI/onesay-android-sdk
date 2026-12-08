# Third-party notices

This SDK's own source is licensed under Apache-2.0; see `LICENSE`. Its source includes no vendored third-party source code. Building the Gradle modules resolves the dependencies below from Maven Central and Google Maven under their own licenses. Applications that bundle them must keep their notices.

| Package | Version | License | Source |
| --- | --- | --- | --- |
| `io.livekit:livekit-android` (`:onesay-rtc-android`) | 2.31.0 | Apache-2.0 | https://github.com/livekit/client-sdk-android |
| `io.livekit:livekit-android-compose-components` (Compose starter example only) | 2.4.2 | Apache-2.0 | https://github.com/livekit/components-android |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core` | 1.10.1 | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | 1.8.0 | Apache-2.0 | https://github.com/Kotlin/kotlinx.serialization |
| `androidx.compose` / `androidx.core` / `androidx.activity` / `androidx.lifecycle` (Compose starter example only) | BOM 2025.02.00 | Apache-2.0 | https://github.com/androidx/androidx |
| `org.junit:junit-bom` (test only) | 5.11.4 | EPL-2.0 | https://github.com/junit-team/junit5 |

Transitive dependencies (including LiveKit's WebRTC Android native binaries) retain their own licenses as declared in their upstream POM metadata.
