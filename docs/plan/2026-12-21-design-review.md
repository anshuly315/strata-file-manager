# Strata design review, round 1 (21 December 2026)

Reviewed on the Android emulator (1080 × 2400, 420 dpi) with the default **Slate** skin, light and dark,
using dummy files only. Method: the apple-design skill (`SKILL.md`), reading `accessibility`, `layout`,
`color`, `dark-mode`, `file-management`, `lists-and-tables`, `materials`, `liquid-glass`, `loading`,
`feedback`, `context-menus`, `writing` and `cross-platform.md`. Strata is an Android app, so Apple's
principles and foundations apply (accessibility, colour, type, layout, writing), not iOS conventions such
as a bottom tab bar. Citations are page › heading; anything not from a page is marked as judgment.

Scores are out of 10: **V**isual quality, **U**sability, **C**onsistency, **I**nteraction quality.

## Scores

| Screen | Before (V/U/C/I) | After (V/U/C/I) | What changed |
|---|---|---|---|
| Home | 6 / 6 / 6 / 5 | 7 / 7 / 7 / 7 | Opens at the top (it opened part-way down); "From apps" says what it is for when empty |
| Folder list | 7 / 7 / 7 / 7 | 7 / 7 / 7 / 7 | Not changed this round |
| Empty folder | 4 / 4 / 5 / 5 | 8 / 8 / 8 / 7 | Symbol, title and a next step instead of one grey line |
| Search, no results | 4 / 4 / 5 / 5 | 7 / 7 / 8 / 7 | Same empty-state design, with a hint |
| Sort and view menu | 6 / 5 / 7 / 7 | 7 / 7 / 7 / 7 | Heading names the current view ("View · List") |
| Selection and its menu | 7 / 7 / 7 / 7 | 7 / 7 / 7 / 7 | Not changed |
| Side panel | 6 / 7 / 6 / 7 | 6 / 7 / 6 / 7 | Not changed (see open items) |
| Settings | 6 / 7 / 7 / 7 | 6 / 7 / 7 / 7 | Not changed |
| Transfers, empty | 4 / 4 / 5 / 5 | 8 / 8 / 8 / 7 | Shared empty state; plain wording ("can be resumed" for "can be gone on with") |
| Launch | 4 / 6 / 4 / 5 | 7 / 7 / 8 / 7 | Light background in light mode (was black) |
| Dark mode, overall | 7 / 7 / 7 / 7 | 7 / 7 / 7 / 7 | Already sound |

## Fixed this round

- **High: accent text below 4.5:1.** Slate's light accent #2F6FEB measured 4.23:1 on the page (#F5F6F8)
  and about 3.9:1 on the tinted selected chip ("Name ↑"). `accessibility › Vision`: text up to 17 pt needs
  4.5:1. Now #2862D6: 5.10:1 on the page, 5.51:1 on cards, 4.65:1 on the chip, 5.51:1 for white on it.
  Dark Slate already passed (accent 7.80:1, secondary text 6.99:1 on cards).
- **High: Home opened part-way down.** Recent files load after the other cards and were inserted above
  the card the list was anchored to. The list now stays at the top unless the person has scrolled.
  `layout › Best practices`: order content by importance; the storage card was hidden on arrival.
- **Medium: bare empty states.** `writing`: "Provide clear next steps on any blank screens."
  A shared `EmptyState` (app/strata/ui/EmptyState.kt) now serves empty folders, empty search results,
  filters that match nothing, folders that cannot open, and Transfers.
- **Medium: black launch screen in light mode.** The window background was black on every launch.
  It now follows the system: #F5F6F8 light, #111316 dark, the Slate page colours.
  `dark-mode › Best practices`: make sure the app looks good in both appearances.
- **Medium: a section that was only a title.** "From apps" with nothing found showed a heading and
  "Add" alone. It now says what appears there.
- **Low: unlabelled view icons.** Six icon-only choices; the heading now names the chosen one.

## Open items, ranked (next round)

1. **Medium, folder rows say when, not what.** Every folder row shows a full date and time
   ("Dec 21, 2026, 12:26 AM"). An item count ("12 items") says more, as Finder and ReFile do. Needs a
   cheap, lazy count so large folders stay fast. Judgment, supported by `lists-and-tables › Best practices`
   (keep item text succinct).
2. **Medium, side panel weight.** A saturated gradient header and a card holding a grid of grey tiles inside
   a grey card. Two levels of containers where one would do (`layout`: group related items; judgment
   on the gradient, which competes with content, `branding`).
3. **Medium, one glyph for two things.** Dropbox uses the same box glyph as the Archives category on the
   same screen (`color`/`icons`: one sign means one thing).
4. **Medium, mixed corner radii on Home.** Cards are 22 dp, the tool tiles below are fully round pills.
   Pick one family (judgment, Craft).
5. **Low, title repeated.** At the top of a volume the bar title and the breadcrumb both say "Internal storage".
6. **Low, long selection menu.** Seventeen items in More (`context-menus`: aim for a small number). It can
   already be rearranged; consider a shorter default in Power mode.
7. **Low, two icon languages on Home.** Glossy gradient category tiles beside flat file-type icons in
   Recent files. Deliberate (Samsung-like), but worth a decision.

## Not covered yet

Skins, analyser, properties, archive view, APK details, viewers, tablet and foldable layouts (checked
separately on 20 Dec), TalkBack order, and the largest font sizes. These come in round 2.

