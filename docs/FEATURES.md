# Features

What Strata does as of version 0.2.324 (26 December 2026), checked against the source code. The four parts are: working,
working with limits, being worked on, and planned.

## 1. Working

<table>
  <tr>
    <td width="33%"><img src="images/screens/gallery.webp" alt="Photos in the gallery view"></td>
    <td width="33%"><img src="images/screens/view-menu.webp" alt="The menu for views, sorting and hidden files"></td>
    <td width="33%"><img src="images/screens/compress.webp" alt="The Compress dialog: format, password and parts"></td>
  </tr>
  <tr>
    <td align="center">Gallery view</td><td align="center">Sort and view</td><td align="center">Compress</td>
  </tr>
  <tr>
    <td><img src="images/screens/tools.webp" alt="The Tools page"></td>
    <td><img src="images/screens/network.webp" alt="The Network page with clouds and servers"></td>
    <td><img src="images/screens/share.webp" alt="Share this phone, with a warning that no password is set"></td>
  </tr>
  <tr>
    <td align="center">Tools</td><td align="center">Network</td><td align="center">Share this phone</td>
  </tr>
</table>

### Browsing

- Tabs (clone, move, pin, close others), saved sets of tabs, breadcrumbs, back and forward, and a folder tree.
- Two panes on wide screens, with compare and sync between them. On a foldable they split at the hinge.
- Seven views: list, compact, details, grid, gallery, minimal and wrapped. Pinch to resize.
- Sort by name, date, size or type, or shuffle. Group, filter, and show or hide hidden files. Settings can apply to one
  folder only.
- Folders can have a colour, a symbol or a cover photo, and show what they hold.
- Bookmarks in groups, tags in seven colours, favourites, items pinned to the top, and items hidden by name or pattern.
- Drag and drop between folders, panes, tabs and other apps. 21 keyboard shortcuts.
- Quick look: peek at a file without opening it.

### File operations

- A queue in a foreground service. One to four jobs run side by side as long as their files don't overlap.
- Pause, resume and a history for copies and moves.
- Name clashes: replace, skip or keep both, once or for all.
- Recycle bin with a chosen number of days and size, search, and a bin of its own on each memory card and USB drive.
- Undo, and a list of recent changes.
- Batch rename with chained steps, presets, and names edited as text.
- A copy shelf that holds several copied sets, and pasting as links where the storage allows it.
- Split and join, shred, change dates, and organise a folder by type, month, year or first letter.
- Checksums in Properties. Writes SHA-256 lists, and checks MD5, SHA-1, SHA-256, SHA-512 and SFV lists.
- Scheduled copy, move, archive and sync tasks. Saved tasks can be started from Tasker and similar apps.

### Search and storage

- Search by name, content, size, date, regular expression or plain words ("big videos from last week in Download"), and
  inside archives. An index can be switched on for speed.
- Smart folders: saved searches that stay up to date.
- Storage analyser as a ring or a map.
- Clean up: large files, old downloads, duplicates, empty folders, app leftovers and installed APKs.

### Archives

| | Formats |
|---|---|
| Open | ZIP, 7z, RAR 4 and 5, TAR (gz, bz2, xz, zst), GZ, BZ2, XZ, Zstandard, LZ4, ISO 9660, DEB, cpio, numbered parts and WinZip sets |
| Create | ZIP, 7z, TAR.GZ, TAR.XZ, TAR.ZST, whole or in parts |
| Passwords | Opens locked ZIP, 7z and RAR files. Creates ZIPs with AES-256 |

Also: take out single files, add to an archive, test for damage, compare two archives, and convert between formats.

### APKs and apps

- Version, permissions in plain words, signature and whether it matches the installed app, trackers, code packages, native
  libraries, manifest and resources.
- Warnings about what would stop an install.
- Split bundles (`.apks`, `.xapk`, `.apkm`): only the parts this phone needs are installed.
- Signing with v1, v2 and v3 signatures, using keys you make or import.
- Installed apps: back up, uninstall, find unused ones, and clear caches.

### Servers and sharing

- SMB 2 and 3, FTP, FTPS, SFTP, WebDAV (28 presets), NFS 3, and S3-compatible storage. Computers on the Wi-Fi are found for
  you, and a step-by-step check says why a connection fails.
- Saved servers are encrypted with a key from the Android Keystore. They can be shown in Android's own file picker.
- Previews of remote files, and files kept on the phone for offline use.
- Shares this phone by web page, WebDAV, FTP, FTPS, SFTP, Windows sharing and DLNA, with a widget and a Quick Settings tile.
  It can ask before letting a new device in, and can stop by itself.

### Protection

- App lock with the phone's own lock or a PIN.
- Vault: files locked with AES-256, opened with a password or fingerprint.
- Lock a single file with a password (AES Crypt format).
- Encrypted folders: Cryptomator and gocryptfs.

### Elevated access

- One helper that runs as root, through Shizuku, or through wireless debugging.
- Change permissions, owner and group. See SELinux labels.
- Terminal with history, and logcat with filters.

### Look and feel

- 17 groups of skins, a skin editor, skins made from a colour or the wallpaper, and import from MiXplorer and ReFile.
- Eight app icons, 12 fonts, and widgets for storage, recent files, bookmarks and a folder.
- Progress and storage bars are solid, in blocks or a wave, as the skin has them or as you choose.
- Home, the menus, the bars and the side panel can all be rearranged. Single rows of the side panel can be taken out. Simple and Power modes.
- Settings backup, by hand or weekly.

### Opening files

Strata is about managing files. It can show common file types in place, and hand any file to another app. Each built-in
viewer can be switched off in Settings.

## 2. Working, with limits

Finished in code and covered by tests or a stand-in server, but either narrower than the name suggests or not yet tried on
the real thing.

| Feature | Limit |
|---|---|
| MEGA | Your own files only. Not tried with a real account |
| Google Drive | Needs [a free key of your own](GOOGLE_DRIVE.md). Signing in that way is new and not yet tried with a real account |
| Google shared drives | Not tried with a real work account |
| Root | Tested on a rooted emulator, not on a phone with a root manager |
| Reading USB drives without Android's help | FAT32 only. Not tried with a real drive |
| Phone or camera on a cable (MTP) | No rename. Not tried with a real device |
| Bluetooth file browsing | No rename. Not tried with a real device |
| LocalSend | Sends and receives while its window is open. Tested with a stand-in, not the official app |
| Play on a TV, DLNA sharing | DLNA only, no Chromecast. Not tried on a real TV |
| Wake on LAN | Not tried with a real computer |
| EncFS folders | Read-only |
| Swipe actions on rows | A small set of actions |
| Android versions | Developed on Android 16 and 17. Little tested on 11 to 15 |

If you have one of these, a [compatibility report](https://github.com/anshuly315/strata-file-manager/issues/new/choose) is a
real help, also when everything works.

## 3. Being worked on

- TalkBack has been checked through the app on an emulator; a real phone is next.
- Smoother scrolling in folders with hundreds of files. The newest changes are not measured on a phone yet.

## 4. Planned

See [ROADMAP.md](../ROADMAP.md).
