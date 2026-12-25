"""Checks that a shrunk build still has the code that is found by name while the app runs, and fails if any is missing.

The shrinker (R8) leaves out what it sees no use of. It can't see names in text, so app/proguard-rules.pro lists them;
this looks in the finished APK for what those rules are there for. Run by publish.sh:  python tools/kept.py app.apk
When a line is added to app/proguard-rules.pro, add what it protects here.
"""
import re, struct, sys, zipfile

BC = 'org.bouncycastle.'
P = BC + 'jcajce.provider.'
NEEDED = [  # class, method (or None), what stops working without it
    ('app.strata.elevated.HelperMain', 'main', 'Elevated access over wireless debugging'),
    ('app.strata.elevated.FileHelperImpl', '<init>', 'Elevated access through Shizuku'),
    (BC + 'jce.provider.BouncyCastleProvider', '<init>', 'SSH and certificates'),
    (P + 'asymmetric.RSA$Mappings', '<init>', 'RSA keys'),
    (P + 'asymmetric.EC$Mappings', '<init>', 'EC keys'),
    (P + 'asymmetric.EdEC$Mappings', '<init>', 'Ed25519 keys and X25519 key exchange'),
    (P + 'asymmetric.X509$Mappings', '<init>', 'certificates'),
    (P + 'asymmetric.edec.KeyPairGeneratorSpi$X25519', '<init>', 'SFTP connections'),
    (P + 'symmetric.AES$Mappings', '<init>', 'AES'),
    (P + 'digest.SHA256$Mappings', '<init>', 'SHA-256'),
    (P + 'keystore.PKCS12$Mappings', '<init>', 'key files for signing APKs'),
    ('android.sun.security.x509.SubjectKeyIdentifierExtension', '<init>', 'the wireless debugging certificate'),
    ('io.github.muntashirakon.crypto.spake2.Spake2Context', None, 'pairing for wireless debugging'),
    ('org.conscrypt.OpenSSLProvider', '<init>', 'wireless debugging'),
    ('net.engio.mbassy.dispatch.ReflectiveHandlerInvocation', '<init>', 'network drives (SMB)'),
    ('org.apache.mina.transport.socket.nio.NioProcessor', '<init>', 'the FTP server'),
    ('org.apache.sshd.common.io.nio2.Nio2ServiceFactoryFactory', '<init>', 'the SFTP server'),
    ('org.apache.sshd.common.session.SessionListener', None, 'the SFTP server'),
    ('org.apache.commons.compress.archivers.zip.X7875_NewUnix', '<init>', 'zip files'),
    ('com.github.luben.zstd.ZstdInputStream', '<init>', 'zst archives'),
    ('com.android.apksig.internal.asn1.Asn1Class', None, 'signing and checking APKs'),
    ('com.android.apksig.internal.pkcs7.SignedData', '<init>', 'signing and checking APKs'),
]


def number(b, at):
    value = shift = 0
    while True:
        c = b[at]; at += 1
        value |= (c & 127) << shift; shift += 7
        if c < 128: return value, at


def classes(b):
    """Every class in a .dex file with the names of its own methods."""
    _, strings, _, types, _, _, _, _, _, methods, count, defs = struct.unpack_from('<12I', b, 56)

    def text(i):
        at = number(b, struct.unpack_from('<I', b, strings + 4 * i)[0])[1]
        return b[at:b.index(0, at)].decode('utf-8', 'replace')

    for i in range(count):
        kind, *_, data, _ = struct.unpack_from('<8I', b, defs + 32 * i)
        name = text(struct.unpack_from('<I', b, types + 4 * kind)[0])[1:-1].replace('/', '.')
        own = set()
        if data:
            sizes, at = [], data
            for _ in range(4):
                n, at = number(b, at); sizes.append(n)
            for _ in range(2 * (sizes[0] + sizes[1])): _, at = number(b, at)
            for n in sizes[2:]:
                index = 0
                for _ in range(n):
                    step, at = number(b, at); index += step
                    own.add(index)
                    for _ in range(2): _, at = number(b, at)
        yield name, lambda own=own: {text(struct.unpack_from('<HHI', b, methods + 8 * m)[2]) for m in own}


found = {}
with zipfile.ZipFile(sys.argv[1]) as z:
    for n in z.namelist():
        if re.fullmatch(r'classes\d*\.dex', n): found.update(classes(z.read(n)))
gone = [(c, m, why) for c, m, why in NEEDED if c not in found or m and m not in found[c]()]
for c, m, why in gone: print(f'Missing: {c}{"." + m if m and c in found else ""}, needed for {why}')
print(f'{len(NEEDED) - len(gone)} of {len(NEEDED)} parts found by name are there, among {len(found)} classes')
sys.exit(1 if gone else 0)
