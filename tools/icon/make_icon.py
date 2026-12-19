"""Draws Strata's icon (the folder S) as vector shapes on a 108-unit adaptive-icon canvas.

Writes Android vector drawables for the background, foreground and monochrome layers, and a PNG
preview drawn from the very same polygons, masked as a circle and a rounded square.
Usage: python make_icon.py OUT_RES_DIR PREVIEW_PNG
"""
import math
import sys

import numpy as np
from PIL import Image, ImageDraw

SCALE = 1.0           # set below so the emblem just fits the safe circle
CX = CY = 54.0


def tf(p):
    return (CX + (p[0] - CX) * SCALE, CY + (p[1] - CY) * SCALE)


# ---- The S's centre line: three bars joined by two half circles ----
R = 13.0
TOP_Y, MID_Y, BOT_Y = 28.0, 54.0, 80.0
LEFT_C = (44.0, 41.0)
RIGHT_C = (64.0, 67.0)
X_START, X_END = 72.0, 36.0


def band(d, w, steps=90):
    """Outline of one layer of the ribbon, offset d from the centre line, w wide."""
    def side(off):
        pts = []
        # top bar, right to left
        y = TOP_Y + off
        pts += [(X_START, y), (LEFT_C[0], y)]
        r = R - off
        for i in range(1, steps):
            a = math.radians(270 - 180 * i / steps)
            pts.append((LEFT_C[0] + r * math.cos(a), LEFT_C[1] + r * math.sin(a)))
        y = MID_Y - off
        pts += [(LEFT_C[0], y), (RIGHT_C[0], y)]
        r = R + off
        for i in range(1, steps):
            a = math.radians(-90 + 180 * i / steps)
            pts.append((RIGHT_C[0] + r * math.cos(a), RIGHT_C[1] + r * math.sin(a)))
        y = BOT_Y + off
        pts += [(RIGHT_C[0], y), (X_END, y)]
        return pts
    a = side(d - w / 2)
    b = side(d + w / 2)
    return [tf(p) for p in a + b[::-1]]


def rrect(x0, y0, x1, y1, r, steps=8):
    pts = []
    for cx, cy, a0 in ((x1 - r, y0 + r, -90), (x1 - r, y1 - r, 0), (x0 + r, y1 - r, 90), (x0 + r, y0 + r, 180)):
        for i in range(steps + 1):
            a = math.radians(a0 + 90 * i / steps)
            pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return pts


def folder_back(x0, y0, x1, y1, tab_w, tab_h, r=1.6):
    """A folder's back: a rounded body with a tab rising at its top left."""
    body = rrect(x0, y0, x1, y1, r)
    # tab: a sloped bump on the top edge
    tab = [(x0 + r, y0), (x0 + r, y0 - tab_h + 1.0), (x0 + 1.8, y0 - tab_h),
           (x0 + tab_w - 2.0, y0 - tab_h), (x0 + tab_w + 1.5, y0 + 0.01)]
    return [tf(p) for p in body], [tf(p) for p in tab]


def slanted_front(x0, y0, x1, y1, slant, r=1.4):
    """A folder's front panel, its right side leaning in as in an open folder."""
    pts = [(x0 + r, y0), (x1 - r, y0), (x1, y0 + r * 0.6), (x1 - slant, y1 - r), (x1 - slant - r, y1),
           (x0 + r, y1), (x0, y1 - r), (x0, y0 + r)]
    return [tf(p) for p in pts]


# Colours, top to bottom of the S
WARM = ["#FFC45C", "#FF9A55", "#F2665F"]
COOL = ["#36C9BC", "#3A8BEA", "#6A55E0"]

# Four layers across the ribbon; the outer ones a shade lighter, like stacked folders
LAYERS = [(-6.9, 4.2, 1.12), (-2.3, 4.2, 1.0), (2.3, 4.2, 0.88), (6.9, 4.2, 0.76)]


def shade(hexc, k):
    c = [int(hexc[i:i + 2], 16) for i in (1, 3, 5)]
    if k >= 1:
        c = [round(v + (255 - v) * (k - 1) * 1.2) for v in c]
    else:
        c = [round(v * k) for v in c]
    return "#%02X%02X%02X" % tuple(max(0, min(255, v)) for v in c)


