"""Lists the Java calls in Strata's own code that Android's oldest supported version doesn't have, and fails if there are any.

Lint only looks at the Android modules, and core/vfs, core/net and core/apk are plain Kotlin, so it never sees these:
adding to the Vault failed on Android 8 to 12 this way. Run by publish.sh:  python tools/newcalls.py app-debug.apk
It needs the debug build: the shrinker (R8) moves such calls, its libraries' guarded ones too, into classes of its own.
"""
import collections, glob, os, re, subprocess, sys, tempfile, zipfile
import xml.etree.ElementTree as ET

OLDEST = 30  # minSdk in app/build.gradle.kts
sdk = os.environ.get('ANDROID_HOME') or os.path.join(os.environ.get('LOCALAPPDATA', ''), 'Android', 'Sdk')


def newest(pattern):
    found = glob.glob(os.path.join(sdk, pattern))
    if not found: sys.exit('Not in the Android SDK: ' + pattern)
    return max(found, key=lambda f: [int(n) for n in re.findall(r'\d+', f[len(sdk):])])


classes = {}
for c in ET.parse(newest('platforms/android-*/data/api-versions.xml')).getroot().iter('class'):
    came = int((c.get('since') or '1').split('.')[0])
    members = {x.get('name'): int((x.get('since') or str(came)).split('.')[0]) for x in c if x.tag == 'method'}
    classes[c.get('name')] = (came, members, [x.get('name') for x in c if x.tag in ('extends', 'implements')])


def since(cls, call, seen=()):
    """The Android version a call works from, looked up through the classes it is inherited from. None if unknown."""
    if cls in seen or cls not in classes: return None
    came, members, above = classes[cls]
    if call in members: return max(came, members[call])
    found = [v for v in (since(a, call, (*seen, cls)) for a in above) if v is not None]
    return max(came, min(found)) if found else None


dump = newest('build-tools/*/dexdump' + ('.exe' if os.name == 'nt' else ''))
hits, looked = collections.defaultdict(set), 0
with tempfile.TemporaryDirectory() as work:
    with zipfile.ZipFile(sys.argv[1]) as z:
        for n in z.namelist():
            if re.fullmatch(r'classes\d*\.dex', n): z.extract(n, work)
    for dex in glob.glob(os.path.join(work, '*.dex')):
        with subprocess.Popen([dump, '-d', dex], stdout=subprocess.PIPE, text=True, encoding='utf-8', errors='replace') as p:
            cls = method = ''
            for line in p.stdout:
                if 'Class descriptor' in line: cls = line.split("'")[1]
                if 'ApiModelOutline' in cls: sys.exit('This build was shrunk, so its calls have moved. Give the debug build instead.')
                elif re.match(r'\s+name\s+: ', line): method = line.split("'")[1]
                elif cls.startswith('Lapp/strata') and 'invoke-' in line:
                    m = re.search(r'L(javax?/[\w/$]+);\.([\w<>$]+):(\([^)]*\)\S+)', line)
                    if not m: continue
                    looked += 1
                    v = since(m[1], m[2] + m[3])
                    if v and v > OLDEST: hits[v, f'{m[1]}.{m[2]}'].add(f'{cls[1:-1]}.{method}')
for (v, call), where in sorted(hits.items()): print(f'Only from Android API {v}: {call}, used in {", ".join(sorted(where))}')
print(f'{looked} Java calls looked at, {len(hits)} newer than API {OLDEST}')
sys.exit(1 if hits or not looked else 0)
