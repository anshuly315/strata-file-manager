# Strata

An Android file manager: power-user tools, a deep skin engine with glass and motion, and root, Shizuku and Wireless ADB access.

## Status

Milestone 1 (skeleton):

- Browse internal storage, with breadcrumbs, sort, filter and hidden files
- Copy, move, rename, delete, new file and folder, with progress, cancel and a conflict prompt
- Skin engine with 13 built-in skins, plus import and export of skin files (JSON)
- Glass skins (Android 13+) and motion: folder and screen transitions, list motion, press feedback, a sliding tab pill
- 12 bundled fonts, five icon sets, badge styles and icon shapes, and an accent colour: set by each skin, or by you for every skin under "Make it yours" on the Skins screen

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

Each skin also says how it moves (`motion`: still, smooth or springy, and a speed) and, for glass skins, how its
glass looks (`glass`: blur, frost, tint, colour strength, grain, shine, rim and refraction). The Skins screen can
overrule the motion for every skin.

## Credits and licence

Strata is free software under the [GNU GPL 3.0](LICENSE).

The glass surface, the sliding tab pill, the press feel and the screen transitions (`app/.../glass`,
`app/.../motion`) come from [Lede](https://github.com/anshuly315/Lede) (GPL 3.0), which grew out of
[Brief You](https://github.com/Humorist2601/BriefYou) and [Read You](https://github.com/ReadYouApp/ReadYou).
Lede's glass was ported from [SimpMusic](https://github.com/maxrave-dev/SimpMusic) (GPL 3.0) and is drawn with
Kyant's [backdrop](https://github.com/Kyant0/AndroidLiquidGlass) library (Apache 2.0). Each of those files says
where it came from and what changed.

The bundled fonts (`app/src/main/res/font`) are the ones Lede ships, each under the SIL Open Font License 1.1
(`app/src/main/assets/licenses/fonts-OFL.txt`). The file icons are Google's Material icons (Apache 2.0).

Also used: [libsu](https://github.com/topjohnwu/libsu) and [Shizuku](https://github.com/RikkaApps/Shizuku-API)
for elevated access, and [libadb-android](https://github.com/MuntashirAkon/libadb-android) for wireless
debugging.
