# What ReFile does that Strata doesn't yet (22 December 2026)

Source: ReFile 1.13 (com.rhs.refile) from the owner's phone. Read with the Android SDK's `aapt2` only: its
9,229 on-screen texts, its declared screens, services, widgets and permissions, and which libraries it packs.
No code was decompiled or copied; this is a list of features, to be built in Strata's own way. Each
"missing" line was checked against Strata's source by search; lines marked (check) were matched loosely and
should be looked at before building.

Left out on purpose (owner's decisions): MEGA, on-device AI (ReFile's AI subtitles, AI lyrics, AI upscaler,
"what's in photos" search, live translation), the APK toolkit. ReFile's Pro shop, rating prompts, feedback
form and crash reporting are not features to copy either.

Strata already matches ReFile on: FTP/SFTP/SMB/WebDAV/S3 connections, Google Drive, Dropbox, OneDrive, offline
copies, cloud share links, the vault, AES Crypt lock and unlock, split and join, archives (zip, 7z, rar, zstd,
passwords, split parts, test, change in place), batch rename, compare files and folders, sync pairs on a
schedule, storage analyser, duplicates, leftovers, app manager with split-APK install and OBB, root and
Shizuku and wireless debugging, terminal, logcat, hex, SQLite with queries, big text, markdown, fonts, folder
looks (colour, symbol, cover), tags, workspaces, two panes, per-folder views, grouping, skins, Simple and
Power modes, settings backup, app lock, and now FTP, FTPS, SFTP and web servers with a widget.

## 1. Phone as a server, and sending to other devices

