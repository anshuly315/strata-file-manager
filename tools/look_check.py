"""Finds looks typed by hand where a shared part of Strata should be used (see LOOK.md), and fails when a file gets more of them.

    python tools/look_check.py            compare with tools/look_baseline.json; when a file has fewer, lower its number there
    python tools/look_check.py --list     every place that counts today (add a kind, such as "corner", to see only those)

What was there on the day of the first run is allowed and written down per file. A file may go down, never up, and a new file
starts at zero. A place that is right by hand says why, on its own line, and isn't counted:   // look: a drawing, not a surface
Needs only Python.
"""
import json, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "app", "src", "main", "kotlin", "app", "strata"))
BASELINE = os.path.join(HERE, "look_baseline.json")

# kind -> (what finds it, what to use instead, files where it is the shared part itself)
KINDS = {
    "corner": (None, "the skin's corner: skinCard(), skin.shape, or Joined", ()),
    "colour": (re.compile(r"\bColor\(\s*0x[0-9A-Fa-f_]+|\bColor\.(?:White|Black|Red|Green|Blue|Yellow|Cyan|Magenta|Gray|LightGray|DarkGray)\b"),
               "LocalSkin.current.colors, or the named table that holds such colours", ()),
    "text": (re.compile(r"(?<![\w.])\d+(?:\.\d+)?f?\.sp\b"), "MaterialTheme.typography, or CodeSize for fixed-width letters", ("skin/CodeSize.kt",)),
    "time": (re.compile(r"\b(?:tween|snap)(?:<[^>()]*>)?\(\s*(?:\w+\s*=\s*)?\d+|\b(?:durationMillis|delayMillis)\s*=\s*\d+|\bspring(?:<[^>()]*>)?\("),
             "LocalMotion.current: spatial(), press(), effect() or millis()", ("motion/SkinMotion.kt",)),
    "dialog": (re.compile(r"(?<!\w)AlertDialog\("), "MovingDialog (motion/Effects.kt)", ("motion/Effects.kt",)),
    "switch": (re.compile(r"(?<![\w.])Switch\("), "FeelSwitch in a row with Modifier.turns (feel/Feel.kt)", ("feel/Feel.kt",)),
    "button": (re.compile(r"(?<![\w.])(?:Button|FilledTonalButton|OutlinedButton)\("),
               "SkinButton, SkinTonalButton or SkinOutlinedButton (skin/SkinButtons.kt)", ("skin/SkinButtons.kt",)),
}
SHAPE = re.compile(r"\b(?:\w*CornerShape|CornerRadius|rememberPressFeel|skinCard)\(")
FIXED_DP = re.compile(r"(?<![\w.])(\d+(?:\.\d+)?)f?\.dp\b")
CLAMPED = re.compile(r"shape\.\w+\.coerce\w+\(")
WAIVED = re.compile(r"//\s*look:\s*\S")


def blank(text):
    """The code with what stands in comments and strings blanked out, every character still in its place."""
    out, i, n = list(text), 0, len(text)

    def wipe(a, b):
        for k in range(a, min(b, n)):
            if out[k] != "\n":
                out[k] = " "

    while i < n:
        if text.startswith("//", i):
            end = text.find("\n", i); end = n if end < 0 else end
            wipe(i, end); i = end
        elif text.startswith("/*", i):
            end = text.find("*/", i + 2); end = n if end < 0 else end + 2
            wipe(i, end); i = end
        elif text.startswith('"""', i):
            end = text.find('"""', i + 3); end = n if end < 0 else end + 3
            wipe(i, end); i = end
        elif text[i] == '"':
            k = i + 1
            while k < n and text[k] not in '"\n':
                # "${...}" may hold strings of its own.
                if text.startswith("${", k):
                    depth, k = 1, k + 2
                    while k < n and depth:
                        depth += {"{": 1, "}": -1}.get(text[k], 0); k += 1
                    continue
                k += 2 if text[k] == "\\" else 1
            wipe(i, k + 1); i = k + 1
        elif text[i] == "'":
            m = re.compile(r"'(?:\\u[0-9A-Fa-f]{4}|\\.|[^'\\\n])'").match(text, i)
            i = m.end() if m else i + 1
        else:
            i += 1
    return "".join(out)


def closing(code, at):
    """Where the bracket opened just before [at] closes."""
    depth = 1
    while at < len(code) and depth:
        depth += {"(": 1, ")": -1}.get(code[at], 0); at += 1
    return at


def corners(code):
    for m in SHAPE.finditer(code):
        inside = code[m.end():closing(code, m.end())]
        if any(float(d) for d in FIXED_DP.findall(inside)) or CLAMPED.search(inside):
            yield m.start()


def places(rel, text):
    """(kind, line number, the line) for everything typed by hand in one file."""
    code, lines = blank(text), text.split("\n")
    for kind, (pattern, _, home) in KINDS.items():
        if rel in home:
            continue
        for at in corners(code) if pattern is None else (m.start() for m in pattern.finditer(code)):
            line = code.count("\n", 0, at)
            if not WAIVED.search(lines[line]):
                yield kind, line + 1, lines[line].strip()


def scan(root=ROOT):
    found = {}
    for folder, _, files in os.walk(root):
        for f in files:
            if f.endswith(".kt"):
                path = os.path.join(folder, f)
                rel = os.path.relpath(path, root).replace(os.sep, "/")
                for kind, line, text in places(rel, open(path, encoding="utf-8").read()):
                    found.setdefault(kind, {}).setdefault(rel, []).append((line, text))
    return found


def main(args):
    sys.stdout.reconfigure(encoding="utf-8")
    found = scan()
    now = {kind: {f: len(p) for f, p in sorted(found.get(kind, {}).items())} for kind in KINDS}
    if "--list" in args:
        for kind in [k for k in KINDS if k in args] or KINDS:
            print("== %s: %d in %d files. Use %s" % (kind, sum(now[kind].values()), len(now[kind]), KINDS[kind][1]))
            for f, p in sorted(found.get(kind, {}).items()):
                for line, text in p:
                    print("%s:%d  %s" % (f, line, text[:150]))
        return 0
    first = not os.path.exists(BASELINE)
    allowed = now if first else json.load(open(BASELINE, encoding="utf-8"))
    worse = [(k, f, allowed.get(k, {}).get(f, 0)) for k in KINDS for f, n in now[k].items() if n > allowed.get(k, {}).get(f, 0)]
    for kind, f, was in worse:
        print("%s: %s has %d typed by hand, %d allowed. Use %s" % (kind.upper(), f, now[kind][f], was, KINDS[kind][1]))
        for line, text in found[kind][f]:
            print("    %s:%d  %s" % (f, line, text[:150]))
    if worse:
        print("LOOK CHECK FAILED. The list shows every place in the file, old ones too; the newest is usually yours. If one is right by hand, "
              "say why on its line:  // look: why")
        return 1
    if first or now != allowed:
        json.dump(now, open(BASELINE, "w", encoding="utf-8", newline="\n"), indent=1, sort_keys=True)
        print("First list written." if first else "Fewer than before: the list is lowered. Commit tools/look_baseline.json too.")
    print("LOOK CHECK PASSED: " + ", ".join("%s %d" % (k, sum(now[k].values())) for k in KINDS))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
