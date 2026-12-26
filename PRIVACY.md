# Privacy

What Strata can reach, what it keeps, and what leaves your phone. Checked against the source code of version 0.2.324.

**In short:** no ads, no analytics, no crash reporting, no account, and no server run by this project. Your files leave the
phone only when you send, share or copy them somewhere.

## What goes online, and when

| When | Where to | What is sent |
|---|---|---|
| Once a day while you use the app, unless switched off in Settings | `raw.githubusercontent.com` | A plain request for the newest version number. GitHub sees your IP address, as with any web page |
| You install an update | The same | A download request |
| You add a server or cloud | That server or cloud, directly | Your sign-in there, and whatever you copy, open or search |
| You use Google Drive | Google, through Google Play services on the phone | Permission to the whole Drive, as a file manager needs. Google's own terms apply to its library |
| You use *Download from a link* | The address you give | A download request |
| You switch on **AI names** and enter a key of your own | The company you choose (Google, OpenAI, Anthropic, or an address you type) | The file's name, type, size and date. Unless you switch it off, also the first lines of its text |
| You search the Wi-Fi for computers, TVs or LocalSend devices | Your local network | The usual "who is there" messages |
| You allow it on a saved web page | Whatever that page asks for | Off by default: pages open without scripts or internet |

There is nothing else. The list of trackers in the source code is what the APK page looks *for* in other apps.

## Sharing this phone

Web and FTP sharing **don't ask for a password unless you set one.** Until you do, anyone on the same Wi-Fi can open, change
and delete what you share, and Strata says so in red on that page. TVs can't enter a password, so DLNA sharing never asks.
SFTP and Windows sharing always do. You can also have Strata ask before letting in a new device, and stop by itself after
30 minutes without a connection.

Plain FTP, HTTP and WebDAV without HTTPS aren't encrypted. Use SFTP, FTPS or HTTPS on networks you don't trust.

## What stays on the phone

In the app's private storage, removed when you uninstall Strata:

- Settings, skins, bookmarks and tags
- Saved servers and sign-ins, and an AI key if you gave one, encrypted with a key held by the Android Keystore
- The history of transfers and recent changes, and recent searches. These hold file names and paths
- The search index, if you switched it on
- Previews, and files you chose to keep offline

In the phone's shared storage, where they stay after an uninstall:

- The vault, in a hidden folder named `.StrataVault`. Its files are locked with AES-256 and need your password
- The recycle bin. Its files aren't locked, so other apps with access to all files can read them

**Android's backup.** If your phone backs up apps, Android includes Strata's look and behaviour settings: skins, layout, smart
folders, and names you chose to hide. Saved servers, sign-ins, keys, the PIN and histories are left out.

## Permissions

| Permission | Why |
|---|---|
| All files access | To show and manage your folders. Strata can read and change everything in shared storage |
| Notifications | Progress of copies, sharing and music |
| Internet, network and Wi-Fi state, multicast | Servers, clouds, updates and finding devices nearby |
| Foreground services, keep awake | To finish long copies and keep sharing with the screen off |
| Start after a restart | Scheduled tasks |
| Ignore battery optimisation | Asked only if you tap Allow |
| Install and remove apps | The APK and Installed apps pages. Android asks you each time |
| See all installed apps | To tell whether an APK is already installed, and to list your apps |
| Usage access | Optional, given in Android's settings: when apps were last used and how big their caches are |
| Bluetooth | Browsing a paired device's files |
| Biometrics | Opening the vault or the app lock with a fingerprint. Strata never sees the fingerprint |
| Termux: run commands | Opening a folder in Termux, if you have it |

Strata doesn't ask for location, camera, microphone, contacts or messages.

## Root, Shizuku and wireless debugging

Off until you switch it on. With it, Strata can read and change files that belong to the system and to other apps, and with
root, everything on the phone. A mistake there can damage the phone. See [SECURITY.md](SECURITY.md).

## Changes

This page changes with the app, and Git keeps every earlier version. Something missing or wrong? Please
[open an issue](https://github.com/anshuly315/strata-file-manager/issues/new/choose).
