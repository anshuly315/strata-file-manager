# How Strata is built

For anyone who wants to read or change the code. It describes the code as it is, not as it might become.

## Overview

| | |
|---|---|
| Language | Kotlin 2.5, about 85,000 lines |
| Screens | Jetpack Compose with Material 3, in one main activity |
| Background work | Kotlin coroutines, a foreground service, and `JobScheduler` for scheduled tasks |
| Build | Gradle with a version catalogue: [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) |
| Android | 11 (API 30) and newer; built against API 37.1, targets API 36 |

## Modules

```mermaid
flowchart TD
    app["app<br/>screens, services, elevated access"]
    vfs["core/vfs<br/>file systems, copy engine,<br/>archives, search"]
    net["core/net<br/>servers, clouds, sharing,<br/>encrypted folders"]
    skin["core/skin<br/>skins, colours, readability"]
    apk["core/apk<br/>APK and bundle readers"]
    app --> vfs
    app --> net
    app --> skin
    app --> apk
    net --> vfs
```

The four `core` modules don't use Android at all. They build and test on a plain JVM, without the Android SDK:

```
./gradlew -PjvmOnly=true test
```

Inside `app`, each package is one area: `browser` (folders and tabs), `home`, `tools` (viewers, analyser, apps), `net`
(connections and sharing), `ops` (the job queue and schedules), `elevated` and `adb` (privileged access), `skin`, `glass`,
`motion` and `feel` (looks), `settings`, `vault`, `signing`, `shell`, `widget` and `ai`.

There is no dependency-injection framework. Things that live as long as the app, such as `Operations`, `Elevated` and `Net`,
are Kotlin objects that hand out `StateFlow`s, and the screens collect them.

## One interface for every place

Everything that holds files implements
[`FileSystem`](../core/vfs/src/main/kotlin/app/strata/vfs/FileSystem.kt): list, stat, create, rename, move, delete, and open
for reading or writing. Phone storage, the elevated helper, FTP, SMB and Google Drive are all file systems, so the browser,
the search and the copy engine don't need to know where a file lives.

[`RoutingFileSystem`](../app/src/main/kotlin/app/strata/elevated/RoutingFileSystem.kt) decides who answers for a path:

```mermaid
flowchart TD
    start([A path is opened]) --> gate{"All files access<br/>allowed?"}
    gate -- no --> ask["Explain, then open<br/>Android's setting"]
    ask --> gate
    gate -- yes --> remote{"A saved server<br/>or cloud?"}
    remote -- yes --> net["That connection's<br/>file system"]
    remote -- no --> need{"Android/data, Android/obb<br/>or outside shared storage?"}
    need -- no --> local["LocalFileSystem"]
    need -- yes --> helper{"Helper connected?"}
    helper -- yes --> elevated["ElevatedFileSystem<br/>root, Shizuku or wireless debugging"]
    helper -- no --> local
```

**The Storage Access Framework** plays a small part. Strata uses *All files access* (`MANAGE_EXTERNAL_STORAGE`) for the
phone's own storage, because the framework is too slow and too limited for a file manager. It is used in two places:

- `SharedFolderFileSystem` opens a folder that another app, a USB drive or an SD card shares through Android's picker.
- `ServerDocuments` offers saved servers *to* Android's picker. It is off until switched on.

## File operations

[`Operations`](../app/src/main/kotlin/app/strata/ops/Operations.kt) is the queue, and
[`FileOperations`](../core/vfs/src/main/kotlin/app/strata/vfs/FileOperations.kt) does the work.

