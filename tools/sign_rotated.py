#!/usr/bin/env python3
"""Signs an APK with Strata's private key, carrying the record that the old public key handed over to it.

Until 24 December 2026 every Strata build was signed with app/debug.keystore, which is in this public repository:
anyone could sign an "update" Android would accept. Strata now has its own key, kept outside the repository. A phone
that still has a build signed with the old key only accepts an update that proves the hand-over; that proof is the
rotation record ("lineage"). This script signs with both keys and attaches it, so the APK installs over old installs
(Android 9 and later) and over new ones. Once a phone has such a build, it refuses anything signed with the old key
alone. tools/publish.sh sends every published build through here.

    python -I tools/sign_rotated.py <in.apk> [<out.apk>]

Reads keystore.properties in the owner's strata-signing folder (or the file STRATA_SIGNING names). No password is
printed or passed on a command line.
"""
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def props(path):
    out = {}
    with open(path, encoding="utf-8", errors="replace") as f:
        for line in f:
            if "=" in line and not line.lstrip().startswith("#"):
                k, v = line.split("=", 1)
                out[k.strip()] = v.strip()
    return out


def apksigner():
    sdk = os.environ.get("ANDROID_HOME") or os.path.join(os.environ.get("LOCALAPPDATA", ""), "Android", "Sdk")
    tools = os.path.join(sdk, "build-tools")
    versions = sorted(os.listdir(tools), key=lambda v: [int(x) if x.isdigit() else 0 for x in v.split(".")])
    return os.path.join(tools, versions[-1], "apksigner.bat" if os.name == "nt" else "apksigner")


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    src = os.path.abspath(sys.argv[1])
    dst = os.path.abspath(sys.argv[2]) if len(sys.argv) > 2 else src[:-4] + "-rotated.apk"
    own = os.environ.get("STRATA_SIGNING") or os.path.join(os.path.expanduser("~"), "strata-signing", "keystore.properties")
    if not os.path.isfile(own):
        sys.exit("The private signing key is not set up on this computer (" + own + ").")
    new = props(own)
    old_store = os.path.join(ROOT, "app", "debug.keystore")
    lineage = new.get("lineageFile") or os.path.join(os.path.dirname(new["storeFile"]), "strata-rotation.lineage")
    for needed in (src, old_store, new["storeFile"], lineage):
        if not os.path.isfile(needed):
            sys.exit("Missing: " + needed)
    env = dict(os.environ, STRATA_OLD="android", STRATA_NEW_STORE=new["storePassword"], STRATA_NEW_KEY=new["keyPassword"])
    env.setdefault("JAVA_HOME", "C:/Program Files/Android/Android Studio1/jbr")
    tool = apksigner()
    sign = [tool, "sign",
            "--ks", old_store, "--ks-key-alias", "androiddebugkey", "--ks-pass", "env:STRATA_OLD", "--key-pass", "env:STRATA_OLD",
            "--next-signer",
            "--ks", new["storeFile"], "--ks-key-alias", new["keyAlias"], "--ks-pass", "env:STRATA_NEW_STORE", "--key-pass", "env:STRATA_NEW_KEY",
            "--lineage", lineage,
            # The new key counts from Android 9, the first version that understands a hand-over. (apksigner's own
            # default is Android 13.) Android 8 has none: there the old key stays the app's identity.
            "--rotation-min-sdk-version", "28",
            "--out", dst, src]
    done = subprocess.run(sign, env=env, capture_output=True, text=True)
    if done.returncode:
        sys.exit("Signing failed:\n" + (done.stdout + done.stderr)[-1500:])
    check = subprocess.run([tool, "verify", "--print-certs", "--min-sdk-version", "28", dst], env=env, capture_output=True, text=True)
    if check.returncode:
        sys.exit("The signed APK does not verify:\n" + (check.stdout + check.stderr)[-1500:])
    for line in check.stdout.splitlines():
        if "SHA-256" in line:
            print(line.strip())
    idsig = dst + ".idsig"
    if os.path.isfile(idsig):
        os.remove(idsig)
    print("Signed:", dst)


if __name__ == "__main__":
    main()
