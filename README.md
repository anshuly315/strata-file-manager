# Strata

A file manager for Android that is pleasant to look at and deep when you need it: MiXplorer-level file
handling, a skin engine with glass and motion, archives, network and cloud storage, and real root,
Shizuku and wireless-debugging access.

**Download:** the newest published build is at
[releases/latest](https://github.com/anshuly315/strata-file-manager/releases/download/latest/strata.apk)
(Android 11 and later; it installs over the previous build). It is updated only when a build is published
by hand, so it can be older than `main`; for the newest app, build it yourself (below).

<p align="center">
  <img src="docs/screenshots/home.png" width="24%" alt="Home">
  <img src="docs/screenshots/folder-grid.png" width="24%" alt="A folder as a grid">
  <img src="docs/screenshots/side-panel.png" width="24%" alt="Side panel">
  <img src="docs/screenshots/skins.png" width="24%" alt="Skins">
</p>
<p align="center">
  <img src="docs/screenshots/folder-list.png" width="24%" alt="A folder as a list">
  <img src="docs/screenshots/analyser.png" width="24%" alt="Storage analyser">
  <img src="docs/screenshots/pdf.png" width="24%" alt="PDF reader with selected text">
  <img src="docs/screenshots/terminal.png" width="24%" alt="Terminal">
</p>

## Features

### Browsing
- Tabs, two panes on wide screens, breadcrumbs, Back and Forward through visited folders, and a folder tree.
- Five views (list, compact, details, grid and gallery) plus Group by. Changing view morphs each icon to its new place.
  Pinch to resize the grid or scale the details table.
- Folders show what they hold: the newest photos, videos or PDFs peek out, as in Windows. Folders can have a colour,
  a symbol or a cover photo, and settings that travel with them (MiXplorer's `.foldericon` and `.nopreview` are read).
- Sort, group by, filter, hidden files, file extensions on or off, and view options for text size, spacing and name lines.
- Bookmarks in named groups, recent folders, and home-screen shortcuts to any folder.

### Files
- Copy, move, rename, delete and new file or folder, with a conflict prompt, cancel, pause and resume, and a transfer history.
  Transfers run in a foreground service.
- A copy shelf: several copied sets wait to be pasted, and copies can be pasted as links where the storage allows.
- Recycle bin (30 days), batch rename with MiXplorer's tools, presets and undo, rename suggestions, split and join,
  AES file locking and shredding.
- Drag and drop between folders, tabs and panes.

### Home and storage
- Home: storage at a glance, categories (images, video, audio, documents, APKs, downloads, recycle bin) with the kinds
  inside each, recent files as a strip of pictures, app folders, bookmarks, and saved clouds with how full they are.
  Sections, categories and shortcuts can be moved and hidden.
- Storage analyser as a ring and as a treemap, with zoom into any folder.
- Clean-up: largest files, old downloads, duplicates (by size, then by content), empty and leftover files, and installed APKs.
- Scheduled folder syncs.

### Search
- Name search across folders, content search, search inside archives, regular expressions and plain language
  ("big videos from last week in Download"). `.nosearch` folders are skipped. Recent searches are kept.

### Archives
- Opens ZIP, 7z, RAR (4 and 5, with passwords), TAR (gz, bz2, xz, zst), GZ, BZ2, XZ, Zstandard, LZ4, ISO 9660,
  Debian packages, cpio, split `.001` parts and WinZip sets, browsed like folders with partial extract.
- Creates ZIP (with password, on all cores), 7z, TAR.GZ, TAR.XZ and TAR.ZST, in one piece or in parts.
- Test an archive for damage, compare two archives, and convert between formats.

### Viewers and editors
- Text editor with syntax colours, find and replace, encodings and line ends; a reader for text of any size.
- PDF reader: password-protected files, find, contents, links, select text on the page (hold a word, drag to extend)
  and copy, share or search it; join PDFs into one.
- Photo viewer, video player with subtitles, hex editor, SQLite browser with queries, CSV/TSV table, JSON/XML tree,
  Markdown page, font viewer, and compare two files.
- Properties with checksums, permissions (changeable with elevated access) and the SELinux label.

### Network and cloud
- FTP/FTPS, SFTP, SMB 2/3 with computer discovery, WebDAV (with presets), Google Drive, Dropbox, OneDrive and
  S3-compatible storage (AWS, Backblaze B2, Cloudflare R2, Wasabi, DigitalOcean, MinIO).
- Previews of remote files, files kept on the phone to open offline, and links to share from clouds.
- An FTP server, and a web/WebDAV share with a QR code. Saved connections are encrypted with a Keystore key.

### Root, Shizuku and wireless debugging
- Strata's helper runs as root (libsu), through Shizuku, or through its own wireless-debugging connection, so
  Android/data, Android/obb and system folders open without a computer.
- Terminal: run commands as root or shell (or with the app's own rights), with history and quick commands.
  Opens a folder in Termux when it is installed.
- Logcat: the whole phone's log, coloured by level, filtered by level and words, paused, cleared or saved.

### APKs
- What is inside an APK: what would stop an install, signature and whether it matches the installed app, permissions,
  trackers, code packages, native libraries, the manifest and the resources.
- Installs split bundles (.apks, .xapk, .apkm) with only the parts this phone needs; signs APKs and bundles (v1/v2/v3)
  with keys you make or bring in.

### Look and feel
- Skins: built-in skins (glass, solid, soft raised and more), MiXplorer colour themes, each in light and dark,
  a skin editor with live preview, skins made from one colour or the wallpaper, and a readability guard
  that keeps every skin's text legible.
- Glass with blur, frost, tint, grain, shine, rim and refraction (Android 13 and later), with a strength slider,
  and solid bars in battery saver.
- Motion that follows Android's animation setting, press feel, predictive back and haptics.
- 12 fonts, icon sets (Material, Papirus, Yaru, Big Sur, Eleven and more) and your own icon packs, corner roundness,
  true black and wallpaper colours.
- Bars and menus you arrange: bottom-bar buttons, selection-bar actions, menu items, tabs at the bottom, and a
  double-tap action for empty space.
- Simple and Power modes: Simple keeps the menus short; Power shows every tool.

## Build

Needs JDK 17 or later and the Android SDK.

```
./gradlew :app:assembleDebug     # debug APK in app/build/outputs/apk/debug
./gradlew test                   # unit tests
./gradlew -PjvmOnly=true test    # core module tests only, no Android SDK needed
```

GitHub Actions builds only when asked: Actions › Build › Run workflow, with "Publish the APK" ticked to replace
the `latest` release. Pushes do not start a build.

Two icon packs are not in this repository because they are not ours to share: the Windows 11 icons and the MiXplorer
theme authors' icons. `tools/iconpacks/windows11.py` and `tools/iconpacks/mixthemes.py` build them into git-ignored
folders for a local build; such a build must not be published.

## Modules

| Module | What it holds |
| --- | --- |
| `core/vfs` | File system interface, local provider, copy/move/delete engine, storage scan, search. Pure Kotlin. |
| `core/skin` | Skin model and JSON format, colour and contrast maths, readability guard, built-in skins. Pure Kotlin. |
| `core/net` | FTP, SFTP, SMB, WebDAV, cloud and S3 providers. |
| `core/apk` | Our own readers for binary XML, resource tables, DEX class lists and split bundles. Pure Kotlin. |
| `app` | The Android app (Jetpack Compose, Material 3). |

## Skins

A skin is one JSON file. Export any skin from the Skins screen to see every key, edit it, and import it back.
Each skin also says how it moves (`motion`: still, smooth or springy, and a speed) and, for glass skins, how its
glass looks (`glass`: blur, frost, tint, colour strength, grain, shine, rim and refraction).

## Credits and licence

Strata is free software under the [GNU GPL 3.0](LICENSE).

The app's **Settings › Updates and about › Open-source licences** lists every library, icon set and font it uses, with its licence.
The icon packs' sources and licences are in [`app/src/main/assets/iconpacks/CREDITS.md`](app/src/main/assets/iconpacks/CREDITS.md),
and the fonts' licence is in `app/src/main/assets/licenses/fonts-OFL.txt` (SIL Open Font License 1.1).

The glass surface, the sliding tab pill, the press feel and the screen transitions (`app/.../glass`,
`app/.../motion`) come from [Lede](https://github.com/anshuly315/Lede) (GPL 3.0), which grew out of
[Brief You](https://github.com/Humorist2601/BriefYou) and [Read You](https://github.com/ReadYouApp/ReadYou).
Lede's glass was ported from [SimpMusic](https://github.com/maxrave-dev/SimpMusic) (GPL 3.0) and is drawn with
Kyant's [backdrop](https://github.com/Kyant0/AndroidLiquidGlass) library (Apache 2.0). Each of those files says
where it came from and what changed. The Pastel and Arctic skins use the Catppuccin and Nord palettes (both MIT).
