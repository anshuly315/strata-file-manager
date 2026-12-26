"""Builds the pictures of the README and the GitHub social preview from real screenshots of the app.

Nothing on the screens is drawn or changed here: the script only scales the screenshots, rounds their corners and sets
them beside the app's own icon (tools/icon/make_icon.py) and the app's own font.

Usage: python tools/readme/make_images.py SHOTS_DIR
SHOTS_DIR holds full-size screenshots (docs/images/README.md says which, and how they were taken).
"""
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.join(ROOT, "tools", "icon"))
import make_icon  # noqa: E402

OUT = os.path.join(ROOT, "docs", "images")
FONT = os.path.join(ROOT, "app", "src", "main", "res", "font", "google_sans_flex.ttf")
PHONES = {
    "home": "r-home", "home-dark": "r-dark", "home-glass": "r-glass", "folder": "r-list", "gallery": "r-gallery",
    "selection-menu": "r-select", "view-menu": "r-sort", "archive": "r-zip", "compress": "r-compress", "apk": "r-apk",
    "analyser": "r-ana", "skins": "r-skins", "tools": "r-tools", "network": "r-net", "share": "r-share",
}


def font(size, weight):
    f = ImageFont.truetype(FONT, size)
    f.set_variation_by_axes([{b"Weight": weight, b"Optical Size": min(144, size)}.get(a["name"], a["default"]) for a in f.get_variation_axes()])
    return f


def rounded(img, r):
    big = Image.new("L", (img.width * 3, img.height * 3), 0)
    ImageDraw.Draw(big).rounded_rectangle((0, 0, big.width - 1, big.height - 1), r * 3, fill=255)
    out = img.convert("RGBA")
    out.putalpha(big.resize(img.size, Image.LANCZOS))
    return out


def icon(size):
    make_icon.fit()
    full = make_icon.render(20)
    return rounded(full.crop((18 * 20, 18 * 20, 90 * 20, 90 * 20)).resize((size, size), Image.LANCZOS), int(size * .24))


def backdrop(w, h):
    """The icon's navy, with a little of its folder's teal and orange coming from the corners."""
    y, x = np.mgrid[0:h, 0:w].astype(float)
    base = np.array([24, 33, 58.]) + (np.array([14, 20, 38.]) - np.array([24, 33, 58.])) * (y / h)[..., None]
    for (cx, cy), colour, k in (((w * 1.0, 0), (62, 190, 190), .30), ((w * .55, h * 1.1), (255, 140, 80), .22)):
        g = np.exp(-((x - cx) ** 2 + (y - cy) ** 2) / (2 * (w * .24) ** 2))[..., None] * k
        base = base * (1 - g) + np.array(colour, float) * g
    noise = np.random.RandomState(0).normal(0, .8, (h, w, 1))
    return Image.fromarray(np.clip(base + noise, 0, 255).astype(np.uint8)).convert("RGBA")


def place(canvas, shot, width, xy, r, bezel=10):
    s = shot.convert("RGB").resize((width, round(shot.height * width / shot.width)), Image.LANCZOS)
    body = rounded(Image.new("RGB", (s.width + 2 * bezel, s.height + 2 * bezel), (8, 11, 20)), r + bezel)
    body.alpha_composite(rounded(s, r), (bezel, bezel))
    shade = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    dark = Image.new("RGBA", body.size, (0, 0, 0, 150))
    dark.putalpha(body.getchannel("A").point(lambda v: v * 150 // 255))
    shade.paste(dark, (xy[0], xy[1] + 18), dark)
    canvas.alpha_composite(shade.filter(ImageFilter.GaussianBlur(28)))
    canvas.paste(body, xy, body)


def main(shots):
    load = lambda n: Image.open(os.path.join(shots, n + ".png"))
    os.makedirs(os.path.join(OUT, "screens"), exist_ok=True)
    icon(512).save(os.path.join(OUT, "icon.png"), optimize=True)
    for name, src in PHONES.items():
        s = load(src).convert("RGB")
        s = s.resize((600, round(s.height * 600 / s.width)), Image.LANCZOS)
        rounded(s, 34).save(os.path.join(OUT, "screens", name + ".webp"), quality=88, method=6)
    wide = load("r-wide").convert("RGB")
    rounded(wide.resize((1600, 1000), Image.LANCZOS), 26).save(os.path.join(OUT, "screens", "two-panes.webp"), quality=88, method=6)

    c = backdrop(1800, 900)
    d = ImageDraw.Draw(c)
    c.alpha_composite(icon(150), (100, 196))
    d.text((96, 372), "Strata", font=font(132, 640), fill="white")
    d.text((102, 542), "File management", font=font(50, 520), fill="white")
    d.text((102, 602), "without limits.", font=font(50, 520), fill="white")
    d.text((102, 692), "Open-source Android file manager", font=font(29, 400), fill=(190, 201, 224))
    place(c, wide, 1000, (664, 104), 20)
    place(c, load("r-glass"), 232, (1500, 316), 26, bezel=9)
    c.convert("RGB").save(os.path.join(OUT, "hero.webp"), quality=90, method=6)

    c = backdrop(1280, 640)
    d = ImageDraw.Draw(c)
    c.alpha_composite(icon(120), (80, 110))
    d.text((78, 252), "Strata", font=font(108, 640), fill="white")
    d.text((82, 388), "File management", font=font(42, 520), fill="white")
    d.text((82, 438), "without limits.", font=font(42, 520), fill="white")
    d.text((82, 512), "Open-source Android file manager", font=font(25, 400), fill=(190, 201, 224))
    place(c, load("r-home"), 236, (660, 50), 26)
    place(c, load("r-glass"), 236, (950, 50), 26)
    c.convert("RGB").save(os.path.join(OUT, "social-preview.png"), optimize=True)


if __name__ == "__main__":
    main(sys.argv[1])
