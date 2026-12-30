# Stored

Local-only, encrypted password vault for Android. No account, no cloud, no `INTERNET` permission.

- Product, tech, security and git rules: `.kiro/steering/`
- Specs (requirements, design, tasks): `.kiro/specs/`
- Design canvas (icon and UI): https://claude.ai/artifact/11w5GYuEqXFqSUtV1wp5wU

## Build locally (Windows)

Requirements: JDK 17 or newer and the Android SDK (Android Studio installs it). Gradle downloads
missing SDK platforms itself when the licenses in the SDK folder are accepted.

```bat
set JAVA_HOME=C:\Program Files\Java\jdk-21.0.10
gradlew.bat assembleDebug testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

`local.properties` (not committed) points Gradle at the SDK:

```properties
sdk.dir=C\:/Users/<you>/AppData/Local/Android/Sdk
```

### Local build check (task 5.2, 2026-12-16)

On the team's Windows laptop, where some `.exe` files are blocked by IT policy, a full local build
worked: Gradle 9.6.0 on JDK 21, `aapt2` from the Gradle cache, Kotlin 2.5.0 compilation and unit tests.
No `android.aapt2FromMavenOverride` was needed. If `aapt2.exe` is ever blocked, add this line to
`gradle.properties` on that machine only (do not commit it):

```properties
android.aapt2FromMavenOverride=C:/Users/<you>/AppData/Local/Android/Sdk/build-tools/37.0.0/aapt2.exe
```

GitHub Actions remains the fallback: the `workflow_dispatch` build publishes a debug APK artifact (task 5.7).
