<p align="center">
  <img src="docs/images/hero.webp" alt="Strata on a tablet with two folders side by side, and on a phone in a glass skin">
</p>

<p align="center">
  <a href="https://github.com/anshuly315/strata-file-manager/tree/builds"><img src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fraw.githubusercontent.com%2Fanshuly315%2Fstrata-file-manager%2Fbuilds%2Fversion.json&query=%24.name&label=version&color=f0744f&labelColor=1a2340" alt="Newest version"></a>
  <img src="https://img.shields.io/badge/Android-11%2B-2fb5a8?labelColor=1a2340" alt="Android 11 or newer">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7a5cd6?labelColor=1a2340" alt="Kotlin and Jetpack Compose">
  <a href="LICENSE"><img src="https://img.shields.io/badge/licence-GPL--3.0-2459c5?labelColor=1a2340" alt="Licence: GPL-3.0"></a>
</p>

<p align="center">
  <a href="https://github.com/anshuly315/strata-file-manager/tree/builds"><b>Download the APK</b></a> ·
  <a href="docs/FEATURES.md">All features</a> ·
  <a href="docs/BUILDING.md">Build it</a> ·
  <a href="docs/ARCHITECTURE.md">How it works</a> ·
  <a href="ROADMAP.md">Roadmap</a> ·
  <a href="CONTRIBUTING.md">Contribute</a>
</p>

Strata is an Android file manager for people who want full control of their files and care how the app looks. Local
folders, archives, APKs, servers, cloud drives and root-only folders all open in the same browser, with the same
gestures and the same copy engine.

## Why Strata

Android file managers tend to make you choose. The simple ones hide everything past copy and paste. The powerful ones can
do almost anything, but look and feel their age. Strata tries to be both, and holds to three ideas:

- **One browser for every place.** A folder on a server or inside `Android/data` lists, sorts, searches and copies like a
  folder on the phone.
- **Your files come first.** Wherever the storage allows it, a copy is written beside its target and takes the real name
  only once all of it has arrived. Stopping halfway or losing the connection then leaves the old file as it was.
- **You decide what is on screen.** Menus, bars, Home and the side panel can be rearranged. Tools you don't use can be
  switched off, and Simple mode keeps the menus short.

## A look around

<table>
  <tr>
    <td width="25%"><img src="docs/images/screens/home.webp" alt="Home: storage, recent files and categories"></td>
    <td width="25%"><img src="docs/images/screens/folder.webp" alt="A folder shown as a list, with PDF previews"></td>
    <td width="25%"><img src="docs/images/screens/selection-menu.webp" alt="Three items selected, with the menu of actions open"></td>
    <td width="25%"><img src="docs/images/screens/archive.webp" alt="Inside a ZIP file, browsed like a folder"></td>
  </tr>
  <tr>
    <td align="center">Home</td><td align="center">A folder</td><td align="center">Actions on a selection</td><td align="center">Inside a ZIP</td>
  </tr>
  <tr>
    <td><img src="docs/images/screens/apk.webp" alt="An APK's version, warnings and signature"></td>
    <td><img src="docs/images/screens/analyser.webp" alt="Storage analyser as a ring chart"></td>
    <td><img src="docs/images/screens/skins.webp" alt="The Skins page with previews"></td>
    <td><img src="docs/images/screens/home-dark.webp" alt="Home in dark mode"></td>
  </tr>
  <tr>
    <td align="center">What is in an APK</td><td align="center">Storage analyser</td><td align="center">Skins</td><td align="center">Dark mode</td>
  </tr>
</table>

Real screenshots of version 0.2.324 with demo files.

## What it does

The highlights are below. [docs/FEATURES.md](docs/FEATURES.md) has the full list, and says which parts have not been tried
on real hardware or accounts yet.

### Managing files

- Copy, move, rename and delete in a queue. Up to four jobs run at once when they don't touch the same files. Copies and
  moves can be paused and resumed, and are kept in a history.
