# Contributing

[English](CONTRIBUTING.md) | [简体中文](CONTRIBUTING.zh-CN.md)

Issues are welcome. During the preview:

- **Issues:** include the steps to reproduce, the SDK version, your Kotlin / Gradle / Android Gradle Plugin versions, Android API level, and the `OneSayException` error code.
- **Pull requests to the SDK core are not merged during 0.x.** Describe the problem or need in an issue; OneSay implements it and ships it in a later release.
- **Keep upstream LiveKit unmodified.** `:onesay-rtc-android` composes stock `io.livekit:livekit-android` directly without wrapping `Room` or `Session` and without mutating `android.media.AudioManager`.
- **Sign your commits.** Any contribution must carry the Developer Certificate of Origin, with `git commit -s`, stating that you have the right to submit it. Contributions are under the Apache License 2.0.
- **Never attach credentials or tokens** to an issue or a log. Report a security problem privately, as [SECURITY.md](SECURITY.md) says.
