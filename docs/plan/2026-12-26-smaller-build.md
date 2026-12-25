# A smaller Strata (26 Dec 2026)

The release build is now shrunk (R8): code and pictures nothing uses are left out. The owner also set **Android 11** as
the oldest version Strata runs on (it was 8).

| | Before (0.2.306) | Now |
|---|---|---|
| The phone's own build, all icon sets | 45.9 MB | 25.4 MB |
| Classes | 57,654 | 12,211 |
| Cold start, same emulator, 7 runs each | 0.9 to 1.4 s | 1.0 to 1.5 s: no difference to speak of |
| Memory just after starting, one reading each | 107 MB | 75 MB |

What fills it now: code 6.4 MB, native libraries 10 MB (four processor types, most of it Conscrypt for wireless
debugging), icon sets 3 MB, fonts and other resources 3 MB. A download for one processor type only would save about 7 MB
more, but the updater offers one file for every phone.

## What keeps it working

- `app/proguard-rules.pro` lists what is found by name while Strata runs, with who looks for it.
- `tools/kept.py` looks in the finished APK for those parts. `tools/newcalls.py` now reads the debug build, because the
  shrinker moves the calls it looks for. `tools/publish.sh` runs both, and stops if either finds something.
- `tools/publish.sh` keeps `maps/strata-<version>.txt.gz`, which turns the line numbers of a crash report back into
  Strata's own (`retrace`). Back that folder up with the signing key if crash reports matter.

## What was checked by hand on the shrunk build

**Android 17 emulator**

- 23 sample files, good and broken, opened as before; about 28 screens walked.
- Sharing: web, https, FTP, encrypted FTP, SFTP, Windows sharing, TV. A 3 MB file came back identical over web and SFTP.
  Strata's own SMB, FTP, FTPS, SFTP and WebDAV sides listed, read and wrote. An unknown certificate is refused.
- SSH keys (Ed25519, RSA, EC with a password) against a separate SSH server.
- Archives: 7z, zip, locked zip, tar with gz, bz2, xz and zst, gz, bz2, xz, ar, cpio, iso.
- Vault, Lock/Unlock (.aes), PDFs (joined, and with a password), APK check, new key and signing (apksigner agrees).
- Renaming three files by a pattern, saving a text, turning a photo and saving a copy, reading a database.
- Two of the five widgets placed; each shows its own content. Google's sign-in page opens (nobody signed in).
- Wireless debugging: pairing, helper, opening /data/local/tmp and Android/data.

**Android 11 emulator, the oldest supported**

- 16 sample files and 16 screens; SMB, SFTP and FTPS connections to Strata itself; a file identical over SFTP.
- Pairing in the notification, helper, /data/local/tmp. Android/data is refused on this image (August 2021), because
  Android's own adb shell is refused there too.
- Vault in and out, locked zip, 7z and tar.xz made and unpacked, all identical.

**Not checked on the shrunk build:** Lock for a person, Shizuku, root, changing a database, scheduled tasks, the bins of
memory cards, receiving a file with LocalSend, signing in to a real cloud account, and Android 12 to 16. None was seen to
fail; they were not tried.

## Found on the way, not caused by the shrinking

- **Elevated access never started on Android 17** over wireless debugging: adb cleared the helper away before it had cut
  itself loose. The start line now waits, and an older helper is found by the name it was started with. Test, and seen
  working on Android 17.
- **Compress could make an empty archive** in the wrong folder, when another app opened a folder behind its window. It now
  says that nothing is selected.
- **A settings file saved with Strata's first look** did not bring that look back. Test.
- Never supported, before or now: 7z archives packed with PPMd or Zstandard. Strata says so.
