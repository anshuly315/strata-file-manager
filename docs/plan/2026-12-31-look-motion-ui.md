# One look, the back swipe, and a second check of the screens (31 December 2026)

Three handover notes, done in this order. All of it is after 0.2.335 and not published. What every screen shares is in
[LOOK.md](../../LOOK.md); `tools/look_check.py` fails when a new corner, colour, size, timing, dialog, switch or button is
typed by hand.

## 1. One look

| What | Done | Left as it is, on purpose |
|---|---|---|
| Corners | Every fixed corner follows the skin (`Corner`, `pillShape`), with joined rows and Material's filled buttons | Round icon buttons in the players |
| Pop-ups | All 14 that used Material's own are `MovingDialog` | |
| Motion | Drawer blur, folds, slide show, player bars, list changes and the glow in Settings follow the Motion setting | Two timed changes of 300 and 340 ms |
| Tile colours | One table, `Vivid`; nothing looks different | Colours of file types, tags and logs |
| Swipe to delete | Black or white, whichever reads better | White on black in the photo, video and comic viewers |
| Fixed-width text | One set of sizes, `CodeSize` | |

Compared on the emulator before and after, in Midnight and Liquid: at most 0.02 % of the pixels below the status bar differ.
Terminal and Paper are square throughout, as meant.

## 2. The back swipe

The folder or screen Back leads to lies behind the one being swiped away. Folders come from memory (the last twelve left);
one that would have to be read first, and every screen other than Home, a folder or Settings, still shrinks the whole screen.
Nine screens that handled Back plainly now follow the finger. The hex editor's question, clearing a selection and the SSH screen
keep plain Back.

Seen on the emulator with gesture navigation: held, cancelled, let go, two swipes and two Backs in a row, Back while a folder
opens, a folder of 1,400 files with its place kept, a selection, an archive, the editor with unsaved words, Expressive motion,
and Android's "Remove animations" (nothing moves). In Frost and Liquid the card keeps
its piece of the gradient; skins with a photo or a drawn scene use the same code but were not looked at. Not checked: a network folder, swiping from the right edge, a real phone,
and scrolling speed, which was not measured.

## 3. The screens

| Screen | Problem | How bad | Fix | Found by |
|---|---|---|---|---|
| Hex editor | At the largest text bytes print over each other | High | Row length measured from the letters | Emulator; new |
| Hex editor | Last short row out of line; long numbers cut | Low | Equal shares; numbers wrap | Emulator; new |
| Tables (database, CSV) | Columns don't grow with the text, so every name is cut | High | Width follows the text size | Emulator; new |
| Tables | Rows 40 dp high; TalkBack never says the column | Medium | 48 dp; "name: Person 5" | Emulator, code; new |
| Database | A broken file still offers queries and changes | Medium | Both hidden | Emulator; new |
| Database | The query's cursor stands before the text; field has no name | Low | At the end; "SQL" | Emulator; new |
| Analyser map | White names on yellow, teal and grey; labels collide at large text | Medium | Black or white by contrast; drawn only where clear | Emulator; new |
| Tools | "Installed apps" shows as "Installed" in Terminal | Medium | Second line | Emulator; new |
| Transfers | Back leaves the app | High | Goes back one screen | Emulator; new |
| Skin editor | Colour dots 32 dp, without a name | Medium | 48 dp, named | Handover |
| Tabs | Cross 28 dp | Medium | 40 dp; "Close tab" is in the tab's menu too | Handover |
| Folder tree | Arrow 36 dp | Medium | 48 dp | Handover |
| SSH keys | Narrow; TalkBack doesn't say that Ctrl or Alt is held | Medium | 48 dp, named, "held" | Code only; not run |
| Network errors | "Took too long to answer" without a next step | Low | Says what to try | Code only |

Nothing to change: tree viewer, PDF, logcat (levels have letters as well as colours), terminal, Network, Skins, the analyser's
ring (its key is in the ring's order, with names and shares).

The checker skill `ui-ux-pro-max` was used for its `ux` and `jetpack-compose` searches only. It named no problem that the
pictures or the handover hadn't already shown.
