# Settings in nine pages, and Home (26 Dec 2026)

## Settings

The owner found the one long page too long. Three layouts were drawn (`mockups/settings-reorganised.png`); he chose
**nine short pages with a search box**.

| Page | What is in it |
|---|---|
| Look | Light and dark, skins, app icon, toolbars and panels |
| File lists | Names, dates and sizes, marks and colours of folders, pictures of files |
| Getting around | Opening, Back, recent apps, selecting, gestures |
| Search and recycle bin | Search index, how long and how much the bin keeps |
| Transfers and tasks | Transfers at once, the screen-off permission, scheduled tasks, new-file notices |
| Security | App lock, keys for sharing files, signing keys, servers in Android's file picker |
| Features | Simple or Power user, and every feature's switch |
| Backup | Weekly copy, save, restore |
| Updates and about | Updates, version, licences |

- Every setting there was is still there, with its old stored value. Nothing has to be set again.
- The first page says how things stand ("App lock is off", "2 at once, no scheduled tasks").
- Search finds a setting by its name or by other words for it ("trash" finds the recycle bin), opens its page and lights
  the row up. Back returns to what was typed. New settings go into `SettingsList.kt`; `SettingsFinderTest` checks the search.

## Home

Reported by the owner; all three were faults:

| Reported | Cause | Now |
|---|---|---|
| Holding Home and tapping "S half" does nothing | While arranging, small cards were still drawn at full width | Cards show their true size at once and can be dragged beside each other |
| Clouds and servers can't be rearranged | All of them were one block, stacked | Each is a card of its own, with its own place, size and eye |
| Clouds look wrong when pinching | The cloud card had one layout for every size | A ring when small, a bar when full, more lines when large, one line in Lines |

Found while checking, and fixed:

- **Pairs of small cards swapped sides or left a gap** when scrolling back up. Android's staggered grid forgets the lanes
  of cards above the screen at the end of a short page. Home has few cards, so Strata now lays out all of them itself
  (`HomeLanes.kt`, placed by `HomePlaces`, which has tests). Dragging uses the same rule, so a card lands where it is held.
- Done scrolled out of reach while arranging; it stays now.
- The title bar stayed hidden when the page became short enough not to scroll.
- A hairline at the bottom of the storage ring.

## Found while testing the rest

- **Scheduled tasks never ran again after Android had dropped them.** It does so when an app is force-stopped, which some
  phones do when recent apps are cleared. Strata now gives them back when it opens, and a task given back doesn't run a
  second time right after a run. Test.
- **A tap on a locked file** (.age, .aes) offered Calendar and Contacts. It now offers to unlock it.
- **Folders made as root could be changed by every app** when the root manager starts programs without the usual limits.
- The Root card said "Not checked yet" while root was in use. "1 tables and views" is now "1 table".
- With text at double size, the arrow beside a long card title on Home was squeezed to a dot. The title gives way now.

## Seen on screen

Emulators only, on the release build: all nine pages, search, the row lighting up, Back; saving the settings to a file and
restoring them; text at double size; the skins Slate (day and night) and Seasons · Blossom.