```mermaid
flowchart TD
    ask([Copy or move]) --> log["Noted in the transfer history"]
    log --> wait{"A free place, and no running<br/>job touches these files?"}
    wait -- no --> wait
    wait -- yes --> measure["Count files and bytes"]
    measure --> next{"Next item:<br/>name taken?"}
    next -- yes --> choice["Ask: replace,<br/>skip or keep both"]
    choice -- skip --> more
    choice -- "replace or keep both" --> fast
    next -- no --> fast{"Move on the<br/>same storage?"}
    fast -- yes --> rename["Rename, no copying"]
    fast -- no --> part["Write to a hidden part file"]
    part --> whole{"All bytes<br/>arrived?"}
    whole -- yes --> swap["Give it the real name;<br/>for a move, delete the source"]
    whole -- no --> keep["Old file untouched;<br/>the item is listed as failed"]
    rename --> more{"More items?"}
    swap --> more
    keep --> more
    more -- yes --> next
    more -- no --> done([History, undo list, message])
```

- **Jobs side by side.** Each copy, move and delete says which paths it touches. Up to four run at once if none of those
  paths overlap. Jobs that can't say what they touch run alone.
- **Staying alive.** `OperationService`, a foreground service, keeps the process running while there is work.
- **Pausing** stops the job but keeps the part file. Resuming skips the files that are already whole and continues the one
  that isn't.
- **Places that can't rename cheaply**, such as some clouds, don't use a part file. `FileSystem.keepsPartFiles` and
  `keepsOldUntilClosed` say how each place behaves, and an unfinished file is removed instead.

If you change this code, run the tests in `core/vfs` and add one for the case you had in mind. This is where a mistake costs
someone their files.

## Archives

[`Archives`](../core/vfs/src/main/kotlin/app/strata/vfs/Archives.kt) reads and writes the archive formats, with Zip4j, Apache
Commons Compress, XZ for Java, zstd-jni and unrar5j. ISO images are read by Strata's own code. An archive's list of names is
read without unpacking it, and paths inside are cleaned, so an entry such as `../../file` can't leave the target folder.
Plain ZIPs are packed on all processor cores.

## APKs

`core/apk` has its own readers for binary XML, resource tables, DEX class lists and split bundles, so an APK can be examined
without installing it. Google's `apksig` checks and makes signatures. Installing goes through Android's package installer,
which always asks first.

## Elevated access

One small helper process serves files over a binder interface,
[`IFileHelper`](../app/src/main/aidl/app/strata/elevated/IFileHelper.aidl). It can be started three ways, tried in this order:

1. **Root,** through libsu.
2. **Shizuku,** if it is installed and has given permission.
3. **Wireless debugging:** Strata pairs with the phone's own debugging service and starts the helper as the shell user.

`HelperProvider`, where the third kind reports for duty, needs a permission ordinary apps can't hold, and also checks that
the caller is root or shell. The whole feature sits behind a switch that starts off.

## Skins

A skin is data: colours for light and dark, shapes, surfaces, a backdrop, type, layout, icons, motion and glass.
[`Skin.kt`](../core/skin/src/main/kotlin/app/strata/skin/Skin.kt) is the model, and any skin can be exported as JSON from the
Skins page, edited and imported again.

`Readability.kt` runs over every skin and moves text and accent colours lighter or darker, keeping their hue, until they can
be read on their background. Glass is drawn with blur and refraction where Android supports it (13 and newer), and as solid
bars in battery saver.

## Connections

`core/net` holds one file system for each protocol, the servers that share this phone, and the encrypted-folder formats.
Google Drive, Dropbox and OneDrive sign in on the service's own page with PKCE, so the app ships no client secret. For Google
Drive each person brings [a key of their own](GOOGLE_DRIVE.md). `NetStore` encrypts saved connections with a key from the Android Keystore.

## Decisions and history

`docs/plan/` holds the notes written along the way: studies, design reviews, both audits and what was measured. They are
dated and not updated, so where they disagree with this page, this page is right.

## Known weak spots

- `BrowserScreen.kt`, `HomeScreen.kt` and `BrowserViewModel.kt` are each over 2,000 lines and do too much.
- The app module has few tests compared with the core modules.
- Text on screen is written in the code, not in string resources, so translating the app would need that work first.
