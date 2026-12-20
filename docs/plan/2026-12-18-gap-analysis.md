# Strata: reference study, gap analysis and roadmap

18 December 2026. Branch `strata-polish` (local). No code changed for this study.

## Progress and corrections (19 December 2026)

- **20 December:** several transfers at once, and tablets and foldables (pinned side panel, Home in two columns, settings at a reading width, panes at a foldable's hinge) are done and pushed. **Dropped for good by the owner:** MEGA, Dhizuku, on-device AI and a faster editor (sora-editor), as well as the APK toolkit. Don't propose them again.
- **Done:** Phase 1 (`3e9a875`) and Phase 2 (`1fbcad1`), plus 16 built-in MiXplorer themes (`aa36468`).
- **Correction, skeleton loading:** Strata already had it (`LoadingRows`, shown only when a folder is slow). Section 4 was wrong to call it missing. Nothing needed building.
- **Correction, reduced motion:** Compose already shortened animations to nothing under Android's "Remove animations". What was missing was Strata's own logic: rows still rose in one after another, the shimmer still ran, and the settings still said "springy". Phase 1 fixed that.
- **Not done in Phase 2:** several transfers running at once. The queue still runs one at a time; the strip, notification and conflict prompt are all built around one running job. It stays on the list.
- **Not done in Phase 1:** shared motion tokens replacing loose `tween` calls. On inspection all of them already live in `app/.../motion`, so there was nothing scattered to gather.
- The ideas taken from CluvexStudio's Strata and OpenSync, and how they change phases 3 to 8, are in `2026-12-19-cluvex-opensync-ideas.md`.
- **Done, Phase 3 (viewers):** PDF reader with password-protected files on Android 15+, and joining PDFs; hex editor; SQLite browser with queries and opt-in changes; CSV/TSV table; reader for text of any size; compare two files or two archives; JSON/XML tree; Markdown page; font viewer. The editor now reads older encodings safely and can change encoding and line ends. Commits `3320064` to the Phase 3 tip.
- **Moved out of Phase 3:** the 9-patch editor goes to Phase 4, beside the other APK resource tools. Replacing the editor with sora-editor is dropped (owner, 20 Dec): the current editor works and has colours, find and replace; files too big for it now open in the large-text reader. It is worth revisiting only if the editor proves slow on files near its 512 KB limit.
- **Done after Phase 8, PDF text:** search, contents, links and "Copy this page's text" were already in; now text can be selected on the page itself: hold a word, keep holding and move (or drag the handles) to pick more, then Copy, Share, Find or the whole Page. Read with pdfbox; scanned pages say they have no text.
- **Gap found:** the app has no list of the libraries it uses and their licences (needed for Apache-2.0 and others). Add an "Open-source licences" screen in Phase 8.
- **Done since Phase 3 (the owner's requests, 19 December):** PDF find, contents, links and copy; the owner's theme files as built-in themes, each with a light and a dark mode, in one Skins list; grid sized by column count with sideways and up-down pinches; `/sdcard` opening under its real path; Home with colour badges, Arrange Home, a "From apps" card with the owner's own folders, kinds inside each category, and a Bookmarks card; the analyser as a ring with a key and breadcrumbs.
- **Local-only icon packs:** the Windows 11 pack and the theme files' own icons are built by `tools/iconpacks/windows11.py` and `mixthemes.py` into git-ignored asset folders. They are not ours to share, so a build made with them must not be published.
- **Still to check on a phone:** a theme's own icons in the browser, the Windows 11 pack in the icon picker, and the real two-finger pinch (touch injection is not permitted on the test phone, so only the View options buttons were exercised).
- **Checked on the phone since:** a theme's own icons in the browser, the Windows 11 pack in the icon picker, PDF find, the analyser's top line. Still unchecked: the real two-finger pinch.
- **Phase 4 started (`core:apk`):** binary XML decoder, resource table reader, APK facts and install advice, all our own code with tests against a fixture APK. The APK screen shows what will stop an install, the signature and whether it matches the installed app, what is inside by kind, the app's parts, the manifest as XML and the resources as a table.
- **Done, Phase 4 split bundles:** an .apks, .xapk or .apkm shows its parts sorted into main app, processor, screen size, language and feature; the parts this phone needs are ticked as the Play Store would choose them, each part left out says why, and only ticked parts are installed. Game data (.obb) in an .xapk is pointed out. Tested on the phone with a 20-part .xapk (4 parts chosen); the install itself was not run.
- **Done, Phase 4 signing:** apksig 8.13.2 (Apache-2.0). Key manager (make RSA 2048/4096 keys, bring in .p12/.pfx/.bks or .pk8 + certificate, export as password-protected .p12, rename, remove); keys kept in a PKCS#12 file whose random password is sealed by the phone's keystore. The APK screen checks signatures with Android's rules and signs an APK, or a bundle's ticked parts into one .apks, with v1/v2/v3. Tested on the phone: made a key, signed an APK, the copy verified as v2 + v3; test key and copy removed.
- **Phase 4 still to do:** signer summary in the installed-apps list; DEX tree and smali; Java view; resource editing; clone; build log; 9-patch viewer. A treemap view for the analyser is added to Phase 6.

## 1. How this was done, and its limits

- **Strata today:** I read the module layout, every file's header doc, the navigation, the skin, motion, glass and operations code, and the dependency catalogue. I also ran the core unit tests: 72 ran, 2 failed and 4 were skipped. The two failures (`FolderSizesTest.findsFoldersByPath`, `StorageScanTest.listsRecentLargestAndOldDownloads`) are the ones already known on `daa481a`.
- **Reference projects:** I shallow-cloned each one into `D:\Repos\_scratch\refs`. For each I read the licence, the README, the dependency list and its package layout. I read the source where a feature mattered: APK tooling, motion, the transfer engine and archives. I did **not** read every file. MP Manager alone has about 4,200 source files. So where this document says a project "has" a feature, that comes from its code layout and dependencies plus a spot-check of the source, not a full audit.
- **NovaFiles:** `xan45/NovaFiles` no longer exists. The project now lives at `xan45/NovaFiles-2.0`, and that is the version studied here.
- **ReFile Manager:** no repository was given, so it stays a visual reference only. That matches the "Refile look" direction already chosen for Strata.

## 2. Main finding: Strata already covers most of the brief

Strata is no longer the "Milestone 1" app its README describes. It has about 36,000 lines of Kotlin in four modules (`app`, `core:vfs`, `core:skin`, `core:net`). Much of what the brief asks for already works:

| Area | Already in Strata |
|---|---|
| Browsing | Tabs (duplicate, close), two panes on wide screens, breadcrumbs, sort/filter, hidden files, bookmarks (reorderable), recent folders, colour tags, folder previews, folder badges, `.strata` per-folder settings, MiXplorer `.foldericon`/`.nopreview` |
| Operations | Copy, move, rename, delete, new file/folder, conflict prompt, cancel, foreground service, drag-and-drop (carry with drop targets), recycle bin, batch rename with preview, split, AES file locking, shred |
| Search | Recursive name search, content search, plain-language search ("big videos from last week in Download") |
| Storage | Storage scan, largest/recent/old downloads, duplicates (size then hash), folder-size analyser |
| Access | All-files access, SAF document trees, root (libsu), Shizuku, and its **own wireless-ADB helper** (libadb). None of the references has that. Plus a routing file system that sends each path to the right backend, and Android/data and obb through the helper |
| Archives | Opens ZIP, 7z, RAR, TAR, TAR.GZ/BZ2/XZ, GZ, BZ2, XZ. Creates ZIP (with password), 7z, TAR.GZ, TAR.XZ. Archive-as-folder screen with partial extract |
| APK | APK info screen, split-APK install through PackageInstaller sessions, installed-apps screen |
| Editors/viewers | Text editor with syntax colours, photo viewer, video player with subtitles, properties with checksums and permissions |
| Network | FTP/FTPS, SFTP, SMB 2/3 with computer discovery, WebDAV, Google Drive, Dropbox, OneDrive, SAF cloud trees, an FTP server, a web/WebDAV share with a QR code, LocalSend-compatible nearby sharing, and saved connections encrypted with a Keystore key |
| Security | Vault with a biometric-bound key |
| Look and feel | A skin engine (13 built-in skins, JSON import/export, MiXplorer `.mit` import, a skin editor with live preview, photo-derived palettes), glass (Kyant backdrop: blur, frost, tint, grain, shine, rim, refraction), 12 fonts, 5 icon sets, custom icon packs, icon shapes, folder colours/symbols/covers, a motion engine (still/smooth/springy plus speed), press feel, predictive back, sliding tab pill, list rise-in, haptics settings, swipe rows, fast scroller, pinch to resize the grid |
| AI | Optional online name suggestions, with the user's own key stored encrypted |

So the work ahead is mostly **deepening**: the APK/developer toolkit, the transfer engine, viewers, adaptive layout and a more rigorous motion system. It is **not** a rebuild. Nothing in this plan replaces working code.

## 3. Licences: what may be reused

Strata is GPL-3.0.

| Project | Licence | What we may do |
|---|---|---|
| MP Manager | GPL-3.0 | Code may be reused with attribution. Its vendored libraries (ARSCLib, apksig, smali/dexlib2) are Apache/BSD; use them as Maven dependencies, not copies. **Avoid its MuPDF (AGPL).** |
| **CluvexStudio/Strata** | **AGPL-3.0** | **Study only. Do not copy code.** AGPL can be combined with GPL-3 (GPLv3 §13), but the AGPL parts would bring the network-use clause into our app. Its *library choices* are all permissively licensed, and those we can use. |
| Voyager | GPL-3.0 | Compatible |
| Ordo | GPL-3.0 | Compatible. Its llama.cpp is MIT. |
| RippleFiles | MIT | Reusable with the copyright notice kept |
| XFiles | GPL-3.0 | Compatible |
| Prism | GPL-3.0 | Compatible |
| Amaze | GPL-3.0 | Compatible |
| **OpenSync** | **No licence file** | **Ideas only.** No licence means all rights reserved, whatever its README says about being clean-room. |
| NovaFiles-2.0 | Apache-2.0 | Compatible (one-way into GPL-3) |
| NFile | GPL-3.0 | Compatible, but it is Flutter, so only ideas carry over |

Libraries worth adopting (check each licence again when adding it): jadx-core (Apache-2.0), smali/baksmali/dexlib2 (BSD-3), apksig (Apache-2.0), ARSCLib (Apache-2.0), bundletool (Apache-2.0), zstd-jni (BSD-2), sora-editor (**LGPL-2.1**, fine as a dependency), java-diff-utils (Apache-2.0), Coil 3 (Apache-2.0), telephoto (Apache-2.0), material-kolor (MIT), mikepenz markdown renderer (Apache-2.0), Apache POI (Apache-2.0, large), PDFium through Android's `PdfRenderer` (built in) instead of MuPDF.

When code is reused, the file says where it came from, as Strata already does for Lede, and the README credits it.

## 4. Feature matrix across the nine projects

Key: ● strong · ◐ partial · ○ absent · **best** = the implementation to learn from.

| Feature | Strata now | MP Mgr | Cluvex Strata | Voyager | Ordo | Ripple | XFiles | Prism | Amaze | OpenSync | Best reference |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Dual pane | ● | ● | ● | ○ | ○ | ◐ | ● tree | ○ | ○ | ○ | **XFiles** (other pane is the destination; pager on phones) |
| Tabs/sessions | ● | ● | ○ | ● sessions | ○ | ○ | ○ | ● | ● | ○ | Strata's own |
| Archive as folder | ● | ● | ● | ○ | ◐ | ● | ● | ◐ | ● | ○ | **XFiles** (multi-core zip, CRC checks, Zip-Slip guard) |
| Search inside archives | ○ | ● | ○ | ○ | ○ | ○ | ◐ | ○ | ○ | ○ | MP Manager |
| zstd, lz4, iso, deb | ○ | ◐ | ● | ○ | ○ | ○ | ● | ○ | ○ | ○ | Cluvex Strata (zstd-jni), XFiles |
| APK sign / verify | ○ | ● | ● v1–v3 | ○ | ○ | ○ | ◐ | ◐ apksig | ○ | ○ | **MP Manager / apksig** |
| DEX/smali, JADX | ○ | ● | ● | ○ | ○ | ○ | ○ | ○ | ○ | ○ | **MP Manager** (ARSCLib + dexlib2 + jadx) |
| Manifest/resources | ◐ read | ● edit | ● | ○ | ○ | ○ | ◐ components | ○ | ○ | ○ | MP Manager (ARSCLib) |
| AAB/XAPK + OBB install | ◐ | ● | ● | ○ | ○ | ○ | ● aab | ○ | ○ | ○ | **XFiles** (bundletool into the session) |
| App manager, components | ◐ | ● | ● | ○ | ○ | ○ | ● | ○ | ● | ○ | XFiles |
| Hex editor | ○ | ● | ● | ○ | ○ | ○ | ○ | ○ | ○ | ○ | Cluvex Strata (design only, AGPL) / MP Manager |
| SQLite viewer | ○ | ● | ○ | ○ | ○ | ○ | ○ | ○ | ○ | ○ | MP Manager |
| Code editor | ◐ own | ● | ● sora | ○ | ○ | ○ | ○ | ● sora | ◐ | ○ | **sora-editor** |
| PDF viewer | ○ (thumbs) | ● MuPDF | ● PDFium | ○ | ● | ● | ○ | ● | ○ | ◐ | Android `PdfRenderer` (no AGPL) |
| DOCX / Markdown / CSV | ○ | ◐ | ◐ md | ○ | ◐ | ● docx | ○ | ○ | ○ | ○ | RippleFiles (POI), mikepenz markdown |
| File compare | ○ | ● | ○ | ○ | ○ | ○ | ○ | ○ | ○ | ○ | java-diff-utils |
| Logcat / shell / Termux | ○ | ● | ● termux | ○ | ○ | ○ | ○ | ○ | ◐ | ○ | MP Manager; Termux `RUN_COMMAND` |
| Network clients | ● | ● | ● | ● | ● | ● | ◐ SAF | ◐ | ● | ● | Strata's own (Voyager for range-read WebDAV) |
| MEGA | ○ | ○ | ○ | ○ | ○ | ● SDK | ○ | ○ | ○ | ○ | RippleFiles (native SDK, heavy) |
| Persistent transfer queue | ○ in-memory | ◐ tasks | ○ | ◐ | ○ | ◐ | ◐ | ○ | ◐ | ● Room + Work | **OpenSync ideas** (no code) |
| Pause / retry / history | ○ | ◐ | ○ | ○ | ○ | ○ | ○ | ○ | ○ | ◐ | new work |
| Scheduled sync | ○ | ○ | ○ | ○ | ○ | ○ | ○ | ○ | ○ | ● | OpenSync ideas, WorkManager |
| Storage treemap | ◐ analyser | ○ | ○ | ○ | ● | ● cards | ○ | ○ | ○ | ○ | **Ordo** |
| Video poster cache | ◐ memory | ◐ | ● Coil | ○ | ● | ● | ● **disk** | ● | ● | ● | **XFiles** (disk-cached frames and APK icons) |
| Metadata (EXIF/codec) | ◐ | ● | ◐ | ◐ | ● | ◐ | ● | ○ | ◐ | ● | XFiles "Details" |
| Reduced-motion setting | ○ **gap** | ◐ | ○ | ○ | ● | ● | ○ | ○ | ○ | ○ | **RippleFiles** `isReducedMotion()` |
| Motion modes | ● off/calm/lively | ○ | ◐ | ○ | ● full/subtle/off | ● | ○ | ○ | ○ | ○ | Strata + Ordo naming |
| Predictive back | ● | ○ | ◐ | ○ | ◐ | ● | ◐ | ○ | ○ | ○ | RippleFiles, Strata |
| Shape/corner controls | ● | ○ | ◐ | ○ | ◐ | ● **cookie, superellipse, morph** | ○ | ○ | ○ | ○ | **RippleFiles** `CookieShape.kt` (MIT) |
| Expressive wavy progress | ○ | ○ | ● | ○ | ◐ | ○ | ● | ○ | ○ | ○ | M3 `LinearWavyProgressIndicator` |
| Adaptive window classes | ◐ "wide" flag | ◐ | ● adaptive | ○ | ○ | ● adaptive | ◐ pager | ○ | ○ | ○ | Cluvex Strata / RippleFiles (M3 adaptive libs) |
| Glass | ● **best** | ○ | ○ | ○ | ◐ BlurView | ○ | ○ | ○ | ○ | ○ | Strata's own |
| Skin engine / import-export | ● **best** | ◐ | ○ | ○ | ◐ | ◐ | ○ | ○ | ◐ | ○ | Strata's own |
| On-device AI commands | ○ | ◐ MCP | ○ | ○ | ● llama.cpp, plan then confirm | ◐ | ○ | ○ | ○ | ○ | **Ordo** |
| Dhizuku | ○ | ● | ○ | ○ | ○ | ○ | ○ | ○ | ○ | ○ | MP Manager |

Two things no reference has: **shared-element transitions** (none uses `SharedTransitionLayout`) and **skeleton loading**. RippleFiles has one shimmer; the rest have none. Both would be original work.

## 5. Gaps, by priority

**P0: foundations other work depends on**

1. **Unified motion system that respects system settings.** Strata never reads `ANIMATOR_DURATION_SCALE`. Under the system's "Remove animations" it still animates. The fix is to fold the system scale into `SkinMotion`. A system scale of 0 forces Off. The three modes become **Expressive / Subtle / Off**, mapped onto today's Lively / Calm / Off, so existing skins keep working. Add the motion tokens RippleFiles names (spatial fast/default/slow, effect fast/default) to replace scattered `tween(...)` calls.
2. **Persistent transfer engine.** Today `Operations` is one in-memory serial queue. It loses its work if the process dies and has no history, retry, pause or parallelism. Copies also write straight to the target name. The replacement: a Room-backed job table; write to `name.strata-part` and rename on success, so a half-copied file never looks complete; resume by byte offset where the backend can seek (local, SFTP, FTP `REST`, SMB); per-queue concurrency; retry; and a history screen. The existing `FileSystem` interface stays.
3. **Adaptive layout.** Replace the single "wide" check with M3 window size classes (compact, medium, expanded) and fold posture. Dual pane becomes automatic from medium up, with a setting to override.

**P1: the power-user core**

4. **APK and developer toolkit**, as a new module `:tools:apk`. Signing v1–v4 and verification (apksig); manifest and resources, read then edit (ARSCLib); DEX browsing and smali edit/rebuild (dexlib2/smali); Java view (jadx-core, run in its own process with a memory cap); APK compare; native library list; privacy audit (permissions and trackers); clone with a new package name; app backup and restore; AAB/XAPK/OBB install (bundletool); component enable/disable through the helper.
5. **Viewers**: PDF (`PdfRenderer`), hex view then editor, SQLite browse then edit (Android's own sqlite), JSON/XML tree views, CSV table, Markdown, a log viewer and file compare. The code editor moves to sora-editor, which handles large files and TextMate grammars, while keeping Strata's colours.
6. **Archives**: zstd, lz4, iso, deb/ar, search inside archives, integrity test, split archives (zip4j), archive conversion, and multi-core zip creation (XFiles' approach).

**P2: depth and polish**

7. **Storage centre**: a squarified treemap (Ordo's idea), empty folders, unused APKs, cache where reachable, and storage history (a snapshot per scan). Every clean-up opens to a list of exactly what goes, and items go to the recycle bin.
8. **Sync**: scheduled one-way and two-way sync (WorkManager), with a preview and conflict report before anything runs. `FolderSync.kt` already does the comparing.
9. **Presentation**: a disk cache for thumbnails, video posters and APK icons (Coil 3 plus a disk cache keyed by path, size and mtime), configurable thumbnail size, and Details with EXIF and codec info.
10. **Shell, logcat and Termux** (`RUN_COMMAND`, which needs the user to allow it in Termux). SELinux context read (`ls -Z` through the helper) and symlink creation through the helper.
11. **Customisation studio**: Strata's skin editor already does most of this. To add: toolbar and bottom-bar arrangement (Strata's menu ordering already exists and can be reused), gesture mapping, corner-radius and icon-shape controls (cookie and superellipse shapes from RippleFiles, MIT), "appearance profiles" (a skin plus tweaks in one export), and wallpaper colours on Android 12 and later.
12. ~~On-device AI file commands~~ **Dropped** by the owner on 20 Dec.

**P3: only if wanted**

13. ~~MEGA~~ **Dropped** by the owner on 20 Dec.
14. ~~Dhizuku~~ **Dropped** by the owner on 20 Dec.

## 6. Design system: what to build on top of what exists

The skin engine, glass, press feel, predictive back and sliding pill stay. The direction stays **Refile first**. RippleFiles supplies its shape and motion vocabulary, not its brutalist look.

| Brief item | Plan |
|---|---|
| Glass | Keep Kyant backdrop. Add a **blur-intensity** slider and an automatic step-down for low-RAM phones and power saver. Above 120 rows, skip blur behind lists and use frost only. |
| M3 Expressive | Add the Expressive motion scheme, the wavy progress indicator for transfers, `LoadingIndicator` for folder loads over 150 ms, and shape morphing for the FAB and selection checks (androidx `graphics-shapes`). |
| Floating nav and indicators | Strata's `SlidingPill` grows into a floating glass bottom bar whose indicator follows the finger. It hides on scroll and returns on the slightest upward scroll. |
| Folder opening | Shared-element transition: the tapped folder's icon grows into the new screen's title. Going back, predictive back runs it in reverse. |
| Grid ↔ list | `animateItem()` with shared bounds per item key, so each file moves to its new place instead of the whole list cross-fading. |
| Lift and scale | Already in `PressFeel`. Add a small lift (elevation and 2 % scale) on long press, before the drag starts. |
| Skeletons | Rows shaped like file rows with a shimmer, shown only if a listing takes longer than 120 ms (network, Android/data), so fast folders never flash. |
| Large folders | Stable keys, `contentType`, thumbnails decoded off the main thread at the cell's exact size, and no rise-in animation past the first screenful. This already works that way and stays so. |
| Haptics | Already in `Feel`. Tie haptics to meaningful moments only: drop accepted, selection start, threshold crossed on a swipe, operation finished. |
| AMOLED | A true-black option for every dark skin, not only for some skins. Glass over black uses a raised rim so edges stay visible. |
| Reduced motion | System scale 0 means Off everywhere. Subtle keeps fades and position changes but drops bounces, ambient motion and parallax. |

Every motion setting goes on one **Appearance & motion** screen with a live preview pane, the one the skin editor already has.

## 7. Roadmap

Each phase builds, passes the core tests and is checked on the phone with screenshots before the next one starts. Work stays local on `strata-polish`.

| Phase | Contents | Rough size |
|---|---|---|
| **1. Motion & adaptive foundation** | System reduced-motion; Expressive/Subtle/Off; motion tokens replacing loose tweens; window size classes and auto dual pane; skeleton loading; wavy transfer progress | 1–2 sessions |
| **2. Transfer engine** | Room job table, `.strata-part` writes, resume, retry, concurrency, history screen, recovery after a crash | 2–3 sessions |
| **3. Viewers** | PDF, hex, SQLite, JSON/XML/CSV/Markdown/log, compare | 2–3 sessions |
| **4. APK toolkit** (new module) | Sign/verify, manifest/resources, DEX/smali, jadx, compare, backup, AAB/XAPK | 4–6 sessions; adds roughly 15–25 MB to the APK |
| **5. Archives** | zstd/lz4/iso/deb, search inside, test, split, convert, multi-core zip | 1–2 sessions |
| **6. Storage centre & sync** | Treemap, history, clean-up lists, scheduled two-way sync with preview | 2 sessions |
| **7. Customisation studio** | Bars, gestures, shapes, profiles, wallpaper colours, shared-element folder open, grid↔list morph | 2–3 sessions |
| **8. Shell, logcat, Termux, SELinux, symlinks** | Through the existing helper | 1–2 sessions |
| Dropped (20 Dec) | MEGA, Dhizuku, on-device AI, sora-editor, APK toolkit | not to be done |

The APK size grows mostly in phase 4 (jadx and smali). If that matters, the toolkit can be kept out of a "lite" build flavour.

## 8. Things Android will not allow

These will be labelled clearly in the app:

- **Android/data and obb, Android 14 and later:** reachable only through root, Shizuku or the wireless-ADB helper. Plain SAF is blocked. Strata already routes this correctly.
- **System folders:** read-only without root. Writing to `/system` needs root and usually a remount, which may fail on dynamic partitions.
- **Copying between two remote servers:** the data passes through the phone. There is no server-to-server copy, except within one cloud (for example, Drive to Drive).
- **Pause/resume:** works only where the protocol can seek. On WebDAV it depends on whether the server accepts ranged writes, which most don't, so those uploads restart.
- **Cache clean-up:** other apps' caches can't be cleared without root or the helper.
- **APK editing:** a rebuilt APK must be re-signed with a different key, so it can't update the original installed app.
