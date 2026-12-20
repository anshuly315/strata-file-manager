# Cloud and network storage: Strata against Refile 1.12 and MiXplorer 6.71 (19 December 2026)

Read from the two apps installed on the owner's phone: their on-screen text and icon names only
(aapt2 string dump). No saved connections or accounts were looked at.

## What each one connects to

| Service | Strata | Refile 1.12 | MiXplorer 6.71 |
|---|---|---|---|
| Google Drive | yes | yes | yes, with Shared (Team) Drives |
| Dropbox | yes | yes, with share links | yes |
| OneDrive | yes | yes | yes |
| MEGA | – | yes (email, password, two-step code) | yes |
| S3-compatible: AWS, Backblaze B2, Cloudflare R2, Wasabi, MinIO | – | yes, one form with presets | Backblaze only |
| Box | – | – | yes |
| pCloud | WebDAV preset (US and EU) | through WebDAV preset (EU note) | yes, own API |
| Yandex Disk | WebDAV preset | through WebDAV preset (app password) | yes |
| Koofr | WebDAV preset | through WebDAV preset | – |
| Nextcloud / ownCloud | WebDAV presets | WebDAV presets | WebDAV |
| Telegram as storage | – | yes, through its Redrive plugin | yes |
| MediaFire, HiDrive, IDrive, SugarSync, 4sync, TeraBox, Baidu | – | – | yes |
| FTP / FTPS | explicit TLS | FTP, FTPS | FTP, FTPS, FTPES |
| SFTP | yes | yes | yes |
| SMB | yes | yes | yes |
| WebDAV | yes | yes | yes |
| NFS | – | yes | – |
| DLNA / UPnP media servers | – | yes | yes, and as a server |
| Bluetooth (browse another phone) | – | – | OBEX |
| USB drives, SD cards | yes | yes | yes, own OTG driver |
| Folders from other apps (Android's chooser) | yes | yes | yes |

## How they handle connections

**Refile:** cloud accounts sit on Home and in the side panel (a switch for each: *Show on Home*,
*Show in navigation panel*), with *%1$s of %2$s used*, *Make available offline* (pinned files),
*Share link* with expiry (1 hour, 1 day, 7 days) and *Links you shared*, and a plain note on what
happens to deleted files in each service. Sign-in problems are explained per service.

**MiXplorer:** every connection has detailed options: port, charset / filename encoding, passive
mode with passive IP and port, timeout in seconds, read-only, certificate checks, thumbnails per
storage (generate, cache, quality), hidden files, and *Parallel storage*. It also runs servers on the
phone: FTP(S), SFTP/SSH, SMB, HTTP/WebDAV, DLNA and torrent, with home-screen widgets for them.

## What Strata could add, in order

1. **Quick, no new sign-in apps needed:**
   - WebDAV presets: Nextcloud, ownCloud, pCloud (EU and US), Koofr and Yandex Disk, with app-password notes.
   - Implicit FTPS (FTPES is already in).
   - Per-connection options: charset, passive mode, timeout, read-only, SMB domain and version.
   - Storage used for clouds that report it.
   - *Show on Home* and *Show in side panel* switches.
2. **S3-compatible storage:** one form with AWS, B2, R2, Wasabi and MinIO presets. This is Strata's
   own small client (AWS Signature v4 over HTTPS), with no library.
3. **Share links** for Drive, Dropbox and OneDrive, with an expiry where the service allows one, and **offline pins**.
4. **Google Shared Drives, Box, pCloud's own API:** each needs a sign-in registration with the
   service (a client ID the owner creates).
5. **MEGA (dropped by the owner, 20 Dec):** its own encryption (each file is encrypted with a key held in the folder tree). This is
   a large piece of work, done with Strata's own code, or with MEGA's SDK (BSD-2, native, several MB).
6. **DLNA browsing, NFS:** medium.
7. **Telegram:** needs TDLib (Boost licence, 20 MB or more). Only if wanted.
8. **Servers on the phone** (FTP, SFTP, SMB, WebDAV, DLNA): Strata already shares to nearby
   phones and PCs; full servers belong with Phase 8.

## Done on 19 December, after this study

- Correction: Strata already had WebDAV presets for pCloud (US and EU), Koofr, Yandex Disk and
  Nextcloud. Added ownCloud, HiDrive, 4shared and Seafile.
- Per-connection *More settings*: read only (enforced for every kind), show on Home, and a timeout.
  For FTP also implicit TLS, active mode and file name encoding.
- Saved clouds on Home as storage cards with space used (Drive, Dropbox, OneDrive, WebDAV, SMB).
