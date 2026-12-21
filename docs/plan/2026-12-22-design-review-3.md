# Strata design review, round 3 (22 December 2026)

The brief asks for both audits again after the work is done. Rounds 1 and 2 are in
`2026-12-21-design-review.md`. Since then these have been added or changed, and none had been reviewed:
icon themes and skins, the square grid selection and file icon sizes, the drag-and-eye arrange lists,
the compact selection-bar editor, shorter menu labels, the delete dialog, the "Pull down for hidden files"
switch, the narrower side panel and the blur behind it.

Set-up as before: emulator Lede_Resizable (1080 × 2400, 420 dpi), the default **Slate** skin in light,
dummy files only. Contrast is measured from the screen's pixels, not estimated.

Pages read for this round (apple-design skill): `accessibility` (Vision, Mobility), `layout` (Visual
hierarchy, Adaptability), `color` (Best practices, Inclusive color), `typography` (Ensuring legibility,
Conveying hierarchy), `designing-for-ios`, `materials`, `sheets`, `collections`, `lists-and-tables`,
`menus`, `focus-and-selection`, `motion`, `writing`. Strata is an Android app: Apple's principles and
foundations apply, not iOS-only conventions.

Scores out of 10: **V**isual, **U**sability, **C**onsistency, **I**nteraction.

## Audit A: apple-design skill

### Fixed this round

| # | Finding | Severity | Guideline | Fix |
|---|---|---|---|---|
| 1 | Hidden rows in every arrange list (Arrange Home, folder menu, side panel, bottom bar) were drawn at 45 % opacity: **1.9:1** on their row, while the row can still be dragged and shown again | High | `accessibility.md › Vision`: text up to 17 pt needs 4.5:1 | The label uses the skin's secondary text colour (5.5:1 in Slate) and normal rows the main text colour, so the two states still differ. The crossed-out eye and "Hidden from Home" note stay, so the state isn't shown by colour alone |
| 2 | Switches when off: edge and knob **1.2:1** on the card, hard to see at all. Material draws them in the theme's `outline`, which every skin set to its faint divider colour | High | `accessibility.md › Vision` (contrast); `color.md › Best practices` | `outline` is now raised to at least **3:1** against the card in every skin (measured 3.0:1 in Slate). Dividers keep the soft colour (`outlineVariant`), so lists look the same. Also helps check boxes and text-field edges |
| 3 | Grid ticks: a folder's tick was larger than a file's, because files are drawn at 84 % and the tick followed the icon. The larger tick then covered the "JSON" on the file badge | Medium | `focus-and-selection.md`: "indicate focus using visual appearances that are consistent"; `collections.md`: keep focus effects easy to see | One tick size per cell, pinned to the cell's icon box: same size and place on folders and files, clear of the file's label |
| 4 | Side panel at 316 dp: the "As the phone" chip nearly touched the STRATA wordmark | Medium | `layout.md › Visual hierarchy` (grouping, negative space) | The chip says "Auto" beside its A symbol; Settings and TalkBack keep "As the phone". 8 dp gap kept between wordmark and chip |
| 5 | Copy path and Copy name had the same symbol; so did Rename and Rename all | Low | `menus.md › Icons`: "Represent common actions consistently" (one symbol, one action) | Copy name shows a text symbol, Rename all a numbered-list symbol |
| 6 | "Delete for good instead" sat indented from the text above it | Low | `layout.md › Visual hierarchy`: align elements | Lined up with the dialog text; the button keeps its 48 dp height |
| 7 | Settings: some descriptions ended with a full stop and some didn't | Low | `writing.md › Build language patterns` | Full stops added |

### Checked and fine

- **Square grid selection**: cells fill edge to edge, no outline, nothing cut off; the tick is a second cue
  besides the fill (`accessibility.md › Vision`: not colour alone).
- **List selection**: whole row filled plus the tick on the icon, as `focus-and-selection.md` advises for
  lists ("use a highlight in a list or collection").
- **Selection bar editor**: each row says **Bar**, **Menu** or **Off** in words; the hint says how it works;
  rows are 44 dp (`accessibility.md › Mobility`). Reset and Done; tapping outside closes it.
- **Arrange Home sheet**: grabber, Reset and Done, one line of help, TalkBack names each eye ("Hide
  Storage") and offers Move up/Move down actions, so dragging isn't the only way (`accessibility.md ›
  Mobility`: "Offer alternatives to gestures").
- **Selection More menu**: eleven items in four groups, short verb labels, an ellipsis only on "Arrange…"
  which opens more choices (`menus.md › Labels`).
- **Delete dialog**: one question, what happens next, the safe and usual choices side by side, the final
  one in red on its own line (`writing.md`; Lens 4: destructive actions get a warning and a Cancel).
- **Side-panel blur**: only while the panel is open, behind the scrim, never on content in use
  (`materials.md › Liquid Glass`: not in the content layer). With battery saver the skin's glass already
  draws solid.

### Still open (not changed: decisions for the owner or larger work)

1. **Home has no on-screen way to the side panel.** It opens with a sideways swipe; in folders there is a
   menu button. `accessibility.md › Mobility`: "Offer alternatives to gestures". Everything in the panel
   is also reachable from Home's cards and More menu, so nothing is lost, but a menu button on Home would
   match folders. Not added: the owner asked not to change his bars unasked.
2. **Bottom bar "Rename" with several items selected** opens Rename all under the short bar label
   "Rename". Decided, no change: bar labels stay one word; the numbered-list symbol now tells it apart.
3. **TalkBack walk-through** of whole screens is still not done (switch names were fixed on 22 December).

## Audit B: independent product review

Looked at as a power user moving between MiXplorer, ReFile and Files by Google.

| Screen | Round 2 (V/U/C/I) | Now (V/U/C/I) | Notes |
|---|---|---|---|
| Home | 8 / 7 / 8 / 7 | 8 / 8 / 8 / 7 | Arrange Home is now one obvious place (end of Home and More); the empty "Add more" card is gone |
| Folder grid | 8 / 8 / 8 / 7 | 9 / 8 / 9 / 8 | MiXplorer-style square selection that reads at a glance; even ticks; file and folder icons look one size |
| Folder list | 8 / 8 / 8 / 7 | 8 / 8 / 8 / 8 | Row fill + tick; pull-down for hidden files as an opt-in |
| Selection bar and menu | 7 / 7 / 7 / 7 | 8 / 8 / 8 / 8 | Short labels; the menu fits without scrolling; editor is one screen with a three-way pill |
| Arrange lists (all four) | — | 8 / 8 / 9 / 8 | One component everywhere: handle, long-press drag, eye, Reset. Hidden rows now readable |
| Side panel | 8 / 7 / 8 / 7 | 8 / 8 / 8 / 8 | Narrower, so more of the page shows; blur separates panel and page without hiding where you are |
| Delete dialog | — | 8 / 9 / 8 / 8 | No longer cut off; bin is the default, deleting for good is one deliberate step |
| Settings | 7 / 7 / 7 / 7 | 8 / 8 / 8 / 7 | Off switches are visible now; consistent sentences |

**Power-user efficiency:** nothing removed. Selection actions are one tap on the bar or two through More,
and every list of actions can be reordered and trimmed. **Performance:** no change in this round's work
that touches loading; release cold start remains 0.3 s on the owner's phone.

**Verdict:** Good, close to Excellent. No Critical findings; the two High findings (hidden-row and switch
contrast) are fixed. What it will be remembered by: the skins, which now carry through to every icon,
tile and selection, without the browsing itself losing MiXplorer's speed.
