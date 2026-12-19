# Refile 1.9: what it offers, and what Strata takes from it

Source: the owner's copy of Refile 1.9 (`com.rhs.refile`, versionCode 16). Refile is closed source, so only its
on-screen texts were read (the English strings in its resources, about 8,600 of them). No code, pictures or
other files were taken from it. Everything below is written in Strata's own words and built independently.

## Themes

Refile's built-in skins: Aurora, Blueprint, Catppuccin, Holly, Nord, Sakura, Spooky, Synthwave, plus a
Refile default. Strata already has its own skin for each idea: Northern Lights, Drafting, Pastel
(Catppuccin palette), Evergreen, Arctic (Nord palette), Blossom, Pumpkin Night and Sunset Drive. Nothing to add.

Skin options in Refile that Strata does not have yet:
- A wallpaper choice per skin (skin's own, none, photo) with blur and fade.
- App icon that follows the skin.
- "Make dark colours from these" and "Make light colours from these" in the editor.
- A readability check that lists every pair below the contrast it needs, with "Fix automatically".
  Strata's skin editor already checks contrast; the list and the one-tap fix are new.
- A skin can suggest a layout (window tabs position, bottom toolbar, list or grid) and ask before applying it.

## Settings

Done now (see below): Simple and Power user modes, show file extensions, date format (Automatic,
Numeric, ISO) with "leave out this year", bottom folder toolbar, and settings backup and restore.

Still missing in Strata, roughly by value:
1. **Customise screen** for every bar: title-bar icons, bottom bar destinations (3 to 5), the floating
   button (New folder, New file, Paste, none), row swipes, the selection bar and the side panel's sections.
   Strata has menu editing for the ⋮ menu only.
2. **App lock** with fingerprint or face, lock after leaving, and "require unlock to show hidden files".
3. **Search index** for instant name search, with rebuild.
4. **Window tabs** position (above or below the title, or at the bottom) and sticky title bar and tabs.
5. **Group items by** (date, type, size) in lists.
6. **Show in the system file picker**, so other apps can open files through Strata.
7. **Notify about new files** in chosen folders.
8. Smaller ones: "Swipe past the last window" choice, dynamic row height, full brightness for photos,
   tap opens (open or select), confirm moves to the recycle bin, auto-empty the bin.
9. A searchable settings list, where a Power setting found from Simple mode offers to switch modes.

## Folders and other screens

- Folder appearance: a backdrop photo behind a folder's list, and "apply to subfolders". Strata has
  symbols, covers and colours, but neither of these.
- Folder compare with saved **sync pairs**, a preview of planned operations, and line differences.
  Strata's compare and sync work between two panes but cannot be saved and run again later.

## Done in this round (19 December 2026)

- New **Settings** screen (Home ⋮ › Settings, side panel › All settings): Experience, Names and details,
  Toolbars, Look and feel, Backup and restore, About.
- **Simple / Power user**: Simple hides Device (/), Elevated access (unless it is on), and in a folder's ⋮
  menu Go to folder, Copy path, New file from clipboard, Compare and Sync. Power is the default, so
  nothing changes for someone who already uses Strata.
- **Show file extensions** (folders always keep their full names), **date format** and
  **leave out this year**, used in every list and detail line.
- **Bottom folder toolbar**: New, Search, Refresh and View in place of the round button.
- **Backup and restore**: one JSON file with the look, layouts, menus, bookmarks and sorting. Never
  included: the AI key, the vault, servers and passwords, elevated access and wireless-debugging pairing.
  Restore only writes the known, secret-free settings files.