- When a name is taken, Strata asks whether to replace, skip or keep both, for one file or all of them.
- Recycle bin, including one on each memory card, and undo from a list of recent changes.
- Rename many files at once with steps, presets and a preview.
- Tabs, saved sets of tabs, and two panes on wide screens with drag and drop between them.
- Seven views, from a dense table to a photo gallery. Pinch to resize.
- Bookmarks, tags, pinned items, smart folders and home-screen shortcuts.
- Search by name, content, size, date or regular expression, with an optional index.

### Archives

- Opens ZIP, 7z, RAR, TAR, ISO, DEB and more like folders, and takes out single files without unpacking the rest.
- Creates ZIP, 7z, TAR.GZ, TAR.XZ and TAR.ZST, whole or split into parts. ZIPs can be locked with AES-256.
- Tests, compares and converts archives.

### APKs

- Shows the version, permissions, signature, trackers, native libraries, manifest and resources before you install.
- Warns when something would stop an install or an update.
- Installs split bundles (`.apks`, `.xapk`, `.apkm`), backs up installed apps, and signs APKs with your own keys.

### Servers, clouds and sharing

- SMB, FTP, FTPS, SFTP, WebDAV, NFS and S3-compatible storage.
- Google Drive, Dropbox, OneDrive and MEGA. Google Drive needs [a free key of your own](docs/GOOGLE_DRIVE.md).
- Shares the phone's own files over the web, WebDAV, FTP, SFTP or Windows sharing.
- Encrypted folders made by Cryptomator, gocryptfs and EncFS (EncFS is read-only).

### Root, Shizuku and wireless debugging

- Reaches `Android/data`, `Android/obb` and system folders through root, Shizuku or Android's own wireless debugging.
- Terminal and logcat. All of this is off until you switch it on.

### Look and feel

- 17 groups of skins in light and dark, from plain and solid to frosted glass, plus an editor for your own.
- A readability check adjusts each skin's colours so the text stays legible.
- 12 fonts, several icon sets, and motion that follows Android's animation setting.

<p align="center"><img src="docs/images/screens/two-panes.webp" width="92%" alt="Two folders side by side on a tablet, with tabs above and the side panel open"></p>

## Install

Strata needs **Android 11 or newer**. It isn't on Google Play or F-Droid.

1. Open the [`builds` branch](https://github.com/anshuly315/strata-file-manager/tree/builds) and download the
   `strata-….apk` file. The newest build is always the only one there.
2. Open the file on your phone and allow the install when Android asks.
3. When Strata starts, allow **All files access**. Without it the app can't show your folders.

From then on Strata looks for updates once a day, and asks before installing one. You can switch that off in Settings.
[docs/BUILDING.md](docs/BUILDING.md) covers checking the download and building the app yourself.

## Privacy

Strata has no ads, no analytics and no server of its own. It goes online to look for updates, to reach the servers and
clouds you add, and for an optional AI naming tool that is off until you give it a key.
[PRIVACY.md](PRIVACY.md) lists every permission and every connection.

## Contributing

Bug reports, ideas and code are welcome. Start with [CONTRIBUTING.md](CONTRIBUTING.md), or pick something from the
[roadmap](ROADMAP.md). For help, see [SUPPORT.md](SUPPORT.md). Please report security problems
[privately](SECURITY.md).

## Licence and credits

Strata is free software under the [GNU General Public License 3.0](LICENSE).

It stands on other people's work. The app lists every library, icon set and font under **Settings › Updates and about ›
Open-source licences**. The icon sets' sources are in [CREDITS.md](app/src/main/assets/iconpacks/CREDITS.md), and the fonts
are under the [SIL Open Font License](app/src/main/assets/licenses/fonts-OFL.txt).

The glass surface, the sliding tab pill, the press feel and the screen transitions come from
[Lede](https://github.com/anshuly315/Lede) (GPL-3.0), which grew out of
[Brief You](https://github.com/Humorist2601/BriefYou) and [Read You](https://github.com/ReadYouApp/ReadYou). Lede's glass
was ported from [SimpMusic](https://github.com/maxrave-dev/SimpMusic) (GPL-3.0) and is drawn with Kyant's
[backdrop](https://github.com/Kyant0/AndroidLiquidGlass) library (Apache-2.0). Each of those files says where it came from
and what changed. The Pastel, Arctic and Cream skins use the Catppuccin, Nord and
Alucard (Dracula) palettes, all MIT.
