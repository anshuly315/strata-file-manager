# How Strata looks and moves

Read this before touching a screen. A skin decides colours, corners, type and motion. Anything typed by hand is something no
skin can change.

## The rule

> Before changing how something looks or moves, list every place in the app that has it. Change the shared part, not one
> screen. If there is no shared part, make one and move every place to it. At the end show the list, each place marked
> done or left out, with the reason. A look change without that list is not finished.

## What to use

Paths are under `app/src/main/kotlin/app/strata/`.

| For | Use | Never by hand |
|---|---|---|
| Colours | `LocalSkin.current.colors` (`skin/SkinTheme.kt`): `text`, `card`, `accent`, `error`… | `Color(0x…)`, `Color.White` on a surface or text |
| A colour of your own as a symbol or as words | `colors.mark(…)`, `colors.words(…)`, which keep it readable | the bare colour |
| A symbol on the bare page of any skin, gradients too | `LocalSkin.current.symbol(…)` | `colors.mark(…)`, which knows cards only |
| A bare symbol in a colour of the icon pack | `LocalSkin.current.packInk(…)` | the pack's colour as it is |
| A solid tile with a symbol on it | `colour.tile()`: the fill and its symbol (`skin/SkinTheme.kt`) | white on whatever colour it is |
| Quieter words and word buttons on the title bar | `colors.barQuiet`, `colors.barMark` | `barMuted`, `barAccent`: made for the tab strip |
| A screen whose top is not a solid title bar | `ClockOver(UnderClock.PAGE)`, `GLASS` or `BLACK` | nothing, which colours the phone's clock for a title bar |
| A dialog that fills the screen and must hide it | `colors.solidPage` and `DialogClockColour()`, as the lock page has | `colors.background`, which can be a little see-through |
| Words and symbols on glass | `GlassOrSurface(ink = { it.barText })`, and inside it `LocalSkin.current` | colours read outside it: those are for the solid bar |
| A card | `Modifier.skinCard()` | a clip, a fill and a border |
| Corners of anything smaller than a card | `Corner.ROW.shape`, or `TINY`, `SMALL`, `TILE`, `PANEL` (`skin/Corners.kt`): never rounder than the skin's cards | `RoundedCornerShape(12.dp)` |
| Pills: the open tab, a chosen place, a chip | `pillShape` (`skin/Corners.kt`): square in a square skin | `CircleShape`, `RoundedCornerShape(50)` |
| Rows that belong together | `Joined.shape` (`skin/Joined.kt`) | corners worked out per row |
| Text | `MaterialTheme.typography`; bar titles through `barTitle()` | `13.sp` |
| Fixed-width text: logs, terminal, bytes, code | `CodeSize` (`skin/CodeSize.kt`) | `12.sp` |
| A badge's own two colours | `Vivid` (`skin/Vivid.kt`) | another pair |
| How full something is | `StorageBar` (`skin/StorageBar.kt`): solid, blocks or a wave, as the skin has it | a `Canvas`, a box in a box |
| How far a job has got | `ProgressLine` (`motion/ProgressLine.kt`), drawn the same way | `LinearProgressIndicator` with a `progress` |
| The page behind the side panel | `behindPanel(drawer)` (`ui/BehindPanel.kt`): it moves aside and blurs | a shift or a blur of your own |
| The symbol of a cloud or server | `kind.mark` (`net/NetMarks.kt`) | a cloud for each of them |
| Something that unfolds | `foldIn`, `foldOut` (`motion/Transitions.kt`) | `AnimatedVisibility` with no timing given |
| Top bars | `skinTopBarColors()`, `barTextButtonColors()` | colours of your own |
| Movement | `LocalMotion.current`: `spatial()` for place and size, `effect()` for fades and colour, `press()` for touch, `millis()` for the rest (`motion/SkinMotion.kt`) | `tween(300)`, `spring()` |
| Changing screens or bars | `motion/Transitions.kt` | a new enter and exit |
| The back swipe | `BackSwipe` for a step inside a screen, `LeaveSwipe` for the last step out of it (`motion/`) | `BackHandler`, unless Back asks a question |
| Pages that lie behind a back swipe | `rememberPages`, `asCard`, `cardSwitch` with a `BackPeek` (`motion/BackPeek.kt`) | an `AnimatedContent` of your own |
| Something pressed | `rememberPressFeel` and `squeeze` (`motion/PressFeel.kt`) | a scale of your own |
| A filled or outlined button | `SkinButton`, `SkinTonalButton`, `SkinOutlinedButton` (`skin/SkinButtons.kt`) | Material's own, a pill in every skin |
| Dialogs | `MovingDialog` (`motion/Effects.kt`) | `AlertDialog` |
| One answer of several | `ChoiceChip`, `Modifier.picks` (`feel/Feel.kt`) | `FilterChip`, which TalkBack reads as a tick box |
| Several answers at once | `FilterChip` | |
| On and off | `FeelSwitch` in a row with `Modifier.turns` (`feel/Feel.kt`) | `Switch` |
| Nothing to show | `EmptyState` (`ui/EmptyState.kt`) | a line of grey text |
| Lists to arrange | `ArrangeList` (`ui/Arrange.kt`) | a drag of your own |

## Right by hand

- Truly round things: dots, colour swatches, progress bars, round buttons with only a symbol in them.
- Drawings: file icons, folder previews, skin miniatures.
- White on black in the photo, video and comic viewers. The picture is the page there, whatever the skin.
- Colours that mean something: brands, file types, tags, log levels, code. Keep each set in one named table.

## The check

```
python tools/look_check.py           # fails when a file has more typed by hand than before
python tools/look_check.py --list    # every place that counts today; add a kind, such as "corner"
```

It counts per file against `tools/look_baseline.json`: a file may go down, never up, and a new file starts at zero. If a place
is right by hand, say why on its line: `// look: a drawn page, not a surface`. Old places move when their screen is touched;
the aim isn't zero.

The check reads code, not pictures. It can't see a wrong `FilterChip`, a hand-made card or a plain `BackHandler`.

## Try every look change in

Midnight, one light skin, one with square corners (Terminal), one with glass (Liquid); then with large text, with Motion off,
and with TalkBack names where a control changed. Contrast at least 4.5:1 for text, text at least 11 sp, touch targets 48 dp, a
spoken name on every icon button.
