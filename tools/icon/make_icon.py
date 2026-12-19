"""Draws Strata's icon (an open folder with an S on its front) as vector shapes on a 108-unit adaptive-icon canvas.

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


# ---- The S: a ribbon of three bars joined by two half circles ----
def s_band(cx, cy, r, half, d, w, steps=60, caps=False):
    """One layer of an S centred on (cx, cy): arcs of radius r, bars reaching `half` past the arc centres."""
    lc, rc = (cx - half * 0.35, cy - r), (cx + half * 0.35, cy + r)
    x0, x1 = cx + half, cx - half

    def side(off):
        pts = [(x0, cy - 2 * r + off), (lc[0], cy - 2 * r + off)]
        rr = r - off
        for i in range(1, steps):
            a = math.radians(270 - 180 * i / steps)
            pts.append((lc[0] + rr * math.cos(a), lc[1] + rr * math.sin(a)))
        pts += [(lc[0], cy - off), (rc[0], cy - off)]
        rr = r + off
        for i in range(1, steps):
            a = math.radians(-90 + 180 * i / steps)
            pts.append((rc[0] + rr * math.cos(a), rc[1] + rr * math.sin(a)))
        pts += [(rc[0], cy + 2 * r + off), (x1, cy + 2 * r + off)]
        return pts
    a, b = side(d - w / 2), side(d + w / 2)
    if not caps:
        return [tf(p) for p in a + b[::-1]]

    def cap(p, q, outward):
        mx, my = (p[0] + q[0]) / 2, (p[1] + q[1]) / 2
        rr = math.hypot(p[0] - q[0], p[1] - q[1]) / 2
        a0 = math.atan2(p[1] - my, p[0] - mx)
        return [(mx + rr * math.cos(a0 + outward * math.pi * k / 16), my + rr * math.sin(a0 + outward * math.pi * k / 16)) for k in range(1, 16)]
    end = cap(a[-1], b[-1], -1)     # the bottom bar ends on the left
    start = cap(b[0], a[0], -1)     # the top bar starts on the right
    return [tf(p) for p in a + end + b[::-1] + start]


def letter_s(cx, cy, r, lean, w, steps=70, wide=1.38):
    """A drawn S: two round bowls joined by a slanted spine, thickest in the middle, round at both ends.

    The bowls are circles of radius r centred above-left and below-right of (cx, cy); `lean` is how far
    each sits off the centre line sideways, which slants the spine. w is the stroke at its thickest.
    """
    c1 = (cx - lean, cy - r * 1.02)
    c2 = (cx + lean, cy + r * 1.02)
    dx, dy = c2[0] - c1[0], c2[1] - c1[1]
    d = math.hypot(dx, dy)
    tn = math.atan2(dy, dx) + math.acos(min(1.0, 2 * r / d))   # where the spine leaves the upper bowl
    line = []
    a0, a1 = math.radians(328), tn                              # upper bowl: from its upper right, over the top
    for i in range(steps + 1):
        a = a0 + (a1 - a0) * i / steps
        line.append((c1[0] + r * math.cos(a), c1[1] + r * math.sin(a)))
    b0 = tn + math.pi                                           # lower bowl: from the spine round to its lower left
    b1 = math.radians(148) + 2 * math.pi
    for i in range(steps + 1):
        a = b0 + (b1 - b0) * i / steps
        line.append((c2[0] + r * math.cos(a), c2[1] + r * math.sin(a)))
    # bowls wider than tall, as a letter's are
    line = [(cx + (x - cx) * wide, y) for x, y in line]
    # the stroke: thicker through the spine, finer toward the ends
    n = len(line)
    left, right = [], []
    for i, (x, y) in enumerate(line):
        px, py = line[max(i - 1, 0)]
        qx, qy = line[min(i + 1, n - 1)]
        tx, ty = qx - px, qy - py
        L = math.hypot(tx, ty) or 1.0
        nx, ny = -ty / L, tx / L
        half = w / 2 * (0.78 + 0.22 * math.sin(math.pi * i / (n - 1)))
        left.append((x + nx * half, y + ny * half))
        right.append((x - nx * half, y - ny * half))

    def cap(p, q, centre, half, flip):
        a = math.atan2(p[1] - centre[1], p[0] - centre[0])
        return [(centre[0] + half * math.cos(a + flip * math.pi * k / 12), centre[1] + half * math.sin(a + flip * math.pi * k / 12)) for k in range(1, 12)]
    end_half = w / 2 * 0.78
    outline = left + cap(left[-1], right[-1], line[-1], end_half, -1) + right[::-1] + cap(right[0], left[0], line[0], end_half, -1)
    return [tf(p) for p in outline]


def rrect(x0, y0, x1, y1, r, steps=8):
    pts = []
    for cx, cy, a0 in ((x1 - r, y0 + r, -90), (x1 - r, y1 - r, 0), (x0 + r, y1 - r, 90), (x0 + r, y0 + r, 180)):
        for i in range(steps + 1):
            a = math.radians(a0 + 90 * i / steps)
            pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return pts


def T(pts):
    return [tf(p) for p in pts]


# ---- The folder: back with its tab, papers, front panel ----
BACK = (14.0, 27.0, 94.0, 84.0)      # x0, y0, x1, y1
TAB = (14.0, 19.0, 46.0)             # x0, top, x1 (the tab's top edge before it slopes down)
FRONT = (11.0, 45.0, 97.0, 88.0)
S_AT = (54.0, 66.5, 7.4, 1.6, 8.2)  # centre x, y, arc radius, half width, stroke


def tab_shape():
    x0, top, x1 = TAB
    r = 5.0
    pts = [(x0, BACK[1] + 6)]
    for i in range(9):                                     # rounded top-left corner
        a = math.radians(180 + 90 * i / 8)
        pts.append((x0 + r + r * math.cos(a), top + r + r * math.sin(a)))
    pts += [(x1, top), (x1 + 6.0, BACK[1] + 0.5), (x1 + 8.0, BACK[1] + 6)]
    return pts


def shapes():
    """(points, fill): fill is a colour or ('v', y0, y1, [(offset, colour)...]), a top-to-bottom gradient."""
    out = []
    cool = ("v", tf((0, 19))[1], tf((0, 84))[1], [(0, "#45D0C4"), (0.5, "#3A8BEA"), (1, "#5B4BD6")])
    out.append((T(tab_shape()), cool))
    out.append((T(rrect(*BACK, 5.0)), cool))
    # Papers, fanned a little, the front one with lines of text
    for i, (dx, col) in enumerate([(-1.5, "#DCD6CB"), (0.8, "#EEE9E0"), (0.0, "#FFFFFF")]):
        out.append((T(rrect(25.0 + dx + i, 24.0 + i * 2.2, 83.0 + dx - i, 60.0, 2.0)), col))
    for k, (x0, x1) in enumerate([(33.0, 70.0), (33.0, 75.0), (33.0, 62.0)]):
        y = 32.0 + k * 4.2
        out.append((T(rrect(x0, y, x1, y + 1.6, 0.8)), "#C9CFDA"))
    # Front panel, warm, with a light edge along its top
    warm = ("v", tf((0, 45))[1], tf((0, 87))[1], [(0, "#FFCB63"), (0.55, "#FF9450"), (1, "#F2665F")])
    out.append((T(rrect(*FRONT, 6.0)), warm))
    out.append((T(rrect(FRONT[0] + 3, FRONT[1] + 0.8, FRONT[2] - 3, FRONT[1] + 2.4, 0.8)), "#FFE3A3"))
    out += front_s(S_STYLE)
    return out


# Which S sits on the folder's front (see front_s). make_icon.py --sheet draws them all side by side.
S_STYLE = "layered"
S_STYLES = ["layered", "layered-bold", "layered-two"]
RIBBON = (54.0, 66.5, 6.6, 12.5)   # centre x, y, arc radius, half width of the blocky S


def dot(x, y, r, steps=24):
    return [tf((x + r * math.cos(2 * math.pi * k / steps), y + r * math.sin(2 * math.pi * k / steps))) for k in range(steps)]


def ribbon_layers(colours, width, gap, caps=False):
    """The blocky S as stripes side by side, each its own colour, like layers of rock."""
    cx, cy, r, half = RIBBON
    n = len(colours)
    stripe = (width - gap * (n - 1)) / n
    out = []
    for k, col in enumerate(colours):
        d = -width / 2 + stripe / 2 + k * (stripe + gap)
        out.append((s_band(cx, cy, r, half, d, stripe), col))
        if caps:
            out.append((dot(cx + half, cy - 2 * r + d, stripe / 2), col))
            out.append((dot(cx - half, cy + 2 * r + d, stripe / 2), col))
    return out


def front_s(style):
    cx, cy, r, half = RIBBON
    white = ("v", tf((0, cy - 2 * r))[1], tf((0, cy + 2 * r))[1], [(0, "#FFFFFF"), (1, "#FFEBD2")])
    shadow = [(s_band(cx + 0.8, cy + 1.1, r, half, 0.0, 7.6), "#D4513F")]
    if style == "ribbon":      # the earlier blocky S: two layers, square ends
        return shadow + ribbon_layers(["#FFFFFF", "#FFF0DA"], 7.6, 0.0)
    if style == "rounded":     # the same S with round ends
        return [(p, "#D4513F") for p, _ in ribbon_layers(["#000"], 7.6, 0, caps=True)] and \
            [(tf_shift(p, 0.8, 1.1), "#D4513F") for p, _ in ribbon_layers(["#000"], 7.6, 0, caps=True)] + ribbon_layers([white], 7.6, 0, caps=True)
    if style.startswith("layered"):   # the layers of 3 with the round ends of 2
        width, gap, cols = {
            "layered": (8.4, 0.6, ["#FFFFFF", "#FFEFD8", "#FFD9B5"]),
            "layered-bold": (9.4, 0.5, ["#FFFFFF", "#FFEFD8", "#FFD9B5"]),
            "layered-two": (8.6, 0.7, ["#FFFFFF", "#FFE2C2"]),
        }[style]
        under = [(tf_shift(p, 0.8, 1.1), "#D4513F") for p, _ in ribbon_layers(["#000"], width, 0, caps=True)]
        return under + ribbon_layers(cols, width, gap, caps=True)
    if style == "strata":      # three layers with thin gaps: white, cream, peach
        return shadow + ribbon_layers(["#FFFFFF", "#FFEFD8", "#FFD9B5"], 8.4, 0.7)
    if style == "cool":        # the S in option 3's cool layers
        return [(tf_shift(p, 0.8, 1.1), "#C9483B") for p, _ in ribbon_layers(["#000"], 8.4, 0)] + \
            ribbon_layers(["#45D0C4", "#3A8BEA", "#5B4BD6"], 8.4, 0.6)
    if style == "navy":        # a dark S standing out on the orange
        return ribbon_layers(["#1E2A40"], 7.8, 0.0, caps=True)
    if style == "letter":      # the drawn letter
        lx = S_AT
        return [(letter_s(lx[0] + 0.8, lx[1] + 1.2, lx[2], lx[3], lx[4]), "#CF4E3E"), (letter_s(*lx), white)]
    raise ValueError(style)


def tf_shift(pts, dx, dy):
    return [(x + dx * SCALE, y + dy * SCALE) for x, y in pts]


def mono_shapes():
    """One colour: the folder's back strip and tab, and the front with the S cut out of it."""
    cx, cy, r, half = RIBBON
    back = rrect(BACK[0], BACK[1], BACK[2], FRONT[1] - 2.5, 5.0)
    return [(T(tab_shape()), None), (T(back), None), (T(rrect(*FRONT, 6.0)), s_band(cx, cy, r, half, 0.0, 8.4, caps=True))]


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


