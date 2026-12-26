# How smoothly lists scroll (26 December 2026)

Measured on the owner's phone (vivo X300 FE, Android 17, 120 Hz) with Android's own frame counter, by flicks sent from
the laptop; nothing in the app was changed. "Late" is the share of frames that missed their moment.

| Where, in 0.2.321, flicking up and down | Late | Slowest 1 in 100 |
|---|---|---|
| Skins page (20 live miniatures) | 1.3 % | 17 ms |
| Camera, 4,700 photos in a grid of six | 4.7 to 6.6 % | 38 ms |

Home and other lists were not measured. An emulator is no use for this: the same build gave results 50 % apart.

## Cause and fix

Each grid cell's icon was tied to its other self in the list view (`sharedBounds`), so that icons glide when the view
changes. Building two dozen tied cells for one frame took too long. The ties are now put on when a new view is asked for and
taken off after it (`ViewMorph` in `browser/Pane.kt`). The glide looks the same; recorded and compared on the emulator.

Flicking one way only, which is harder, old and new build in turn on the phone, two runs each time (it warmed up as it went):

| | 1st | 2nd |
|---|---|---|
| Before | 24, 23 % | 30, 25 % |
| After | 8, 9 % | 17, 18 % |

Tried and found to make no difference: compiling the app fully, the press animations, the tick and selection animations, the
entrance, `animateItem`, the look of carried files. They were left as they are.

Not solved: a hard flick through thousands of photos still drops some frames, more when the phone is warm. What is left is the
plain cost of building the cells.
