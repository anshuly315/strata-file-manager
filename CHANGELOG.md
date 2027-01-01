# Changelog

What changed for people who use Strata, newest first. The version is the number of commits, so many numbers were never
published. The headings are days of work, with the version each day ended on.

## 0.2.363 · 1 January 2027

**Fixed**
- The note under Two panes in the side panel has the panel's whole width. It was squeezed into five short lines

## 0.2.362 · 1 January 2027

**Fixed**
- Two quick taps on the menu button no longer press what slides past under the finger. It could switch the app between light
  and dark, or open a folder

**Added**
- Progress and storage bars come in three kinds: solid, blocks and a wave. Windows Fluent, Win Explorer, Classic, Terminal and
  Dot Matrix have blocks, Expressive the wave, every other skin the solid bar. The choices under Icons on the Skins page
  change it for any skin
- Hold a row or a section's title in the side panel to take it out of the panel. Nothing is deleted and accounts stay signed
  in. Settings › Look › Toolbars and panels lists every row, to take out or put back
- Google Drive, Dropbox, OneDrive and MEGA have their own marks in the side panel, on Home and on the Network screen

**Changed**
- The side panel is a sixth narrower. As it opens, the page behind moves aside with it, more slowly, and blurs
- Saved clouds and servers have a section of their own in the side panel, Network, which is there when something is saved
- The side panel no longer lists Downloads, Camera, Pictures, Documents, Music, Movies and the Network screen. Home leads to
  all of them, and Settings › Look › Toolbars and panels puts any of them back in the panel

## 0.2.360 · 1 January 2027

**Fixed**
- App lock: the lock page hides Strata completely. With Windows Fluent by day, and skins made from it, the screen underneath
  could be read faintly through it
- The phone's clock and battery can be read on the lock page. They were white on light grey over a dark title bar

**Added**
- The Cream skin, under Soft colours: Dracula's day colours, with a warm brown night side

**Removed**
- The Dracula skin, with its icons. If you used it, Strata now shows Cream

## 0.2.358 · 1 January 2027

**Fixed**
- Glass skins with a dark title bar by day, such as a copy of Windows Fluent: the title, its buttons, the phone's clock and the
  words on the bottom bar are white on Home and every other screen with a solid bar. They were black there
- Dark blue symbols are clearly lighter on a black or dark page, such as Vault, Network and Settings in Tools with Windows
  Fluent's pictures. The other colours, and every skin by day, are as they were

## 0.2.355 · 31 December 2026

**Fixed**
- Every skin was measured again, by day and by night, in every accent, on true black and with clear or frosted glass:
  - The line under a screen's title, such as the count in Installed apps, could not be seen in Cinnamon, Orchid, Ocean, Purple
    and Space at night
  - "Undo" on the message strip was pale
  - Glass bars by day show the page's own light colours. In Northern Lights and Sunset Drive they came out dark and dull, with
    the path hard to read
  - File symbols no longer fade into the page (Frost, Crystal, Pastel, Arctic)
  - Symbols on pale tiles are black instead of white, and tiles that were a little too light are a shade deeper
  - "Cancel" and other words in the accent colour can be read in dialogs with every accent
  - The phone's clock and battery are white over dark title bars, such as those of Windows Fluent and Blue by day, and in the
    photo, video and comic viewers

## 0.2.353 · 31 December 2026

**Added**
- A back swipe shows where it leads: the folder or screen before this one lies behind, and this one comes away as a card.
  Folders from memory only; where the last one isn't known any more, the screen shrinks as before

**Changed**
- Square skins are square everywhere: panels, highlights, rows in lists and the round button follow the skin's corners
- Every pop-up, fold and player bar moves the way the skin and the Motion setting say, and stands still when Motion is off
- Swipe to delete writes in black or white, whichever reads better on the skin's red
- The colour dots in the skin editor, the crosses on tabs, the arrows of the folder tree and the keys of the SSH screen are
  easier to hit

**Fixed**
- Hex editor: with large text the bytes printed over each other. Rows are now as long as fits, and the last row stays in line
- Tables: columns grow with the phone's text size, and TalkBack says which column a value is in
- Database viewer: a file that isn't a database no longer offers queries and changes, and the query starts with the cursor at
  its end
- Analyser map: names are black or white, whichever can be read on the box, and no longer run into each other
- Tools: a long name such as "Installed apps" lost its last word in skins with wide letters
- Transfers: Back left the app instead of going back one screen

## 0.2.335 · 27 December 2026

**Removed**
- The Pitch Black skin, in all its colours. If you used it, Strata now shows Midnight, which is just as black. Any other dark
  skin turns black too with "True black in dark mode"

## 0.2.334 · 27 December 2026

**Changed**
- Google Drive signs in with a free key you make yourself. A card in Network shows the steps. If your Drive was already in
  Strata, tap Add Google Drive once and sign in again; its name and place stay
- Google's closed sign-in library is gone from the app
- Less work for each file while scrolling through big folders and photo grids

**Fixed**
- TalkBack: files are read as one item with their whole name, and the players, viewers, editors and sliders say what they are
  and where they stand
- The first screen no longer says that nothing ever leaves the phone. Files leave it when you send or copy them

## 0.2.324 · 26 December 2026

**Added**
- Settings in nine short pages, with search
- A new Skins page with previews
- Each cloud and server is a card of its own on Home

**Changed**
- Strata needs Android 11 or newer
- The download is half the size (23 MB), with the same functions

**Fixed**
- Large grids of photos scroll with fewer late frames
- TalkBack says what is picked, chosen, on or off, and reads lists to the end with a keyboard
- Scheduled tasks come back after Android has dropped them

## 0.2.307 · 25 December 2026

**Fixed**
- Copies, moves and syncs never lose the old file when stopped or cut off
- Stopping a job leaves nothing half made
- The settings backup restores whole or not at all, and brings your own skins, covers and icon packs
- Text is easier to read in every skin

## 0.2.284 · 24 December 2026

**Added**
- Eight app icons
- Saved tasks can be started from Tasker and similar apps
- Encrypted folders: Cryptomator, gocryptfs and EncFS (read-only)

**Changed**
- Builds are signed with a private key. Before this day the key was public

## 0.2.265 · 23 December 2026

**Added**
- Strata updates itself
- Windows sharing, several shared folders, and a command line on SSH servers
- Rename in several steps, pinned tabs, and scheduled copy, move and archive tasks
- Undo, with a list of recent changes

## 0.2.251 · 22 December 2026

**Added**
- Sharing over SFTP and FTPS
- Search index, smart folders, new views and organise
- Connections by cable (MTP), Bluetooth and Strata's own USB driver. MEGA

## 0.2.235 · 21 December 2026

**Added**
- OneDrive
- Import of ReFile skins
- APK permissions in plain words

## 19 and 20 December 2026

**Added**
- Transfers with pause, resume and a history
- Storage map, scheduled syncs and more kinds of archive
- Privacy check and code browser for APKs
- A readability check for every skin

## 8 to 14 December 2026

The first version: browsing, archives, network connections, skins, the vault, LocalSend, and access through root, Shizuku and
wireless debugging.
