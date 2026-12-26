# The page of skins (26 Dec 2026)

The owner found the picture of the skin in use stretched and thin, and the list no better. Three layouts were drawn
(`mockups/skins-page.png`); chosen: **the top card of A with the list of B**.

- **Cause:** the small screen had no shape of its own. It filled whatever box it was given, so on the wide card a phone's
  screen was pulled sideways. Its words were 5 to 7 points high.
- **Now** (`SkinMiniature.kt`): Strata's Home on a small phone, drawn at one size and scaled as a whole. It cannot stretch.
- **On top:** the skin in use, with the person's own icons, font and accent on it, beside its name, colours, Edit and Night.
  With large text the words go underneath; with the phone on its side the picture is smaller.
- **The list:** three across (two with large text), name and heart under the picture, not on it. The description went from
  the list, where it was cut short; it is on the top card, in Preview, and is read aloud by TalkBack.
- The pictures use the app's own drawing of cards, bars, backdrops, scenes and picked rows, and the same colours. So they
  now show what the old ones left out: Clay's raised cards, Blossom's petals, Expressive's scalloped icons, Classic's side
  bar, wallpaper colours in Dynamic.

## Found because the pictures became true

In skins whose tab strip and title bar differ in colour, such as **Windows Fluent**, things vanished in the real app:

| What | Why | Now |
|---|---|---|
| Home's open tab; "Import", "Paste", "Cancel", "Done" and other words on the bar | They took the colour made for the tab strip: blue on blue | The bar's own colour (`barMark`) |
| The name of a picked file | White, made for a solid blue row, while the row is drawn as a light wash | A colour that reads on the wash (`pickedPale`), also in skins that mark a picked row with a side bar |
| The sheet with a skin's choices | The page colour of that skin is a little see-through | Solid |

`SkinInUseTest` checks the tabs and picked names in every built-in skin by day and night, and that the old colours fail it.

Seen on an Android 15 emulator (debug build): Slate, Windows Fluent, Seasons · Blossom by day and night, double-size text,
the phone on its side, the heart, choosing from a sheet, another icon set. Not measured: how smoothly the list scrolls.