def vector(paths, comment, holes=None):
    head = ('<?xml version="1.0" encoding="utf-8"?>\n<!-- %s Made by make_icon.py; edit that, not this. -->\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    xmlns:aapt="http://schemas.android.com/aapt"\n'
            '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n' % comment)
    body = ""
    for pts, fill in paths:
        if isinstance(fill, list):      # a shape with another cut out of it
            body += '    <path android:fillType="evenOdd" android:fillColor="#FFFFFFFF" android:pathData="%s %s" />\n' % (path_data(pts), path_data(fill))
            continue
        if fill is None:
            fill = "#FFFFFFFF"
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
        for pts, hole in mono_shapes():
            paint(img, pts, "#CDEBD7", px)
            if isinstance(hole, list):
                paint(img, hole, "#1E3C2D", px)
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


def fit(safe=34.0):
    global SCALE
    SCALE = 1.0
    reach = max(math.hypot(x - CX, y - CY) for pts, _ in shapes() for x, y in pts)
    SCALE = safe / reach


def sheet(path):
    """Every S style on the folder, in a rounded square, large and at home-screen size."""
    global S_STYLE
    px = 10
    vis = int(72 * px)
    o = (108 * px - vis) // 2
    img = Image.new("RGB", (len(S_STYLES) * 210 + 10, 300), (235, 235, 235))
    d = ImageDraw.Draw(img)
    for i, style in enumerate(S_STYLES):
        S_STYLE = style
        v = render(px).crop((o, o, o + vis, o + vis)).convert("RGBA")
        m = Image.new("L", (vis, vis), 0)
        ImageDraw.Draw(m).rounded_rectangle((0, 0, vis - 1, vis - 1), radius=int(vis * 0.3), fill=255)
        v.putalpha(m)
        big, small = v.resize((190, 190), Image.LANCZOS), v.resize((48, 48), Image.LANCZOS)
        img.paste(big, (10 + i * 210, 10), big)
        img.paste(small, (10 + i * 210 + 71, 215), small)
        d.text((10 + i * 210 + 80, 275), "%d %s" % (i + 1, style), fill=(40, 40, 40))
    img.save(path)


if __name__ == "__main__":
    fit()
    if sys.argv[1] == "--sheet":
        sheet(sys.argv[2])
        sys.exit()
    out, prev = sys.argv[1], sys.argv[2]
    with open(out + "/ic_launcher_background.xml", "w", encoding="utf-8", newline="\n") as f:
        f.write(vector([([(0, 0), (108, 0), (108, 108), (0, 108)], BG)], "Strata's icon background: deep navy."))
    with open(out + "/ic_launcher_foreground.xml", "w", encoding="utf-8", newline="\n") as f:
        f.write(vector(shapes(), "Strata's icon: an open folder of papers with a layered S on its front."))
    with open(out + "/ic_launcher_monochrome.xml", "w", encoding="utf-8", newline="\n") as f:
        f.write(vector(mono_shapes(), "The icon in one colour, for themed icons: a folder with the S cut out."))
    print("reach %.1f units from the centre (visible area: 36)" % preview(prev))
