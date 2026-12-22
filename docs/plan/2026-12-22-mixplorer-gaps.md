# What MiXplorer does that Strata doesn't yet (22 December 2026)

Source: MiXplorer Silver 6.71.15 from the owner's phone. Read with the Android SDK's `aapt2` only: its 831
on-screen texts, 28 menus and declared components. No code was decompiled or copied; this is a list of
features, to be built in Strata's own way. Each "missing" line was checked against Strata's source by search.

**Corrections, same day:** a second check against Strata's menus found four items listed here as missing
that Strata already has. They are struck from the lists below: locking and unlocking a file on its own
(Lock / Unlock, in the open AES Crypt format), joining split files (Join parts), typing a path (Go to
folder, in Power mode), and split archives (a part size when compressing). Since then Strata also gained
SFTP and FTPS servers, start on boot and a home-screen widget (section 1).

Left out on purpose (owner's decisions): MEGA, the APK toolkit (clone, zip-align, code browsing), on-device AI,
Dhizuku, a faster editor.

## 1. Servers: making the phone a server

MiXplorer's Servers menu: FTP(S, ES)/Share, HTTP/WebDAV, **SFTP/SSH**, **SMB**, **DLNA server/renderer**, plus a
torrent server. Each has a home-screen **widget** to switch it on, and "Start on boot".

| MiXplorer | Strata today |
|---|---|
| FTP server | Have |
| FTPS (FTP with encryption) | Have (added 22 Dec) |
| HTTP/WebDAV server | Have |
| SFTP/SSH server | Have (added 22 Dec; files only, no shell) |
| SMB server (phone shows up as a Windows share) | **Missing** |
| DLNA server/renderer (play phone media on a TV) | **Missing** |
| Home-screen widgets to start/stop a server | Have (added 22 Dec; one widget for all servers) |
| Start on boot | Have (added 22 Dec) |
| Passive IP/port, timeout, per-server settings | Partly (ports only) |

## 2. Places to connect to

MiXplorer's list: LAN (Samba), FTP(S, ES), SFTP, WebDAV, Bluetooth, GDrive, Dropbox, OneDrive, Box, pCloud,
Yandex, Mail.ru, Mediafire, 4Shared, Meo, Sugarsync, Backblaze, HiDrive, 4Sync, Baidu, TeraBox, DLNA.

**Missing in Strata:** Bluetooth (OBEX) file browsing, DLNA browsing, Wi-Fi Direct, Box and pCloud with their own
sign-in (pCloud, Yandex, HiDrive work through WebDAV presets; Backblaze through S3), Google **Shared/Team
drives**, Mail.ru, Mediafire, 4Shared, Sugarsync, Baidu, TeraBox, **Wake on LAN** ("Magic packet").

Worth doing: Shared drives, Wake on LAN, Bluetooth, DLNA. The small regional clouds need a developer
registration each and have few users.

## 3. New ("Add") menu

MiXplorer: Folder, File, **Database**, **Encrypted** (an EncFS/gocryptfs folder), **KeyStore**, **Symlink**,
Dot file, **Document** (Doc, Sheet, Slide, PDF, Text from templates), Storage.

Strata now has: Folder, File with type and dot-file picks (added today), symlinks elsewhere, keys in the signing
screen. **Missing:** new empty SQLite database, new encrypted folder, new documents from templates
(docx/xlsx/pptx/odt/ods), Symlink in the New menu, and four dot-files: `.nothumbnail`, `.nocache`,
`.scanMedia/.scanPicture/.scanVideo/.scanMusic`.

## 4. Actions on selected files

**Missing in Strata:**
- Encrypt / Decrypt a file on its own: have (Lock / Unlock). A whole folder at once: missing
- **Encrypted folders**: EncFS and gocryptfs volumes opened like a folder
- **Metadata**: edit music tags (title, artist, album art, lyrics), "Auto Tag" from the sound, rename from tags
- **Set as**: Strata hands the file to Android's chooser; missing its own ringtone, alarm and notification
  choices, and **Set app icon**
- **Print**
- **Cast** to a TV
- **Execute** a script (Strata runs scripts through Termux), **Mail to**. Merge: have (Join parts)
- **Share local link** (a link others on the Wi-Fi can open)
- **Send to** another device (Wi-Fi Direct / Bluetooth)
- **UnShare** a cloud link

Have already: archive, extract, convert, install/uninstall, backup, hide, pin/bookmark, open in new tab, sign,
copy to/move to, move contents up, open in terminal, copy path, properties, hashes.

## 5. Selecting and sorting

**Missing:** select **Between** (everything between two picked items), **Alternate**, **Previous/Next**,
**Only files**, **Same extension**, **Same type**. Sort **Shuffled**, "Dot files first", "Files first",
date deleted (in the bin). View modes **Columned**, **Wrapped** and **Minimal** (Strata has List, Compact,
Details, Grid, Gallery).

## 6. Tabs and the path bar

**Missing:** Clone tab, Move tab left/right, Close tabs to the left/right, Set as default, Set as home, Jump to,
tab properties, **Tab loop**, swipe past the last tab to make a new one. Path bar menu: Enter the path (have, as Go to folder),
Refresh Android media store, Clear thumbnails cache, Filter extensions for thumbnails, Show full path.

## 7. Search and clean-up

Strata has search options, regex, content search, duplicates and app leftovers. **Missing:** saved
**custom queries**, glob patterns, **Unused apps** (not opened for a long time), "Redundants", and
"Move kept files" after a duplicates run.

## 8. Tasks

**Missing:** **Auto Tasks** in general: any copy/move/sync/archive on a schedule (every 15 min to monthly, at a
time, or after another task), "Only on charging", "Only on Wi-Fi". Strata schedules sync only. Also "Merge
tasks" (join same-type jobs), "Tap to execute" the last task, pause/resume is there.

## 9. Archives

Split archives: have. **Missing:** "Archive files separately", dictionary and word size,
block size, **encrypt file names**. Have: levels, passwords, test, paste into archives.

## 10. Viewers and editors

**Missing:** eBook reader (EPUB and more) with **read aloud** and night mode; **media player** extras
(equalizer, playlist, subtitles, audio tracks, speed, lyrics, background play); image viewer extras
(slide show, rotate and save, sharpen, **show in map**); code editor **key bar** (ctrl, tab, arrows, brackets),
spell check, insert colour, print; HTML viewer; SQLite import/export.

## 11. Settings and customisation not in Strata

- **Back button** goes to the previously visited folder (option)
- **Select by icon**: tap the icon to select, tap the name to open
- **Highlight visited folders**
- **Exit**: "Press back again to exit", and an Exit item
- **Do not show in recent apps**
- **Languages** (in-app language) and a translator tool
- **Custom date and time format** typed by hand (Strata has three presets)
- **Thumbnail quality**, crop thumbnails, load thumbnails while scrolling, filter extensions for thumbnails
- **Reset grid size on view change**, "Change view mode globally", show full long names
- **Dual panel in landscape** automatically, full dual panel, fixed drawer in landscape
- **Auto fold sections on startup**, bookmark **sections** created by hand, export bookmarks
- **Update media store** after each operation
- **Full wake lock** (screen stays on during a task)
- **Notify when an app is added or removed**
- **Remember delete option**, undo for more operations
- **Logging** with Send log
- **Custom OTG driver** for USB drives Android can't read
- **Auto remount** read-only folders (root)
- **Work profile** and "parallel storage" (cloned-apps space) browsing
- Add-ons as separate downloads (keeps the main app small)

## Suggested order

1. **Servers** (owner asked, item 8): SFTP and FTPS servers, password required, per-server page; then widgets
   and start on boot; SMB and DLNA after.
2. **Everyday file handling:** select Between / Same type / Only files; clone and move tabs; the four extra
   dot-files; archive files separately.
3. **Settings people expect from MiXplorer:** back to visited folder, select by icon, highlight visited,
   custom date format, exit twice, hide from recents, thumbnail quality, auto dual panel in landscape.
4. **Network extras:** Google Shared drives, Wake on LAN, Bluetooth, DLNA browsing.
5. **Media:** music tag editor, image rotate/slide show/show in map, print.
6. **Auto Tasks** on a schedule.
7. Later or never: encrypted folders (EncFS/gocryptfs), eBook reader, regional clouds, torrent server.
