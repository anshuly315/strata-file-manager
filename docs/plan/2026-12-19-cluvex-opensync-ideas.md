# What to take from CluvexStudio's Strata and from OpenSync

19 December 2026. Both projects are read here for **ideas only**. CluvexStudio's Strata is AGPL-3.0 and
OpenSync has no licence, so none of their code, text, drawings or strings goes into our app. Everything
below is described as behaviour and is to be written afresh against our own `FileSystem` interface, using
libraries whose licences allow it.

## How they were read

Every source file in both projects was outlined: its classes, their public functions and its data models
(CluvexStudio's Strata: 298 files, about 52,000 lines; OpenSync: 128 files, about 25,000 lines). The data
models and the design-bearing files were read in full: toolbar zones, archive options, rename rules,
appearance settings, the sync pair and its remembered state, the sync engine's structure. Function bodies
were **not** all read line by line. Where an idea below depends on a detail of behaviour, that detail is
checked again when the feature is built.

OpenSync's gallery, photo editor, video editor and notes (about 20 files) were left out: the brief says
our app is a file manager and developer toolkit, not a media or document suite.

## From CluvexStudio's Strata

"Have" means our Strata already does it. Phase numbers are the roadmap's.

### Browsing and operations

| Idea | Have? | Plan |
|---|---|---|
| Toolbars in **zones**: every action sits in a zone (bar, overflow, hidden); the person drags actions between zones, each zone has a size limit, and an action that doesn't apply right now (Paste with nothing copied) is left out | Partly: menus can be hidden and reordered | Phase 7. Extend our menu ordering to the bottom bar and the selection bar, with zones and limits |
| Actions know when they apply (two files picked: Compare; a smali folder: Build DEX; a .jar: Convert to DEX) | Partly | Phase 3 and 4, as each tool arrives |
| **Drop rules**: one place decides whether a drop is a move, a copy or refused, and says why | Partly, inside the carry code | Phase 7. Pull into one tested rule in `core:vfs` |
| **Undo for a move** right after it | No | Phase 2 follow-up: the transfer log already knows sources and target |
| **Back and forward history** per pane | Back only | Phase 7 |
| Bookmarks in **named groups** | Flat list | Phase 7 |
| Per-folder sort order | Have | |
| **Symbolic and hard links**: make them, show where they point | Shows only | Phase 8, through the helper |
| **Mounts**: read the mount table, show read-only volumes, offer remount as writable with root | No | Phase 8 |
| Owner and group by name, change owner, change the modified time | Permissions only | Phase 8 |
| Folder statistics that count while you watch | Have | |
| Batch rename using a photo's **date taken** and an APK's **package, version and label** | No | Phase 5 follow-up: add `{exif}` `{package}` `{version}` to our template |
| Recycle bin kept per volume, with automatic clean-up after N days | Have (30 days) | Make the days a setting |
| Search by glob, with size and date filters and content hits shown in context | Have | |
| Settings backup and restore to a file | Skins only | Phase 7: one "appearance and settings profile" file |
| Start folder choice, UI density, date style, size units (1000 or 1024) | Density only | Phase 7 |
| Interface sounds that respect the ringer mode | No | Phase 7, off by default |

### Archives

| Idea | Have? | Plan |
|---|---|---|
| Formats to create: adds **TAR, TAR.BZ2, TAR.ZST** | ZIP, 7z, TAR.GZ, TAR.XZ | Phase 5 (zstd through zstd-jni, BSD) |
| **Compression level**: store, fastest … ultra | No | Phase 5 |
| **Hide file names** in an encrypted 7z | No | Phase 5. commons-compress cannot write an encrypted 7z header, so this needs our own header encryption; to be checked before promising it |
| 7z **password**, with the derived key remembered for the session only | ZIP passwords only | Phase 5 |
| **Edit a ZIP in place**: add, delete, rename entries without unpacking everything | No | Phase 5 (zip4j can do this) |
| **Multi-volume RAR** (`.part1.rar`, `.r00`) | Single RAR | Phase 5, if unrar5j supports volumes; otherwise pending |
| One archive per selected item ("compress each") | No | Phase 5 |
| Compare two archives entry by entry | No | Phase 3, with file compare |

### APK and developer tools (all Phase 4)

| Idea | Notes for our build |
|---|---|
| Signing v1 to v3 with a **key manager**: make a key, import JKS, PKCS#12 or PEM, export, rename, per-key fingerprints | apksig plus BouncyCastle (already a dependency). JKS is a documented format; we write our own reader |
| Show an APK's signers and compare them with the **installed app's signer**, so an update that would fail is flagged before installing | `PackageManager` signing info |
| "Is this newer, older or the same as what's installed" | Version codes |
| **Protection detector**: recognise packers by their tell-tale files and classes | Our own table of signatures |
| **Clone** with a new package name, label and a tinted icon | ARSCLib (Apache-2.0) for manifest and resources |
| **Split bundle** reading: which splits fit this phone's ABI, density and languages; XAPK manifest and where its OBB goes | Our installer already takes splits; add the choosing |
| Install through root or the helper when the normal installer refuses, with the failure explained in words | Our helper |
| DEX tree by package, class list, smali per class, **replace one class** in an APK | smali/baksmali/dexlib2 (BSD) |
| **DEX search**: by class, method, field, string or smali text | Over dexlib2 |
| Smali **outline** (fields and methods) and **jump to definition** from a reference under the cursor | Our own small parser |
| Smali folder → DEX, JAR → DEX (d8), DEX → JAR | smali, R8/d8 (BSD), dex2jar (Apache-2.0) |
| Java view of a class with a line map back to smali | jadx-core (Apache-2.0), in its own process with a memory cap |
| **Resource table editor**: list by type and qualifier, search, change a value, write back | ARSCLib |
| Binary XML decode and encode, in an APK or standalone | ARSCLib |
| A **build log** with steps, timings, warnings and errors, shown as the work runs | Our own; fits the new Transfers screen pattern |
| App list: launch, details, uninstall, extract the APK | Have most; add signer summary |

### Editors and viewers (Phase 3)

| Idea | Notes |
|---|---|
| Code editor on a real editor component with TextMate grammars and themes that follow the app's colours | sora-editor (LGPL-2.1) as a dependency |
| **Very large text files in pages**, by an index of line starts, so a 500 MB log opens at once | Our own, in `core:vfs` |
| Encoding and line-ending detection, convert between them, refuse to save what the encoding can't hold | We detect; add convert and the refusal |
| **Hex editor** over a random-access source, with edits kept as an overlay until Save, undo and redo, search in chunks, "inspect as" int/float/string, copy as hex/C array/Base64 | Our own, in `core:vfs`, testable without Android |
| **PDF reader**: tiles at zoom, text selection, search with snippets, outline, links, go to page, remembers where you were; password-protected files | Android's `PdfRenderer` gives pages; text selection and search need PDFium (BSD) through a small binding. Reader first, text later |
| **PDF merge** | pdfbox-android (Apache-2.0) rather than a hand-written PDF writer |
| Markdown with local images and links between files | mikepenz renderer (Apache-2.0) |
| Image viewer with sensible zoom steps, swipe through the folder's pictures | Have a viewer; add siblings |
| **Font viewer**: names, glyph count, sample text | Android `Typeface` plus the font's name table |
| **9-patch editor**: draw stretch and padding lines, preview at sizes, read and write compiled chunks | Our own; PNG chunk format is public |
| **Colour picker** with HSV, recent colours, copy as hex/CSS/Android | We have one in the skin editor; offer it as a tool |
| File compare: text diff with counts, binary by hash | java-diff-utils (Apache-2.0) |
| "Open as" another type, and remembered defaults per ending | Have |

### Network and sharing

| Idea | Have? | Plan |
|---|---|---|
| SFTP **host key change** warning with the old and new fingerprints | Remembers the key | Phase 8: show both fingerprints and ask |
| WebDAV with a self-signed certificate trusted by fingerprint | No | Phase 8 |
| **Network tools**: DNS lookup, HTTP request, ping, port scan, Wake-on-LAN, TLS certificate inspection, whois, NetBIOS names | Computer discovery only | Phase 8, one "Network tools" screen. Port scanning is limited to the phone's own subnet |
| Share server guards: stay inside the shared folder, LAN peers only, slow down repeated wrong passwords | Folder confinement only | Phase 8 |

### Termux, plugins, security

| Idea | Have? | Plan |
|---|---|---|
| **Run a file or a project in Termux**, with the command remembered per file, per project or per type; output shown in the app | No | Phase 8, through Termux's `RUN_COMMAND` (the person must allow it in Termux) |
| Language table: how to run, how to install what's missing, project templates | No | Phase 8, our own table |
| **Plugins** as other apps, found by an intent, trusted by signing-key pin, handed files through a provider | No | After Phase 8; needs its own design |
| **App lock** with a delay, hidden from recents, locks when leaving | Vault only | Phase 7 |
| Vault as a **file system** you browse like any folder; change password; biometric as a wrap of the data key | Vault screen | Phase 6: mount the vault under `/vault` like network mounts |
| File encryption with a header that states the key-derivation settings, so they can be raised later | Have AES files | Check ours records its parameters |

### Look

| Idea | Have? | Plan |
|---|---|---|
| Material colour **styles** from one seed (tonal, vibrant, expressive, fidelity, monochrome…) and **contrast levels** | Skins with full palettes | Phase 7: "Make a skin from one colour", with style and contrast, through material-kolor (MIT) |
| Corner scale as one slider over every shape | Per-skin numbers | Phase 7 |
| Icon shapes: cookie, clover, sunny, gem, puffy, arch | Six shapes | Phase 7, from androidx `graphics-shapes` |
| Shape morph on press and selection | Squeeze only | Phase 7 |
| Empty states and dialogs with a drawn "hero" in the skin's colours | Scenes behind lists | Phase 7 |
| Right-to-left care for paths and names | Not checked | Phase 7 |

## From OpenSync

| Idea | Have? | Plan |
|---|---|---|
| A **sync pair**: two folders (either may be remote), direction (to, from, two-way), conflict rule (newer, this side, that side, skip), delete what was removed, subfolders, include and exclude patterns | Compare and sync once, by hand | Phase 6 |
| **Remembered state**: each file's size and time on both sides after the last good run. A two-way run compares now against then, so it can tell "changed here", "changed there", "deleted here" and "both changed" apart | No | Phase 6. This is the heart of a safe two-way sync; kept in a small file per pair |
| When both sides changed: keep the loser beside the winner as "name (conflict date).ext"; two sides changed to the same content are not a conflict | No | Phase 6 |
| Time tolerance for file systems with coarse clocks; no ':' in conflict names because SMB can't store it | No | Phase 6 |
| **Schedule**: by hand, every N minutes, or daily at a time on chosen weekdays; only on Wi-Fi; only while charging | No | Phase 6, WorkManager |
| A **log per run**: what was copied, deleted, skipped and why | Transfers log (new) | Phase 6: runs appear in Transfers |
| Live progress of a running sync, shared by the screen and the notification | Have for operations | Reuse |
| **Preview** before the first run | Have for one-off sync | Phase 6: always for a new pair, and whenever a run would delete |
| "Test connection" on the account form | No | Phase 8 |
| **S3** storage | No | Later, only if wanted |
| Upload progress as a wrapped stream | Have | |
| Share inbox: files sent from other apps wait for a folder to be chosen | Have a save target | Check the many-files case |
| Settings backup | See above | Phase 7 |
| In-app update check | No | Not planned: privacy-first, and F-Droid or GitHub handles updates |

Left out on purpose: notes, note widgets, PDF annotate/sign/forms, gallery and editors.

## What this changes in the roadmap

- **Phase 3** gains: paged large-text files, 9-patch editor, font viewer, archive compare, PDF merge.
- **Phase 4** gains: key manager with JKS/PKCS#12/PEM, signer comparison against the installed app, protection detector, DEX search, smali outline and jump-to-definition, build log.
- **Phase 5** gains: compression levels, 7z passwords, edit ZIP in place, compress each, TAR/TAR.BZ2/TAR.ZST, rename by EXIF and APK info.
- **Phase 6** gains: the remembered-state two-way sync, conflict copies, schedules with Wi-Fi and charging conditions, vault as a browsable location.
- **Phase 7** gains: toolbar zones, bookmark groups, pane history, one-colour skin maker with styles and contrast, more icon shapes, app lock, settings profile.
- **Phase 8** gains: network tools, Termux run with remembered commands, links, mounts and remount, owner and time editing, host-key change warning.

Two things need checking before they are promised: hidden file names in 7z (the library can't write them)
and multi-volume RAR.

## Apple's guidelines, as a check on the look (Phase 7)

Source: `dickwu/apple-design-skill` (MIT), which carries Apple's Human Interface Guidelines pages. Read so
far: its Liquid Glass guide and checklist, and the headline rules of Motion, Playing haptics, Loading and
Progress indicators. It is written for Apple platforms; where it differs from Android (back gesture, system
bars, Material components), Android's way stands.

How Strata measures up, and what to do:

| Apple's rule | Strata now | Phase 7 work |
|---|---|---|
| Glass only on floating controls and navigation, never on cards, rows or backgrounds | Meets it: glass is used for the bars, path capsules and the New folder button only | Keep it so. New floating bars may be glass; lists and cards may not |
| Few glass surfaces; no glass stacked on glass | Meets it | Menus and sheets opened over a glass bar must not add a second glass layer |
| Clear glass only over media; text-heavy surfaces need the frosted kind | Crystal and Liquid skins use clear glass over file names | Raise frost automatically where text sits under clear glass, or dim behind it |
| One or two tinted actions per view; labels stay one colour over busy content | Not checked | Audit each screen's accent use |
| Opaque fallback, stronger borders for high contrast, no morphing under reduced motion | Reduced motion: done in Phase 1. No opaque fallback, no contrast setting | Follow Android 14's contrast setting; add "Solid bars" as the glass fallback, also used in power saver |
| Content fades where it meets a bar | Hard edge | Add a short fade under glass bars |
| Touch targets never below the minimum (Android: 48 dp) | Not checked | Audit the tab close buttons and path capsules |
| Motion has a purpose, is brief, can be cancelled, and is sparing on frequent actions | Mostly; row rise-in plays on every folder open | Rise-in only on the first open of a folder in a session, in Subtle mode not at all |
| Haptics match their meaning, are consistent, sparing and optional | Has settings and named kinds | Audit every call site against one table of meanings |
| Prefer a measured progress bar; keep it moving; keep it in one place; let people stop it, and say what stopping costs | Meets most since Phase 2 | Say on Cancel that the part-copied file is removed, and on Pause that it is kept |
| Show something at once; let people do other things while it loads | Skeleton rows; operations run in the background | Nothing |
