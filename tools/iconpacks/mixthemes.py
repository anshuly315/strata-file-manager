"""
Takes the owner's MiXplorer theme files (.mit) into Strata's built-in themes.

    python tools/iconpacks/mixthemes.py <folder holding .mit files>

For each theme file it writes:
- core/skin/mix-themes/mit/<name>.txt: the theme's colour settings (its properties.xml) with a first line
  naming its folder picture and icon pack. core/skin/mix-themes/generate.py turns these into themes.
- app/src/main/assets/iconpacks/mit-<id>/: the theme's own icons, as Strata icon-pack pictures. These
  are the theme authors' pictures: git ignores the folder, so they are only in builds made here.

Then run core/skin/mix-themes/generate.py.
"""
import hashlib, io, os, re, sys, zipfile
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
COLOURS = os.path.join(ROOT, "core", "skin", "mix-themes", "mit")
PACKS = os.path.join(ROOT, "app", "src", "main", "assets", "iconpacks")

# MiXplorer picture name -> Strata icon roles (the first is the picture's own; the rest only stand in).
NAMES = {
    "folder": ["folder"],
    "file_icon_default": ["file"], "file_icon_apk": ["apk"], "file_icon_archive": ["archive"],
    "file_icon_7z": ["archive"], "file_icon_rar": ["archive"], "file_icon_audio": ["audio"],
    "file_icon_db": ["database"], "file_icon_doc": ["word"], "file_icon_epub": ["ebook"],
    "file_icon_excel": ["sheet"], "file_icon_font": ["font"], "file_icon_ttf": ["font"], "file_icon_font_ttf": ["font"],
    "file_icon_image": ["image"], "file_icon_key": ["cert"], "file_icon_markup": ["html", "json"],
    "file_icon_pdf": ["pdf"], "file_icon_ppoint": ["slides"], "file_icon_read": ["text", "markdown"],
    "file_icon_script": ["exec", "code"], "file_icon_torrent": ["torrent"], "file_icon_video": ["video"],
    "file_icon_drawer_internal": ["internal"], "file_icon_drawer_sd": ["sdcard"], "file_icon_drawer_usb": ["usb"],
    "file_icon_drawer_root": ["root"], "file_icon_drawer_trash": ["trash"], "file_icon_drawer_recent": ["folder_recent"],
    "file_icon_drawer_smb": ["server"], "file_icon_drawer_ftp": ["server"], "file_icon_drawer_sftp": ["server"],
    "file_icon_drawer_webdav": ["cloud"], "file_icon_drawer_document": ["folder_documents"],
    "file_icon_drawer_audio": ["folder_music"], "file_icon_drawer_video": ["folder_videos"],
    "file_icon_drawer_folder": ["folder_favorites"],
}
LARGEST = 192


def pictures(z):
    """Role -> (picture bytes, from its own name) for the theme's icons."""
    out = {}
    for name in sorted(z.namelist()):
        if not name.lower().endswith(".png") or name.lower().endswith(".9.png"):
            continue
        base = name.rsplit("/", 1)[-1][:-4].lower()
        for i, role in enumerate(NAMES.get(base, [])):
            own = i == 0
            if role in out and (out[role][1] or not own):
                continue
            out[role] = (z.read(name), own)
    return out


def main():
    src = sys.argv[1]
    os.makedirs(COLOURS, exist_ok=True)
    for f in os.listdir(COLOURS):
        os.remove(os.path.join(COLOURS, f))
    for d in os.listdir(PACKS):
        if d.startswith("mit-"):
            for f in os.listdir(os.path.join(PACKS, d)):
                os.remove(os.path.join(PACKS, d, f))
            os.rmdir(os.path.join(PACKS, d))
    count = packs = 0
    for folder, _, files in os.walk(src):
        for f in sorted(files):
            if not f.lower().endswith(".mit"):
                continue
            z = zipfile.ZipFile(os.path.join(folder, f))
            props = [n for n in z.namelist() if n.rsplit("/", 1)[-1].lower() == "properties.xml"]
            if not props:
                continue
            xml = z.read(props[0]).decode("utf-8", "replace")
            pics = pictures(z)
            folder_pic = hashlib.md5(pics["folder"][0]).hexdigest()[:12] if "folder" in pics else ""
            pack = ""
            if pics:
                digest = hashlib.md5()
                for role in sorted(pics):
                    digest.update(role.encode()); digest.update(pics[role][0])
                pack = "mit-" + digest.hexdigest()[:12]
                out = os.path.join(PACKS, pack)
                if not os.path.isdir(out):
                    os.makedirs(out)
                    for role, (data, _) in pics.items():
                        im = Image.open(io.BytesIO(data)).convert("RGBA")
                        side = max(im.size)
                        size = min(max(side, 144), LARGEST)
                        canvas = Image.new("RGBA", (side, side), (0, 0, 0, 0))
                        canvas.paste(im, ((side - im.width) // 2, (side - im.height) // 2))
                        canvas.resize((size, size), Image.LANCZOS).save(os.path.join(out, role + ".webp"), "WEBP", quality=92, method=6)
                    packs += 1
            stem = f[:-4]
            header = "<!-- strata: stem=%s folder=%s pack=%s -->\n" % (stem, folder_pic, pack)
            io.open(os.path.join(COLOURS, stem + ".txt"), "w", encoding="utf-8", newline="\n").write(header + xml)
            count += 1
    print("wrote %d themes and %d icon packs" % (count, packs))


main()
