# The premium file manager brief, mapped against Strata (21 December 2026)

The brief has 14 parts. Each line below was checked in the code, not assumed. **Have** = built and
working; **Partly** = built with a hole worth filling; **Gap** = missing; **Out** = left out on purpose.
Dropped by the owner and not to be proposed again: MEGA, Dhizuku, on-device AI, sora-editor, the APK toolkit.

## Part 1 and 13–14: design audits and workflow

Have: the apple-design skill reviews, rounds 1 and 2 (`2026-12-21-design-review.md`). Open from there:
startup time on a release build, photo viewer actions, a TalkBack walk-through.

## Part 2: look (ReFile direction)

Have: skin engine, Slate default, glass, light and dark, card system, gradient badges on Home and in the
side panel, refined empty states, one corner family. Nothing missing; polish continues through reviews.

## Part 3: file engine

| Item | State |
|---|---|
| Internal storage, multiple locations, tabs, two panes, bookmarks, recent, favourites, search, sort, filter, hidden files, batch selection, copy/move/rename/delete, new folder, properties, analyser, hashing, file compare, symlinks (paste as links), permissions (view and change) | Have |
| SD card and USB drives | **Partly**: found and shown on Home, but missing from the side panel's Places |
| Checksum verification | **Gap**: checksums are worked out and can be copied, but there is no "does it match this hash?" check |
| File ownership | **Gap**: Properties shows permissions, not the owner and group |
| Queues, progress, cancel, errors, conflicts, several at once, resume | Have |

## Part 4: archives

| Item | State |
|---|---|
| ZIP, 7z, RAR (read), TAR, GZ, BZ2, XZ, ISO; browse without extracting; extract some or all; create ZIP (password), 7z, TAR.GZ/XZ; test; numbered and WinZip multi-part archives | Have |
| Add files to an existing archive | **Gap** |

## Part 5: APK and apps (owner: "fill small gaps only")

| Item | State |
|---|---|
| Installed apps, APK details (name, version, label, target and minimum SDK, permissions, signature, native library ABIs, size), back up (extract), share, install through the system installer, split bundles, components | Have |
| Compare an APK with the installed version | **Partly**: says newer, older or the same; doesn't list what changes (permissions gained or lost, SDK levels, signer) |

## Part 6: access

Have: all-files access, SAF trees, Android/data and obb through the helper, root (optional, detected,
asked for), Shizuku, wireless ADB, a clear "Opened with root access" strip.

## Part 7: customisation

Have: themes, accents, icon sets and packs, folder looks, list/grid/compact, column count and icon size,
thumbnails, fonts, density, bottom bar or round button, row swipes, menu and bar arrangement, motion
settings, Arrange Home, bookmarks with groups.

## Part 8: gestures and motion

Have: row swipes, long press, drag and drop with drop targets, pinch, predictive back, animated
selection bar, haptics, system "Remove animations" respected.

## Part 9: power tools

Have: advanced search (kind, size, date, regex, content), batch rename, compare, checksums, FTP/FTPS,
SFTP, SMB, WebDAV, Google Drive, Dropbox, OneDrive, SAF clouds, Open with.

## Part 10: content scope

**Out, by the owner's choice:** the brief says not to build viewers; the owner chose to keep every
viewer (PDF, text, big text, hex, SQLite, CSV/JSON, Markdown, fonts, photo, video).

## Part 11: screens

Have: phones, tablets (pinned panel, two-column Home), foldables (hinge split, tabletop), landscape,
largest text (fixed in round 2).

## Part 12: speed and safety

Have: lazy thumbnails, loading rows, folder sizes and counts off the main thread, recycle bin, resume.
**To measure:** cold start on the phone with a release build (8–20 s on the emulator in debug).

## Work list, in order

1. **Done.** Side panel: SD cards and USB drives under Places, with their own badge, kept up to date as they
   come and go. Checked with a virtual SD card: listed, opens, leaves when unmounted.
2. **Done.** Properties: owner and group by name and number (Power mode), e.g. "u0_a213 (10213) · media_rw (1023)".
3. **Done.** Properties: "Check against a hash": paste or type one; says which checksum it matches, or that
   it matches none. Capitals, spaces and colons are fine. Checked with the file's real SHA-256.
4. **Done; seen on the emulator** with a newer Google Drive APK: version, Android levels, a permission dropped and the different signing key all shown. APK: "What the update changes" (or "What going back changes") lists the
   version, Android levels and the permissions gained or dropped compared with the installed app. Needs two
   versions of one app to see; the emulator had none.
5. **Done.** Archives: copy files in the browser, open a ZIP, 7z or .tar.gz/.xz/.zst, tap Paste: they go
   into the folder shown, replacing same-named ones. The new archive is written beside the old and swapped
   in only when complete. Unit test for all four formats; checked on the emulator (zip tests clean).
   Cut files aren't offered: an archive takes copies.
6. **Done.** Photo viewer: Share, Details and Delete along the bottom; Delete asks first and uses the recycle
   bin when it's on, then shows the next picture.
7. **Done.** Startup time on the phone: release build 0.3 s to first frame, debug build 1.4 s (see the design review).