| ReFile | Strata today |
|---|---|
| FTP server, with FTPS | Have |
| SFTP server | Have (new) |
| Web server ("View on PC") | Have, plainer |
| **HTTPS** for the web server, with a certificate to compare | **Missing** |
| **Sign in from the computer by QR or a code the phone approves** | Partly: "Ask before each new device" (new) |
| Web page: upload folders, download a folder as ZIP, rename, delete, recycle bin, **send text both ways** | Partly: upload and download; no ZIP of a folder, no text |
| **WebDAV server** as its own switch | Have (inside web sharing) |
| **DLNA media server** (phone's photos, music, video on a TV) | **Missing** |
| **Several shared folders**, each with its own address | **Missing** (one folder) |
| **Quick Settings tiles** for each server | **Missing** (Strata has a home-screen widget) |
| **LocalSend** (send and receive with other LocalSend devices, PIN, saved devices) | **Missing** |
| **Phone to phone** over Wi-Fi Direct | **Missing** (Strata hands off to Quick Share) |
| **Send to a browser** (a link and QR for picked files) | **Missing** |
| **Cast to TV** (video, music, photos) | **Missing** |
| **Download from link**, with an optional checksum | **Missing** |
| Receiving from the share sheet: save to a folder, to the clipboard, or straight into the vault | Partly (check) |
| Share without location; folders in the share sheet | **Missing** |

## 2. Places to connect to

**Missing:** **NFS** shares; **MTP** (another phone or a camera on the USB cable); ReFile's **own USB driver**
for FAT32 drives Android won't open; **Cryptomator** vaults (open, make, copy in and out); Telegram storage
through its Redrive plugin; **SSH shell** on a saved SFTP server; **SFTP key made in the app** with "copy
public key"; a step-by-step **connection check** (find, reach, secure, sign in, open, free space); **SMB1**
for old servers and "require SMB 3 encryption"; thumbnails on network folders "On Wi-Fi only"; "Open over
mobile data?" warning; network files opened in other apps without downloading first (check).

## 3. Media

ReFile is also a music player, a video player, a gallery and a reader, each of which can sit in the app list
as its own app. Strata has viewers, not players.

- **Music player:** queue, play next, playlists (M3U import and export), albums/artists/genres/folders,
  lyrics, equaliser and bass boost per output, headphone correction (AutoEq), volume levelling, skip silence,
  sleep timer, audio output picker, visualisations, a now-playing widget, background play. **All missing.**
- **Video player:** Strata has play, subtitles, picture-in-picture. **Missing:** playback speed presets,
  A-B loop, bookmarks in a video, gestures (brightness, volume, seek, zoom, hold to speed up), lock controls,
  audio track choice, subtitle look and sync, search subtitles online (OpenSubtitles), save a frame, extract
  the audio, skip intro and credits, queue of the folder, continue watching, play a link.
- **Photos:** **Missing:** the editor (crop, straighten, rotate, flip, adjust, filters, draw, text, blur,
  pixelate), batch edits and "copy edits / paste edits", slide show with order and transition, histogram,
  show on map, read a QR code, favourites, motion photos, copy image, print, set as wallpaper with crop,
  full brightness while viewing.
- **Metadata:** edit a photo's date, description, camera and location; remove location or all metadata;
  shift dates. Music tags are shown. **Missing.**
- **Reader:** EPUB with fonts, margins, line spacing, page colours, bookmarks, search, read aloud; comics
  (folder or archive as a comic, right-to-left, two-page, webtoon). **Missing.**
- **PDF:** Strata has view, select text, join. **Missing:** extract pages, split every N pages, export pages
  as images, rotate pages, save a copy without the password, read aloud, print, table of contents, go to
  page (check), create a PDF from images, document scanner.
- **Code editor:** ReFile uses TextMate grammars, with format and validate for JSON and XML, line endings,
  encodings, split edit/preview. Strata's editor is plainer (owner dropped the faster editor).
- **HTML viewer** with JavaScript and remote content off by default. **Missing.**
- **SQLite:** export a table as CSV. **Missing** (check).
- **Hex:** copy as C array or Base64, byte inspector. (check)

## 4. Everyday file handling

**Missing in Strata:**
- **Clipboard history** with pinned clips, a floating clipboard button, "Zip here", paste a file copied in
  another app
- **Paste choices** in one sheet: merge folders, keep both, replace if newer, skip identical, ask for each
  (Strata asks, with fewer choices; check)
- **Recent changes with undo**: "Rename back", "Move back", "Remove copies" for the last operations
- **Smart folders** (a saved search that shows as a folder; built-in ones) and saved searches
- **Organize this folder** by type or by month
- **Hide by pattern**, and "require unlock to show hidden files"
- **Pin to top** in a folder
- **Select by type / same type / files only / folders only / matching a pattern with size and date**
- **Change date** on files ("touch") from the menu (check)
- **Write SHA256SUMS** for a folder and **verify a checksum file**; "auto-detected from clipboard"
- **Quick look** for any file (hold to peek)
- **New files** notice and review list; **file watches** (tell another app when a folder changes) and
  **automation** (Tasker/Locale plugin, apps allowed to call ReFile)
- **Search:** an index, search inside files with a privacy page, folders left out of search, voice search,
  recent searches
- **Tabs ("windows"):** pin, duplicate, move left/right, close others, close to the right, reopen closed,
  windows at launch, wrap around when swiping past the last
- **Go to folder** from history, "type a path" on the path bar with `~`, subfolder menu on each crumb,
  jump to a letter while scrolling
- **Named tags** you make yourself (Strata's are fixed colours)
- **File name lines** (1, 2, 3), dynamic row height, show or hide extensions, app badges on folders, usage
  bars in a folder, "what folders show under their name"
- **Recycle bin:** size limit, item limit, search the bin, reset days left, "expiring soon"
- **Storage benchmark**; **unused apps** and **app caches** in clean-up
- **Compare with a NAS folder**; **backup pairs** to a server or cloud that wait for Wi-Fi, charging or idle
- **Eject** a USB drive from the app
- **Split view:** top and bottom as well as side by side, swap panes, pane sizes (check)

## 5. Home screen, shortcuts, widgets

- **Widgets:** storage, bookmarks, recent files, quick actions, a folder, now playing. **Missing** (Strata
  has one, for sharing).
- **App icon menu** (long-press the icon) with chosen folders and workspaces; shortcuts for search, a
  folder, a set of windows. Strata has folder shortcuts only.
- **Shows in Android's file picker** as a place ("Show in the system file picker"). **Missing.**
- **Open-with defaults** per file type, managed in one place (check).
- **Keyboard shortcuts** with a cheat sheet, for tablets and Chromebooks. **Missing.**
- **Other app icons** to choose from. **Missing.**

## 6. Security

- App lock with **its own PIN, pattern or password**, not only the phone's; "lock after leaving"; hides the
  preview in recent apps. Strata uses the phone's lock.
- **Secure share:** keys you exchange once (QR, file or text), then files only that person can open.
  **Missing.**
- **Vault backup:** export and import, "scan for lost items". **Missing.**
- **Settings backup on a schedule**, with a password, and a count of backups to keep. Strata's is by hand.

## 7. Settings and customising

**Missing:** in-app **language**; **dark theme on a schedule**; date format choice (automatic, ISO,
numeric) and "hide this year"; default view for new folders; **swipe actions on rows** (left and right);
which buttons sit on the title bar, quick row and bottom bar is in both, but ReFile also has a **floating
activity bubble**, sticky title bar and tabs; "limited mode" without all-files access; logs screen for bug
reports (Strata has logcat for power users); check for updates.

## Suggested order

These overlap with the MiXplorer list, so the two are best done together:

1. **Servers and sending:** HTTPS and "approve on the phone" for web sharing, folder as ZIP, send text,
   several shared folders, Quick Settings tiles, DLNA server; then Send to a browser and Download from link.
2. **Everyday handling:** select same type / files only, tab pin/duplicate/move/close others, pin to top,
   clipboard history, recent changes with undo, organize a folder, checksum files, change date, hide by
   pattern, recycle bin limits.
3. **Home and system:** widgets (storage, bookmarks, recent, folder), app icon menu, show in Android's file
   picker, keyboard shortcuts.
4. **Media, viewers first:** photo editor basics (crop, rotate, flip), slide show, video speed/gestures/audio
   tracks, PDF pages (extract, split, rotate, print), EPUB and comic reader; a music player is the largest
   single piece and worth its own decision.
5. **Security:** vault backup, own PIN for app lock, settings backup on a schedule.
6. **Connections:** NFS, SSH shell, SFTP key maker, connection check, MTP, Cryptomator.
7. **Later:** LocalSend, Wi-Fi Direct, casting, automation, search index, smart folders, languages.
