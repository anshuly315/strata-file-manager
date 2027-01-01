"""
Turns the MiXplorer theme exports in this folder into MixThemeData.kt, the data behind Strata's built-in
MiXplorer themes. Run it from this folder after changing an export:  python generate.py

Two exports are left out or replaced, because the files as exported were copies of another theme:
- "Corporate.txt" is byte for byte "Windows Platinum.txt", so only Windows Platinum is built.
- "Cinnamon Light.txt" is byte for byte "Ocean Light.txt" (teal). The light themes differ from one another
  only in their accent colour, so Cinnamon's light mode is made here from that same template with a
  cinnamon accent (CINNAMON_LIGHT). Replace it with a real export when there is one.
"""
import io, os, re, hashlib

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "kotlin", "app", "strata", "skin", "MixThemeData.kt")
ENTRY = re.compile(r'<entry\s+key\s*=\s*"([^"]+)"\s*>([^<]*)</entry>')
CINNAMON_LIGHT = "8A5A52"
SKIP = {"Corporate"}

def read(name):
    text = io.open(os.path.join(HERE, name + ".txt"), encoding="utf-8").read()
    return [(k.strip(), v.strip()) for k, v in ENTRY.findall(text)]

def digest(name):
    return hashlib.md5(open(os.path.join(HERE, name + ".txt"), "rb").read()).hexdigest()

names = sorted(f[:-4] for f in os.listdir(HERE) if f.endswith(".txt"))
themes = {}
for name in names:
    if name in SKIP:
        continue
    entries = read(name)
    if name == "Cinnamon Light" and digest(name) == digest("Ocean Light"):
        fixed = []
        for k, v in entries:
            v = v.replace("0C80A7", CINNAMON_LIGHT).replace("0C70A7", CINNAMON_LIGHT)
            if k == "highlight_bar_tool_buttons":
                v = "#FFD9D9D9"
            fixed.append((k, v))
        entries = fixed
    themes[name] = entries

lines = [
    "package app.strata.skin",
    "",
    "// Made by core/skin/mix-themes/generate.py from the MiXplorer theme exports beside it. Don't edit by hand.",
    "",
    "/** The entries of each bundled MiXplorer theme, as \"key=value\" pairs separated by ';'. */",
    "internal object MixThemeData {",
    "    val themes: Map<String, String> = linkedMapOf(",
]
for name, entries in themes.items():
    packed = ";".join("%s=%s" % (k, v) for k, v in entries)
    assert '"' not in packed and "$" not in packed
    lines.append('        "%s" to "%s",' % (name, packed))
lines += ["    )", ""]

# The owner's .mit theme files, written to mit/ by tools/iconpacks/mixthemes.py. Each keeps its file
# name, folder picture and icon pack as extra entries (__stem, __folder, __pack); the app groups them.
MIT = os.path.join(HERE, "mit")
# Themes the owner took out of the app. Their files may still lie in mit/, or come back with mixthemes.py.
REMOVED = ("MiX-DJs-Glass", "MiX-DJs-Pitch", "dracula")
HEAD = re.compile(r"<!-- strata: stem=(.*?) folder=(\S*) pack=(\S*) -->")
COMMENT = re.compile(r"<!--.*?-->", re.S)
lines += [
    "    /** The owner's MiXplorer theme files, packed the same way, with __stem, __folder and __pack. */",
    "    val files: List<String> = listOf(",
]
for name in sorted(os.listdir(MIT)) if os.path.isdir(MIT) else []:
    if name.startswith(REMOVED):
        continue
    text = io.open(os.path.join(MIT, name), encoding="utf-8").read()
    head = HEAD.match(text)
    entries = [(k.strip(), v.strip()) for k, v in ENTRY.findall(COMMENT.sub("", text))]
    entries += [("__stem", head.group(1)), ("__folder", head.group(2)), ("__pack", head.group(3))]
    packed = ";".join("%s=%s" % (k, v.replace(";", ",")) for k, v in entries)
    packed = packed.replace("\\", "\\\\").replace("$", "\\$").replace('"', '\\"')
    lines.append('        "%s",' % packed)
lines += ["    )", "}", ""]
io.open(OUT, "w", encoding="utf-8", newline="\n").write("\n".join(lines))
print("wrote %d themes" % len(themes))
