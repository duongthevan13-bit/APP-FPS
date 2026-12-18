# Gaming Space — Part 1

Target device profile: Redmi 14C / HyperOS 3 / Android 16.

## Included in this part

- Standalone Kotlin Android app (package `com.gamespace.redmi14c`).
- Launcher-app discovery using an Android package-visibility query; no `QUERY_ALL_PACKAGES` permission.
- User-managed Game Dock list with launch and remove actions.
- User-started edge handle overlay and a compact floating Game Dock panel.
- Overlay start/stop and cleanup through a foreground service.
- No root, Shizuku, Accessibility automation, game-memory access, macros, or game-data modification.

## Build requirements

- JDK 17
- Gradle 8.13
- Android SDK Platform 36 and Build Tools 36.0.0
- Android Gradle Plugin 8.13.2

From this directory, run:

```bash
gradle :app:assembleDebug --no-daemon
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`.

The included GitHub Actions workflow installs JDK 17, Android SDK 36, and Gradle 8.13, then builds and uploads the debug APK as an artifact.

## Important runtime note

The edge panel requires the user to grant Android's "Display over other apps" permission. On Android 13+, the app also requests notification permission for its ongoing foreground-service notification. Some games may hide or disallow overlays; the app does not attempt to bypass those restrictions.

The foreground service uses Android's `specialUse` type for the explicitly user-enabled overlay. Google Play distribution requires declaring and justifying foreground-service types in Play Console. This source package is intended first for controlled sideload testing.
