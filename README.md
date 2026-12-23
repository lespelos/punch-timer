# PunchTimer

Android interval timer for boxing / HIIT / Tabata that **controls your music**.

> **Status:** pre-1.0, in internal testing on Google Play. Not publicly available yet.

## Features

- **Auto pause/resume:** your music (Spotify, Deezer, …) pauses during rest and resumes when work starts, or the other way round.
- **Ducking:** music volume dips briefly under the round warning, gong and transition beeps.
- **Background-safe timer:** foreground service with drift-free timing that keeps running with the screen locked.
- **Call handling:** the workout auto-pauses during a phone call.
- Configurable rounds, work/rest/prep durations, warning offset, light/dark theme.

Kotlin · Jetpack Compose · Hilt. Roadmap, architecture and decision log:
[`docs/MASTER_PLAN.md`](docs/MASTER_PLAN.md).

## Build

Requirements: JDK 21 and an Android SDK with platform 37. Point
`local.properties` at the SDK (never committed):

    sdk.dir=/path/to/android-sdk

Commands:

    ./gradlew assembleDebug        # debug APK -> app/build/outputs/apk/debug/
    ./gradlew testDebugUnitTest    # JVM unit tests
    ./gradlew ktlintCheck detekt   # static analysis (ktlintFormat auto-fixes style)

CI (GitHub Actions) runs all three on every PR and posts a link to an installable
APK as a PR comment. It installs as "PunchTimer Dev", next to the Play version. Pushing a `v*` tag builds a signed bundle and
publishes it to the Play internal testing track.

## Contributing & security

Issues are welcome. See [`CONTRIBUTING.md`](CONTRIBUTING.md). Please report
vulnerabilities privately as described in [`SECURITY.md`](SECURITY.md).

## License

**All rights reserved.** This is source-available, not open source. The code is
public so you can read it, but you may not reuse, redistribute or publish it.
The "PunchTimer" name and icon are not licensed for any use. See [`LICENSE`](LICENSE).