## What works

- A calm, consistent card system in both appearances; dark Slate's contrast is comfortably above the floors.
- The selection bar: five labelled actions at the bottom, within reach, then a grouped More menu with
  dividers that make sense.
- The sort and view menu: views, sort keys and switches in one compact place, the active sort key marked
  with its direction.
- Breadcrumbs with back and forward always show where you are (`file-management`: support people's
  understanding of the file system).

---

# Round 2 (21 December 2026, later)

Same set-up: emulator, Slate light, dummy files. Round 1's open items were fixed or decided, the screens
round 1 did not reach were reviewed, and the largest text size (200 %) was tried. All changes are visual or
wording; no working behaviour was removed.

## Round 1's open items

| # | Item | Outcome |
|---|---|---|
| 1 | Folder rows said when, not what | **Fixed.** "3 items · Dec 21, 2026" (or "Empty"). Counted off the main thread when the row first shows and kept, so scrolling back costs nothing; places that can't be listed directly keep the date alone. |
| 2 | Side panel weight | **Fixed.** Place tiles are flat on their card (a fill only marks where you are). Every badge is now Home's white-on-gradient squircle, in Home's colours: Pictures blue, Documents amber, Music pink, Downloads teal, and so on, so one colour means one place across the app. Row labels use the main text colour. The banner stays: it is the brand moment (judgment). |
| 3 | Dropbox glyph = Archives glyph | **Fixed.** Dropbox has its own five-diamond mark; S3 shows a storage symbol. |
| 4 | Mixed radii on Home | **Fixed.** Tool tiles use the skin's card corner, like every other card. |
| 5 | Title repeated in bar and path | **Fixed.** The path starts with a phone symbol (cloud for Network), as Explorer and Finder do; the bar names the folder. TalkBack still reads "Internal storage". |
| 6 | Seventeen items in More | **Decided, no change.** Simple mode already starts short; Power mode shows everything on purpose, grouped by dividers and arrangeable ("Arrange bar and menu…"). |
| 7 | Two icon languages on Home | **Decided, no change.** Gradient badges for places and kinds, file-type tiles for files: two kinds of thing, two looks. The side panel now matches Home's badges. |

## Screens reached this round

| Screen | Before (V/U/C/I) | After (V/U/C/I) | What changed |
|---|---|---|---|
| Folder list | 7 / 7 / 7 / 7 | 8 / 8 / 8 / 7 | Item counts; phone symbol starts the path |
| Side panel | 6 / 7 / 6 / 7 | 8 / 7 / 8 / 7 | Flat tiles, Home's badges and colours, darker labels |
| Home | 7 / 7 / 7 / 7 | 8 / 7 / 8 / 7 | One corner family; Dropbox mark |
| Skins | 6 / 6 / 7 / 7 | 7 / 7 / 8 / 7 | Three tool cards merged into one with shorter wording, so the skins show sooner; solid heart button; quieter preview eye |
| Analyser | 7 / 6 / 5 / 7 | 8 / 8 / 8 / 7 | Rows in the ring's colours (a green Download icon sat on a blue bar); free-space swatch ringed so it shows on a white card |
| Archive view | 7 / 6 / 8 / 7 | 8 / 8 / 8 / 7 | "Extract all" as a labelled button: the page's main action was a bare symbol |
| APK details | 7 / 7 / 6 / 7 | 8 / 8 / 8 / 7 | Install and Open on one row, Explore contents and App settings as a quieter row below (was four buttons in three styles, wrapping) |
| Properties | 8 / 8 / 8 / 7 | 8 / 8 / 8 / 7 | Already clear |
| Text editor | 6 / 7 / 7 / 7 | 7 / 8 / 8 / 7 | Undo, redo and save appear once there is something to undo or save; the name had been cut to "Quarterly rep…" by three greyed buttons. "1 line", not "1 lines" |
| Markdown, CSV | 7 / 7 / 7 / 7 | 7 / 7 / 7 / 7 | Clean; no change |
| Photo viewer | 8 / 7 / 8 / 8 | 8 / 7 / 8 / 8 | Clean, immersive on tap; see open items |
| Largest text (200 %) | 5 / 5 / 6 / 6 | 7 / 7 / 7 / 7 | Wordmark keeps its size on one line (was broken over three); the light/dark chip becomes symbol-only; Home badges go to three across and side-panel tiles to two, so names fit |

`accessibility › Vision` (support larger text; nothing should break at the largest sizes) and
`writing` (name the action) cover most of this round.

## Open items (next)

1. **Startup time: measured on the phone, not a problem.** Cold start to first frame, five runs each, on the
   owner's phone with real storage: **release build 0.29–0.34 s** with no dropped frames; the everyday
   debug build 1.28–1.51 s with 35–47 frames dropped. The emulator's 8–20 s was the emulator. Release builds
   can be made with `assembleBench` (own app id `dev.anshul.strata.bench`, so it sits beside the everyday one).
2. **Photo viewer has no share, delete or details** in the viewer itself; you go back to the list.
   Samsung's and Google's viewers put these along the bottom. Feature work, so not done in a design round.
3. **"Docum…" under Home's badges at 200 % text**, even at three across. A smaller label step at that size
   would fit it.
4. **TalkBack order** not yet walked through.
5. **Skins top bar**: import, share and export are three bare arrows; labels or a menu would be clearer.
