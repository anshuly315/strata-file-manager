#!/usr/bin/env bash
# Puts the committed state of main where Strata's own updater finds it: the "builds" branch, holding only the newest APK
# and version.json. Run on the laptop, after the full build and tests passed:  bash tools/publish.sh "What is new" "And this"
set -euo pipefail
cd "$(dirname "$0")/.."
[ $# -gt 0 ] || { echo "Say what is new, one line for each thing"; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "Commit first: the version number comes from the commits"; exit 1; }
git fetch -q origin main
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "Push main first"; exit 1; }
[ -n "${JAVA_HOME:-}" ] || export JAVA_HOME="C:/Program Files/Android/Android Studio1/jbr"
./gradlew :app:assembleDebug :app:assembleRelease -Ppublish -Dorg.gradle.daemon.idletimeout=120000 --console=plain -q
apk=app/build/outputs/apk/release/app-release.apk
python -I tools/newcalls.py app/build/outputs/apk/debug/app-debug.apk || { echo "This build would fail on older Android"; exit 1; }
python -I tools/kept.py "$apk" || { echo "The shrinker took away something Strata needs: see app/proguard-rules.pro"; exit 1; }
code=$(git rev-list --count HEAD); name="0.2.$code"
# What turns the line numbers of a crash report from this build back into Strata's own. Stays on this computer.
mkdir -p maps; gzip -c app/build/outputs/mapping/release/mapping.txt > "maps/strata-$code.txt.gz"
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
python -I - "$apk" "$work" "$code" "$name" "$@" <<'P'
import sys, zipfile, hashlib, json, shutil, os, re
apk, work, code, name, *notes = sys.argv[1:]
# Icon sets that may not be passed on: see .gitignore.
bad = [n for n in zipfile.ZipFile(apk).namelist() if re.match(r'assets/iconpacks/(windows|mit-)', n)]
if bad: sys.exit(f'{len(bad)} pictures in this build must not be published, such as {bad[0]}')
# Signed by the old public key handing over to Strata's private one, so it installs over older installs too.
import subprocess
here = os.path.dirname(os.path.abspath(apk))
signed = os.path.join(work, 'signed.apk')
done = subprocess.run([sys.executable, '-I', 'tools/sign_rotated.py', apk, signed], capture_output=True, text=True)
if done.returncode: sys.exit(done.stdout + done.stderr)
apk = signed
data = open(apk, 'rb').read()
if len(data) > 95_000_000: sys.exit('Too big for GitHub')
file = f'strata-{code}.apk'
shutil.copy(apk, os.path.join(work, file))
json.dump(dict(code=int(code), name=name, file=file, size=len(data), sha256=hashlib.sha256(data).hexdigest(), notes=notes),
          open(os.path.join(work, 'version.json'), 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
P
# One commit without a past, so old builds don't pile up in the repository.
export GIT_INDEX_FILE="$work/.index"
for f in "strata-$code.apk" version.json; do
  git update-index --add --cacheinfo "100644,$(git hash-object -w --no-filters "$work/$f"),$f"
done
# Credited as the commit it is built from.
credit=$(git log -1 --format='%(trailers:key=Co-Authored-By)')
commit=$(printf 'Strata %s\n\n%s\n' "$name" "$credit" | git commit-tree "$(git write-tree)")
git push -q --force origin "$commit:refs/heads/builds"
echo "Published Strata $name"
