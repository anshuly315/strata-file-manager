"""
Builds the "Windows 11" icon pack from a local copy of https://github.com/HaydenReeve/WindowsIcons
(icons from Windows 11 and other Microsoft products, owned by Microsoft; the repo has no licence).

The owner of this copy of Strata chose to use them in his own builds. They are written to
app/src/main/assets/iconpacks/windows/, which git ignores, so the Strata source never carries them.
Don't publish a build made with them.

    python tools/iconpacks/windows11.py <path to WindowsIcons> [--sheet preview.png]
"""
import os, sys
from PIL import Image

ROLES = {
    "folder": "folders/folder", "folder_open": "objects/libraries/folder", "folder_download": "folders/downloads",
    "folder_documents": "folders/documents", "folder_pictures": "folders/pictures", "folder_camera": "folders/pictures",
    "folder_music": "folders/music", "folder_videos": "folders/videos", "folder_public": "folders/share",
    "folder_recent": "folders/recent", "folder_favorites": "folders/favorites", "folder_remote": "folders/network",
    "folder_cloud": "folders/onedrive", "home": "folders/user", "trash": "objects/recyclebinempty",
    "trash_full": "objects/recyclebinfull",
    "internal": "devices/drives/drive", "sdcard": "devices/flashmemory", "usb": "devices/device",
    "root": "devices/drives/windows", "server": "devices/drives/network", "computer": "devices/computercase",
    "phone": "devices/cellphone", "cloud": "folders/onedrive",
    "file": "files/generic", "text": "files/text", "image": "files/image", "video": "files/video",
    "audio": "files/audio", "pdf": "files/document", "word": "files/office/worddocument",
    "sheet": "files/office/excelsheet", "slides": "files/office/powerpointpresent", "archive": "folders/zip",
    "apk": "applications/setup", "code": "applications/scripts", "html": "objects/globe",
    "json": "files/configuration", "markdown": "files/text2", "font": "files/font", "ebook": "objects/libraries/documents",
    "disk": "devices/discs/disc", "exec": "files/windowexecutable", "database": "files/office/accesstable",
    "cert": "objects/credentials", "torrent": "files/media",
}
SIZE = 192

def largest(path):
    im = Image.open(path)
    sizes = sorted(im.info.get("sizes", {im.size}), key=lambda s: s[0])
    im.size = sizes[-1]
    return im.convert("RGBA")

def main():
    src = os.path.join(sys.argv[1], "Icons")
    here = os.path.dirname(os.path.abspath(__file__))
    out = os.path.normpath(os.path.join(here, "..", "..", "app", "src", "main", "assets", "iconpacks", "windows"))
    os.makedirs(out, exist_ok=True)
    pictures = []
    for role, name in ROLES.items():
        path = os.path.join(src, name + ".ico")
        if not os.path.isfile(path):
            print("missing", name); continue
        im = largest(path).resize((SIZE, SIZE), Image.LANCZOS)
        im.save(os.path.join(out, role + ".webp"), "WEBP", quality=90, method=6)
        pictures.append((role, im))
    print("wrote", len(pictures), "pictures to", out)
    if "--sheet" in sys.argv:
        sheet_path = sys.argv[sys.argv.index("--sheet") + 1]
        cols = 10
        from PIL import ImageDraw
        sheet = Image.new("RGB", (cols * 110, ((len(pictures) + cols - 1) // cols) * 124), (235, 235, 235))
        d = ImageDraw.Draw(sheet)
        for i, (role, im) in enumerate(pictures):
            x, y = (i % cols) * 110, (i // cols) * 124
            t = im.copy(); t.thumbnail((96, 96)); sheet.paste(t, (x + 7, y + 4), t)
            d.text((x + 4, y + 106), role[:17], fill=(0, 0, 0))
        sheet.save(sheet_path)

main()
