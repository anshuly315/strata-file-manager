# Strata

An original Android file manager: power-user tools, a deep skin engine, and root, Shizuku and Wireless ADB access.

## Status

Milestone 1 (skeleton):

- Browse internal storage, with breadcrumbs, sort, filter and hidden files
- Copy, move, rename, delete, new file and folder, with progress, cancel and a conflict prompt
- Skin engine with 11 built-in skins, plus import and export of skin files (JSON)

Next: tabs and dual pane, operation queue service, trash, elevated access, storage cleanup, archives, network.

## Modules

| Module | What it holds |
| --- | --- |
| `core/vfs` | Virtual file system interface, local provider, copy/move/delete engine. Pure Kotlin. |
| `core/skin` | Skin data model, JSON format, colour and contrast maths, built-in skins. Pure Kotlin. |
| `app` | The Android app (Jetpack Compose, Material 3). |

## Build

Needs JDK 17+ and the Android SDK (API 37).

```
./gradlew :app:assembleDebug     # debug APK in app/build/outputs/apk/debug
./gradlew test                   # unit tests
./gradlew -PjvmOnly=true test    # core module tests only, no Android SDK needed
```

Every push to `main` builds a debug APK on GitHub Actions; download it from the run's Artifacts.

## Skins

A skin is one JSON file. Export any skin from the Skins screen to see every key, edit it, and import it back.
The Pastel and Arctic skins use the Catppuccin and Nord colour palettes (both MIT licensed).