def solid():
    """The ribbon as one solid shape, with the folders: for the one-colour layer."""
    whole = band(0.0, LAYERS[-1][0] - LAYERS[0][0] + LAYERS[0][1])
    return [whole] + [pts for pts, _ in shapes()[len(LAYERS):]]


def shapes():
    """(points, fill) where fill is a colour or ('v', y0, y1, [(offset, colour)...]) for a top-to-bottom gradient."""
    out = []
    y_top, y_bot = tf((0, 24))[1], tf((0, 86))[1]
    for d, w, k in LAYERS:
        stops = [(0.0, shade(WARM[0], k)), (0.22, shade(WARM[1], k)), (0.40, shade(WARM[2], k)),
                 (0.52, shade(COOL[0], k)), (0.74, shade(COOL[1], k)), (1.0, shade(COOL[2], k))]
        out.append((band(d, w), ("v", y_top, y_bot, stops)))
    # Top end: an orange folder holding papers, where the ribbon starts
    body, tab = folder_back(56.0, 18.0, 88.0, 40.0, 12.0, 4.0, r=2.2)
    out.append((body, ("v", tf((0, 14))[1], tf((0, 40))[1], [(0, "#F9AE4C"), (1, "#E4704A")])))
    out.append((tab, "#F9AE4C"))
    for i, (dy, col) in enumerate([(0, "#E6DFD2"), (1.8, "#F5F0E6"), (3.6, "#FFFFFF")]):
        out.append(([tf(p) for p in rrect(58.5 + i * 0.5, 17.5 + dy, 85.5 - i * 0.5, 32.0, 1.0)], col))
    out.append((slanted_front(55.0, 25.5, 90.0, 41.0, 4.0, r=2.0), ("v", tf((0, 25))[1], tf((0, 41))[1], [(0, "#FFCB63"), (1, "#FF904E")])))
    # Bottom end: a glassy blue folder where the ribbon finishes
    body, tab = folder_back(18.0, 68.0, 50.0, 90.0, 11.0, 3.6, r=2.2)
    out.append((body, ("v", tf((0, 64))[1], tf((0, 90))[1], [(0, "#62AEF7"), (1, "#4B5FD6")])))
    out.append((tab, "#62AEF7"))
    out.append((slanted_front(16.5, 75.0, 52.0, 91.0, -3.5, r=2.0), ("v", tf((0, 75))[1], tf((0, 91))[1], [(0, "#93D0FF"), (1, "#5A7CEB")])))
    # The little folder mark on the glass front
    mb, mt = folder_back(21.0, 79.0, 28.5, 84.0, 3.2, 1.2, r=0.8)
    out.append((mb, "#E6F4FF"))
    out.append((mt, "#E6F4FF"))
    return out


BG = ("v", 0, 108, [(0, "#2B3C5C"), (1, "#141C30")])


# ---- Vector drawable output ----
def path_data(pts):
    return "M" + " L".join("%.2f,%.2f" % p for p in pts) + " Z"


def fill_xml(fill, indent):
    if isinstance(fill, str):
        return None, ' android:fillColor="%s"' % fill
    _, y0, y1, stops = fill
    items = "".join('\n%s        <item android:offset="%.2f" android:color="%s" />' % (indent, o, c) for o, c in stops)
    inner = ('\n%s    <aapt:attr name="android:fillColor">\n%s    <gradient android:type="linear" android:startX="54" android:startY="%.2f"'
             ' android:endX="54" android:endY="%.2f">%s\n%s    </gradient>\n%s    </aapt:attr>\n%s' % (indent, indent, y0, y1, items, indent, indent, indent))
    return inner, ""


