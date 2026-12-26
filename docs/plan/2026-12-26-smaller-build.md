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

**Tried later the same day, on the shrunk build**

| | Where | Result |
|---|---|---|
| Lock for a person (.age) | Android 17 | Opened by a separate program (`pyrage`), identical; a file locked by it opened in Strata |
| Changing a database | Android 17 | Cell changed, row deleted, `integrity_check` ok, the copy from before kept |
| Scheduled tasks | Android 17 | Ran at once, and with Strata closed. Came back after a force-stop once Strata was opened (it didn't before, see `2026-12-26-settings-and-home.md`) |
| Bin of a memory card | Android 17 | Deleted to the card's own bin and restored |
| Receiving with LocalSend | Android 17 | Two files, checksums the same |
| Shizuku 13.6.0 | Android 17 | Connected; Android/data listed; a folder made in another app's folder |
| Root | Android 16 | Connected; /data/data listed; a folder made there. **With a stand-in for the root manager**, as the emulator's own `su` refuses apps; not tried with Magisk or KernelSU |
| Sign-in pages of Google, Dropbox, Microsoft, MEGA | Android 17 | All open. Nobody signed in |
| Android 12, 13, 14, 15, 16 | One emulator each | The same 17 screens and 11 sample files on each; no crash |

**Still not checked:** a real cloud account signed in, a real root manager, TalkBack from screen to screen.
