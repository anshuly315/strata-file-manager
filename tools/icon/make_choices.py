"""Makes the other app icons from Strata's own: same drawing, other colours. Run after make_icon.py.
Usage: python tools/icon/make_choices.py app/src/main/res
"""
import os
import sys

RES = sys.argv[1]
PARTS = ["#45D0C4", "#3A8BEA", "#5B4BD6", "#FFCB63", "#FF9450", "#F2665F", "#FFE3A3", "#D4513F"]
# name: the background from top to bottom, then what takes the place of PARTS (None: the drawing stays as it is)
CHOICES = {
    "black": ("#000000", "#000000", None),
    "light": ("#FFFFFF", "#E9EDF5", None),
    "ocean": ("#0E2A4A", "#071529", "#7FE3F2 #3AA5EA #2563C9 #7CC8FF #3D8BF2 #2A5BD8 #C4E6FF #1F49B0"),
    "forest": ("#17382F", "#0A1C18", "#F5D97A #D9A94A #A8762C #8FE0A6 #3FB37B #1F8466 #CFF5D8 #176650"),
    "berry": ("#33204F", "#180E2A", "#8FA8FF #6C6BF0 #4B3FC4 #FFA3C7 #EC5FA3 #B93B9C #FFD3E4 #93297C"),
    "graphite": ("#2A2D33", "#131518", "#8D95A3 #6A7280 #4C535F #E6E9EE #B4BAC5 #868E9B #FFFFFF #5D6470"),
    "plain": ("#2F6FED", "#2459C8", "mono"),
}


def read(name):
    return open(os.path.join(RES, "drawable", name + ".xml"), encoding="utf-8").read().replace("make_icon.py", "make_choices.py")


def write(folder, name, text):
    os.makedirs(os.path.join(RES, folder), exist_ok=True)
    open(os.path.join(RES, folder, name + ".xml"), "w", encoding="utf-8", newline="\n").write(text)


for name, (top, bottom, colours) in CHOICES.items():
    back = read("ic_launcher_background")
    assert "#2B3C5C" in back and "#141C30" in back
    write("drawable", "ic_launcher_background_" + name, back.replace("#2B3C5C", top).replace("#141C30", bottom).replace("deep navy", name))
    front = "ic_launcher_foreground"
    if colours == "mono":
        front = "ic_launcher_monochrome"
    elif colours:
        front += "_" + name
        art = read("ic_launcher_foreground")
        for i, part in enumerate(PARTS):
            assert part in art, part
            art = art.replace(part, "@%d@" % i)
        for i, new in enumerate(colours.split()):
            art = art.replace("@%d@" % i, new)
        write("drawable", front, art)
    write("mipmap-anydpi-v26", "ic_launcher_" + name, """<?xml version="1.0" encoding="utf-8"?>
<!-- An app icon to choose in Settings. Made by make_choices.py; edit that, not this. -->
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background_%s" />
    <foreground android:drawable="@drawable/%s" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
""" % (name, front))