def vector(paths, comment):
    head = ('<?xml version="1.0" encoding="utf-8"?>\n<!-- %s Made by make_icon.py; edit that, not this. -->\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    xmlns:aapt="http://schemas.android.com/aapt"\n'
            '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n' % comment)
    body = ""
    for pts, fill in paths:
        inner, attr = fill_xml(fill, "    ")
        if inner is None:
            body += '    <path android:pathData="%s"%s />\n' % (path_data(pts), attr)
        else:
            body += '    <path android:pathData="%s">%s</path>\n' % (path_data(pts), inner)
    return head + body + "</vector>\n"


# ---- Preview, drawn from the same polygons ----
def hexrgb(h):
    return np.array([int(h[i:i + 2], 16) for i in (1, 3, 5)], float)


def paint(img, pts, fill, px):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).polygon([(x * px, y * px) for x, y in pts], fill=255)
    if isinstance(fill, str):
        layer = Image.new("RGB", img.size, tuple(int(v) for v in hexrgb(fill)))
    else:
        _, y0, y1, stops = fill
        ys = np.clip((np.arange(img.size[1]) / px - y0) / (y1 - y0), 0, 1)
        offs = [o for o, _ in stops]
        cols = np.array([hexrgb(c) for _, c in stops])
        row = np.stack([np.interp(ys, offs, cols[:, i]) for i in range(3)], 1)
        layer = Image.fromarray(np.repeat(row[:, None, :], img.size[0], 1).astype(np.uint8), "RGB")
    img.paste(layer, (0, 0), mask)


def render(px=10, mono=False):
    img = Image.new("RGB", (108 * px, 108 * px))
    if mono:
        img.paste((30, 60, 45), (0, 0, img.size[0], img.size[1]))
        for pts in solid():
            paint(img, pts, "#CDEBD7", px)
    else:
        paint(img, [(0, 0), (108, 0), (108, 108), (0, 108)], BG, px)
        for pts, fill in shapes():
            paint(img, pts, fill, px)
    return img


def preview(path):
    px = 10
    full, mono = render(px), render(px, mono=True)
    vis = int(72 * px)
    o = (108 * px - vis) // 2
    sheet = Image.new("RGB", (760, 300), (235, 235, 235))
    for i, (src, shape) in enumerate([(full, "circle"), (full, "squircle"), (mono, "circle")]):
        v = src.crop((o, o, o + vis, o + vis)).convert("RGBA")
        m = Image.new("L", (vis, vis), 0)
        d = ImageDraw.Draw(m)
        if shape == "circle":
            d.ellipse((0, 0, vis - 1, vis - 1), fill=255)
        else:
            d.rounded_rectangle((0, 0, vis - 1, vis - 1), radius=int(vis * 0.3), fill=255)
        v.putalpha(m)
        big, small = v.resize((192, 192), Image.LANCZOS), v.resize((48, 48), Image.LANCZOS)
        sheet.paste(big, (16 + i * 250, 16), big)
        sheet.paste(small, (16 + i * 250 + 72, 230), small)
    # how far the emblem reaches from the centre, against the 33-unit safe circle
    reach = max(math.hypot(x - CX, y - CY) for pts, _ in shapes() for x, y in pts)
    sheet.save(path)
    return reach


def fit(safe=33.0):
    global SCALE
    SCALE = 1.0
    reach = max(math.hypot(x - CX, y - CY) for pts, _ in shapes() for x, y in pts)
    SCALE = safe / reach


if __name__ == "__main__":
    fit()
    out, prev = sys.argv[1], sys.argv[2]
    with open(out + "/ic_launcher_background.xml", "w", encoding="utf-8", newline="\n") as f:
        f.write(vector([([(0, 0), (108, 0), (108, 108), (0, 108)], BG)], "Strata's icon background: deep navy."))
    with open(out + "/ic_launcher_foreground.xml", "w", encoding="utf-8", newline="\n") as f:
        f.write(vector(shapes(), "Strata's icon: an S of stacked folders, warm at the top, cool at the bottom."))
    with open(out + "/ic_launcher_monochrome.xml", "w", encoding="utf-8", newline="\n") as f:
        f.write(vector([(pts, "#FFFFFFFF") for pts in solid()], "The icon's S in one colour, for themed icons."))
    print("reach %.1f of 33 safe" % preview(prev))
