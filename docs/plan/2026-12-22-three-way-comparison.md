# Strata, MiXplorer and ReFile side by side (22 December 2026)

> **Updated 27 December 2026.** Google Drive signs in with a key each person makes for themselves, with the steps on a card (`docs/GOOGLE_DRIVE.md`); not yet tried with a real account. TalkBack walked through the viewers, editors, dialogs and all settings pages.
>
> **Updated 26 December 2026.** The app file is 25 MB instead of 46 MB with the same functions, and Strata now needs Android 11 or later.
>
> **Updated 26 December 2026.** Settings in nine short pages with a search; clouds and servers as cards of their own on Home; Android 11 and newer only. See `2026-12-26-settings-and-home.md` and `2026-12-26-smaller-build.md`.
>
> **Updated 24 December 2026.** Added: music keeps playing when Strata is put away, with Android's own controls (notification, lock screen, headset buttons); a list in Settings to switch off viewers and tools that are not used; the Skins screen reworked, with looks of one idea folded into one tile (19 tiles), the skin in use shown large, and the icon sets listed with samples of their pictures; a full video player; unused apps, app caches and uninstalling several apps; LocalSend; drawing on photos; named tags; keyboard shortcuts; a PIN of its own for the app lock; weekly settings copies; a note about new files; write-speed test; saved app lists; text from the web page; four more swipe actions; running saved tasks from Tasker and similar apps; files locked for one person (the open age format); films, songs and photos played on a TV over Wi-Fi (DLNA, not Chromecast); eight app icons to choose from; encrypted folders (Cryptomator and gocryptfs opened and changed, EncFS opened and copied from, new Cryptomator ones made). Tried on the emulator only.
>
> **Updated 23 December 2026, evening.** Added: Strata updates itself from inside the app; pinch to resize in steps with tiles that grow and slide to their place (as Poweramp does), going on between list and grid; Home in four views by pinching (Lines, Tiles, Cards, Large) with a size for each card (S, M, L). The build on the phone is now a release one. The pinch was timed on the owner's phone; the Home views were checked on an emulator only.
>
> **Updated 23 December 2026, later.** Added: sharing several folders, Windows sharing (SMB server), a command line on SSH servers, storage / recent / bookmarks / folder widgets, undo with a list of recent changes, vault backup, music playlists and an equaliser. Windows sharing was tried from a Windows 11 computer; the redirect of the usual port (root) has not been tried.
>
> **Updated 23 December 2026.** Added: rename steps one after another, pinned tabs and the full tab menu, song tags and lyrics, photo editing and photo details, printing, scheduled copy / move / archive tasks, playing on a TV (DLNA), folders as ZIP on the web page, encrypted web sharing, sending by link and QR code, downloading from a link, checksum files, recycle bin search and limits, servers in Android's file picker, an app icon menu, dark by the clock, an editor key bar, Google shared drives and Wake on LAN. Checked on an emulator and by tests; **not** yet with a real TV, work Google account or sleeping computer. Corrected: "one archive per item" and moving or closing other tabs were already in Strata when this table first said they weren't.
>
> **Updated 22 December 2026, evening.** Built since this table was first written: the HTML viewer, EPUB reader, comic reader, a folder music player, photo slide show and map, one-tap delete in the photo, video, PDF and music viewers, PDF swipe to the next file; and in file handling: select between / same type / only files, shuffle, Minimal and Wrapped views, smart folders, hide by pattern, pin to top, organise a folder, change date, quick look, the search index and rename-as-text. Two rows were wrong before and are corrected: Strata already had a clipboard history (the "+N" on the paste bar) and full drag and drop.
>
> **Updated 22 December 2026, night (connections).** Added: a step-by-step connection check in the server form, DLNA media servers in "Find on this Wi-Fi", and 19 more WebDAV presets (28 in all), each with a line on how to sign in. Later the same night: NFS version 3, MTP, Bluetooth file browsing and an own FAT32 USB driver were added. NFS and Bluetooth are tested against stand-in servers written from the protocol descriptions; MTP, Bluetooth and the USB driver have not been tried on real hardware. Clouds with their own sign-in are left out (they need app registrations in the owner's name). 
>
> **Updated 22 December 2026, later.** MEGA added (e-mail, password and two-step code; no app registration), tested against a stand-in server and values worked out separately; the real service answers, but no real account has been tried. NFS now passes against a real server (WinNFSd), which found and fixed two faults: too-large writes, and junk at the end of files from servers that pad their last block. Strata also has a Quick Settings tile for sharing the phone.

One table of what each app does. **Yes** = has it, **Part** = has some of it (the note says what), **No** = doesn't,
**?** = not confirmed.

How it was made: Strata from its source (commit `c610d68`); MiXplorer Silver 6.71.15 and ReFile 1.13 from the copies on
the owner's phone, read with the Android SDK's `aapt2` only (their on-screen texts, menus and declared parts). Nothing was
decompiled. A feature an app hides behind no visible text can be missed, so a "No" for the other two apps means "no sign
of it in its texts". The fuller lists are in `2026-12-22-mixplorer-gaps.md` and `2026-12-22-refile-gaps.md`.

Dropped by the owner and so not gaps for Strata: on-device AI, the APK toolkit, Dhizuku, a faster editor.

## 1. Phone as a server

| Feature | Strata | MiXplorer | ReFile |
|---|---|---|---|
| FTP server | Yes | Yes | Yes |
| FTPS (encrypted FTP) server | Yes | Yes | Yes |
| SFTP server | Yes | Yes | Yes |
| Web server for browsers | Yes | Yes | Yes ("View on PC") |
| WebDAV server | Yes (inside web sharing) | Yes | Yes |
| HTTPS for the web server | Yes (this phone's own certificate; off until switched on) | ? | Yes |
| Approve each new device on the phone | Yes | No | Yes (QR or code) |
| SMB server | Yes (signed, always asks for the login; "Windows' usual port" needs root) | Yes | No |
| DLNA media server | Yes (untried on a real TV) | Yes | Yes |
| Torrent server | No | Yes | No |
| Several shared folders | Yes (side by side, each under its own name) | ? | Yes |
| Web page: folder as ZIP, send text | Part (folder as ZIP; no text) | ? | Yes |
| Start on boot | Yes | Yes | ? |
| Home-screen widget for servers | Yes (one) | Yes (per server) | No |
| Quick Settings tiles for servers | Yes (one tile: last-used servers) | No | Yes |
| Turn off by itself when unused | Yes | No | No |

## 2. Places to connect to

| Feature | Strata | MiXplorer | ReFile |
|---|---|---|---|
| SMB, FTP/FTPS, SFTP, WebDAV | Yes | Yes | Yes |
| S3-compatible storage | Yes | Part (Backblaze) | Yes |
| Google Drive, Dropbox, OneDrive | Yes (Google Drive with a key of your own; OneDrive through its app) | Yes | Yes |
| Box, pCloud, Yandex and other clouds with own sign-in | No (28 WebDAV presets with sign-in hints) | Yes (about 15) | No (WebDAV presets) |
| MEGA | Yes (own files; not yet tried with a real account) | Yes | Yes (Labs) |
| Google Shared drives | Yes (untried with a real work account) | Yes | ? |
| Folders from other apps and USB (Android's chooser) | Yes | Yes | Yes |
| NFS | Yes (version 3) | No | Yes |
| MTP (phone or camera on a cable) | Yes (no rename; untried on a real device) | No | Yes |
| Own USB driver for drives Android can't read | Part (FAT32 only; untried on a real drive) | Yes | Yes (FAT32) |
| Bluetooth file browsing | Yes (no rename; untried on a real device) | Yes | No |
| DLNA browsing | Yes (found on the Wi-Fi; play and copy only) | Yes | Yes |
| Find computers on the Wi-Fi | Yes | Yes | Yes |
| Wake on LAN | Yes (untried with a real computer) | Yes | No |
| SSH shell on a saved server | Yes | ? | Yes |
| SFTP key files | Yes | Yes | Yes (also makes keys) |
| Encrypted volumes (EncFS, gocryptfs, Cryptomator) | Yes (all three; EncFS read only) | Yes (EncFS, gocryptfs) | Yes (Cryptomator) |
| Keep cloud files offline | Yes | ? | Yes |
| Cloud share links | Yes | Yes | Yes |
| Step-by-step connection check | Yes (name, port, certificate, sign-in) | No | Yes |

## 3. Sending and receiving

| Feature | Strata | MiXplorer | ReFile |
|---|---|---|---|
| Android share sheet / Quick Share | Yes | Yes | Yes |
| LocalSend | Yes (send and receive while its window is open; tested with a stand-in, not the real app) | No | Yes |
| Phone to phone over Wi-Fi Direct | No | Yes | Yes |
| Send to a browser (link and QR) | Yes (only the picked files, while the window is open) | Yes ("Share local link") | Yes |
| Cast to a TV | Yes (DLNA sets; no Chromecast) | Yes | Yes |
| Download from a link | Yes | Yes | Yes |
| Keys so only one person can open a file | No | No | Yes ("Secure share") |

## 4. Everyday file handling

| Feature | Strata | MiXplorer | ReFile |
|---|---|---|---|
| Tabs | Yes | Yes | Yes ("windows") |
| Tab clone, move, close others / to one side, pin | Yes | Yes | Yes |
| Saved sets of tabs (workspaces) | Yes | No | Yes |
| Two panes | Yes | Yes | Yes |
| Operation queue, pause and resume | Yes | Yes | Yes |
| Tasks on a schedule (copy, move, archive) | Yes | Yes | Part (backup and sync pairs) |
| Recycle bin | Yes (also one on each memory card and USB drive) | Yes | Yes |
| Bin size / item limits, search the bin | Yes (days kept, size, search) | No | Yes |
| Undo recent operations | Yes ("Recent changes", and Undo right after) | Part | Yes ("Recent changes") |
| Clipboard history | Yes (earlier sets wait on the paste bar) | Part (several clips) | Yes |
| Batch rename | Yes (presets, edit names as text) | Yes | Yes (rule chains, presets) |
| Select all, invert, by name | Yes | Yes | Yes |
| Select between, same type, only files | Yes | Yes | Part (type, files, folders) |
| Sort and group | Yes (also shuffled) | Yes (also shuffled) | Yes |
| View modes | 7 (also minimal, wrapped), with pinch sizes; a pinch also goes between list and grid | 8 (also columned, wrapped, minimal) | Grid and list with sizes |
| Per-folder view | Yes | Yes | Yes |
| Tags | Yes (seven colours, each can be named) | Yes | Yes (named) |
| Bookmarks | Yes | Yes | Yes |
| Smart folders / saved searches | Yes | Yes ("custom queries") | Yes |
| Hide items in the app | Yes (also by pattern) | Yes | Yes (also by pattern) |
| Pin items to the top of a folder | Yes | No | Yes |
| Organise a folder by type or month | Yes (type, month, year, first letter) | No | Yes |
| Type a path / go to folder | Yes | Yes | Yes |
| New file with types and dot-files | Yes | Yes (also documents, database) | Part |
| Symlinks | Yes | Yes | Yes |
| Change a file's date | Yes | Yes | Yes |
| Hashes in properties | Yes | Yes | Yes |
| Write and verify checksum files | Yes (writes SHA-256; checks MD5, SHA-1, SHA-256, SHA-512, SFV) | No | Yes |
| Lock / unlock a single file | Yes (AES Crypt) | Yes | Yes (AES Crypt) |
| Split and join files | Yes | Yes | Yes |
| Shred | Yes | ? | ? |
| Folder colour, symbol, cover | Yes | Part (custom icons) | Yes |
| Quick look (peek without opening) | Yes | No | Yes |
| New-files notice | Yes | Part (app added/removed) | Yes |
| Tasker / automation plugin | No | No | Yes |
| Drag and drop | Yes (folders, other pane, path, tabs, bin, share, other apps) | Yes | ? |
| Keyboard shortcuts | Yes (21, in the file list) | ? | Yes |

## 5. Search and storage

| Feature | Strata | MiXplorer | ReFile |
|---|---|---|---|
| Search with filters and regex | Yes | Yes | Yes |
| Search inside files | Yes | Yes | Yes (indexed) |
| Search index | Yes | No | Yes |
| Storage analyser | Yes | Yes | Yes |
| Duplicates | Yes | Yes | Yes |
| App leftovers | Yes | Part | Yes |
| Unused apps, app caches | Yes (with usage access; clearing every cache at once needs root or Shizuku) | Yes (unused) | Yes |
| Storage speed test | Yes | No | Yes |
| Compare files, compare folders | Yes | Part | Yes |
| Folder sync | Yes (scheduled) | Yes | Yes |

## 6. Archives

| Feature | Strata | MiXplorer | ReFile |
|---|---|---|---|
| Zip, 7z, rar, tar, zstd | Yes | Yes (with add-on) | Yes |
| Passwords | Yes | Yes | Yes |
| Split into parts | Yes | Yes | Yes (zip) |
| Test archive | Yes | Yes | Yes |
| Change an archive in place | Yes | Yes | Yes (zip) |
| One archive per item | Yes | Yes | Yes |
| Dictionary / word / block size | No | Yes | No |
| File-name encoding choice | Yes | Yes | Yes |

## 7. Viewers and editors

| Feature | Strata | MiXplorer | ReFile |
|---|---|---|---|
| Text editor | Yes | Yes | Yes |
| Syntax colours | Yes | Yes | Yes (TextMate) |
| Key bar above the keyboard | Yes | Yes | ? |
| Big text files | Yes | Yes | Yes |
| Hex viewer and editor | Yes | Yes | Yes |
| SQLite viewer with queries | Yes | Yes | Yes |
| Markdown | Yes | Yes | Yes |
| HTML viewer | Yes | Yes | Yes |
| Font viewer | Yes | Yes | Yes |
| Photo viewer | Yes | Yes | Yes |
| Photo editor (crop, draw, filters) | Yes (crop, turn, flip, light, contrast, colour, warmth; pen, marker, arrow, box, text, blur, cover; no ready-made filters) | Part (rotate, sharpen) | Yes |
| Slide show | Yes | Yes | Yes |
| Show photo on a map | Yes (opens the maps app) | Yes | Yes |
| Edit photo metadata | Yes (JPEG: caption, author, date; remove the place or everything) | No | Yes |
| Video player | Yes (swipes for place, brightness and volume; speed, repeat, next and previous, fill, turn, lock, sound tracks, subtitle timing, carries on where it was left) | Yes | Yes (full) |
| Music player with queue and playlists | Yes (.m3u8 playlists; plays on in the background) | Yes | Yes |
| Equaliser, lyrics | Yes | Yes | Yes |
| Music tag editor | Yes (MP3, FLAC, M4A; several at once) | Yes | Part (shows tags) |
| PDF viewer | Yes | Yes | Yes |
| PDF: join | Yes | ? | Yes |
| PDF: extract, split, rotate, export pages | No | No | Yes |
| Print | Yes (PDF, photos, text, web pages) | Yes | Yes |
| EPUB reader | Yes | Yes | Yes |
| Comic reader | Yes (cbz, cbr, cb7, cbt) | ? | Yes |
| Read aloud | No | Yes | Yes |
| Document scanner | No | No | Yes |

## 8. Apps, root and power tools

| Feature | Strata | MiXplorer | ReFile |
|---|---|---|---|
| App manager: back up, uninstall | Yes | Yes | Yes |
| Install split APKs, copy OBB | Yes | Yes | Yes |
| App parts (activities, permissions) | Yes | Part | Yes |
| Export / import app list | No | No | Yes |
| Root | Yes | Yes | Yes |
| Shizuku | Yes | Yes | Yes |
| Wireless debugging pairing | Yes | No | Yes |
| Terminal | Yes | Part (run scripts) | Yes |
| Logcat | Yes | No | No |

## 9. Security

| Feature | Strata | MiXplorer | ReFile |
|---|---|---|---|
| Vault | Yes | Part (encrypted folders) | Yes |
| Vault backup export / import | Yes (one locked file) | — | Yes |
| App lock | Yes (phone's lock, or its own PIN; no pattern) | Yes | Yes (own PIN, pattern, password) |
| Hide from recent apps | Yes | Yes | Yes |
| Search in the settings | Yes (nine short pages; finds a setting by other words too) | Not looked at | Yes |
| Settings backup | Yes (by hand, or a copy each week; with your own skins, covers and icon packs) | Yes | Yes (also scheduled) |

## 10. Look and customising

| Feature | Strata | MiXplorer | ReFile |
|---|---|---|---|
| Skins / themes | Yes | Yes | Yes |
| Icon packs | Yes | Yes | Part |
| Arrange menus, bars, side panel | Yes | Yes | Yes |
| Arrange Home | Yes (hold a card; four views by pinching; a size for each card, seen at once; each cloud and server is a card of its own) | — (no Home page) | Yes |
| Simple and Power modes | Yes | No | Yes |
| Swipe actions on rows | Part | No | Yes |
| In-app language | No | Yes | Yes |
| Dark theme on a schedule | Yes | No | Yes |
| Switch off viewers and tools you don't use | Yes | ? | ? |
| Custom date format | Yes (typed) | Yes (typed) | Part (presets) |
| Select by tapping the icon | Yes | Yes | No |
| Highlight visited folders | Yes | Yes | No |
| Press back twice to exit | Yes | Yes | No |
| Other app icons | Yes (eight) | No | Yes |

## 11. Home screen and system

| Feature | Strata | MiXplorer | ReFile |
|---|---|---|---|
| Folder shortcuts on the home screen | Yes | Yes | Yes |
| App icon menu (long-press) | Yes (Downloads, Share this phone, Recycle bin) | No | Yes |
| Widgets: storage, bookmarks, recent, folder | Yes | No | Yes |
| Shows as a place in Android's file picker | Yes (saved servers and clouds; off until switched on) | Yes | Yes |
| Tablet and foldable layouts | Yes | Yes | Yes |
| Updates itself from inside the app | Yes | ? | ? |

## Where Strata stands

- **Level with both:** connections, the main clouds, archives, batch rename, root and Shizuku, analyser, vault, skins,
  HTML viewer, EPUB reader, slide show, show on map, smart folders, change a file's date, quick look, drag and drop.
- **Ahead of both:** logcat, auto-off for servers, arranging Home by holding a card, one-tap delete in every viewer
  with a swipe to the next file.
- **Behind both:** Wi-Fi Direct (left for later), in-app language (set aside), read aloud (not wanted).
- **Behind MiXplorer only:** torrent server, extra clouds with their own sign-in (left out for now).
- **Behind ReFile only:** PDF page tools (not wanted),
  document scanner (set aside).
