# PunchTimer

Android interval timer for boxing / HIIT / Tabata that **controls your music**:
auto pause/resume between work and rest phases, volume ducking during audio cues.

Kotlin · Jetpack Compose · Hilt. Roadmap and architecture: [`docs/MASTER_PLAN.md`](docs/MASTER_PLAN.md).

## Build

Requirements: JDK 17+ and an Android SDK with platform 35. Point
`local.properties` at the SDK (not committed):

    sdk.dir=/path/to/android-sdk

Commands:

    ./gradlew assembleDebug        # debug APK -> app/build/outputs/apk/debug/
    ./gradlew testDebugUnitTest    # JVM unit tests
    ./gradlew ktlintCheck detekt   # static analysis (ktlintFormat auto-fixes style)

CI (GitHub Actions) runs all three on every PR and uploads the debug APK as
the `punchtimer-debug` artifact.
