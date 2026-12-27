# Installing and building

## Install a published build

Strata needs Android 11 or newer.

1. Open the [`builds` branch](https://github.com/anshuly315/strata-file-manager/tree/builds). It holds the newest APK and
   `version.json`, and nothing else.
2. Download `strata-….apk` and open it on your phone.
3. Allow the install, then allow **All files access** when Strata asks.

To check the download, compare its SHA-256 with the one in
[`version.json`](https://github.com/anshuly315/strata-file-manager/blob/builds/version.json):

```
sha256sum strata-324.apk
```

You can also check who signed it. The certificate's SHA-256 should be
`a2c98ba63dee1c1d857a045119b87afa84a59747131b406d6e7abebd912f9b81`:

```
apksigner verify --print-certs strata-324.apk
```

Updates install over the old version and keep your settings. Strata compares the checksum of each update it downloads, and
Android refuses one with a different signature.

## Build from source

You need:

- **Git,** and a full clone. The version number is the number of commits.
- **JDK 17 or newer.** The one inside Android Studio works.
- **Android SDK Platform 37.1.** No NDK is needed.

```
git clone https://github.com/anshuly315/strata-file-manager.git
cd strata-file-manager
./gradlew :app:assembleDebug
```

On Windows, use `gradlew.bat`. Gradle downloads itself the first time.

| Command | What it does |
|---|---|
| `./gradlew :app:assembleDebug` | Debug APK, in `app/build/outputs/apk/debug` |
| `./gradlew :app:assembleRelease` | Release APK, shrunk and much faster to use, in `app/build/outputs/apk/release` |
| `./gradlew test` | All unit tests |
| `./gradlew -PjvmOnly=true test` | Tests of the core modules only. Needs no Android SDK |
| `./gradlew :app:lintRelease` | Android lint. An error stops the build |

**In Android Studio:** open the folder, let it sync, and run the `app` configuration. Judge scrolling and animation on a
release build only, because debug builds of Compose are far slower.

## Signing

Without any setup, builds are signed with `app/debug.keystore`. That key is public, so use it for testing only.

To sign with your own key, make one and describe it in a properties file **outside** the repository:

```properties
storeFile=/home/you/keys/strata.jks
storePassword=…
keyAlias=…
keyPassword=…
```

```
./gradlew :app:assembleRelease -Pstrata.signing=/home/you/keys/keystore.properties
```

## What differs in your own build

- **It doesn't install over the published app,** because the signature differs. Uninstalling the published app removes its
  settings and saved servers. Save the settings and make a vault backup first. To keep both apps, change `applicationId` in `app/build.gradle.kts`.
- **Google Drive won't sign in.** Google ties the sign-in to the app's id and signing key, so you need an Android client of
  your own in Google Cloud.
- **Dropbox and OneDrive** use ids registered for Strata. If you publish a fork, register your own and change them in
  `Clouds.kt`.
- **Two icon packs are missing.** The Windows 11 and MiXplorer theme icons aren't ours to share. The scripts in
  `tools/iconpacks` make them for private builds. An APK with them must not be published.

## When something goes wrong

| What you see | What to do |
|---|---|
| The build fails on `git rev-list` | You have a ZIP download, or Git isn't on the path. Clone the repository instead |
| A very low version number | The clone is shallow. Run `git fetch --unshallow` |
| `SDK location not found` | Set `ANDROID_HOME`, or put `sdk.dir=…` in `local.properties` |
| Failed to find platform `android-37.1` | Install SDK Platform 37.1 in the SDK Manager |
| Gradle runs out of memory | It asks for 4 GB. Lower `-Xmx4g` in `gradle.properties` |
| "App not installed" on the phone | An app with the same id and another signature is installed. See above |
| "Unauthorized" with `adb` | Accept the prompt on the phone, or revoke USB debugging authorisations and connect again |

## For the maintainer

`tools/publish.sh "What is new"` builds the pushed state of `main`, checks it, signs it with the private key and replaces the
`builds` branch. It refuses to publish without that key, or if the APK holds icons that may not be shared.

**Google Drive** only accepts apps it knows. In [Google Cloud](https://console.cloud.google.com/apis/credentials), the project
needs the Drive API switched on and an OAuth client of the type *Android* for `dev.anshul.strata`, once for each signing key.
Published builds carry two, because the old public key handed over to the private one:

| Key | SHA-1 |
|---|---|
| In use since 24 December 2026 | `49:F1:39:17:E7:4D:1E:6B:3F:F7:1E:DD:16:EF:38:68:A4:5A:17:4B` |
| Before that | `3E:38:AD:25:97:C3:A6:35:2F:59:F6:3C:34:FC:83:93:F5:5F:C9:A4` |

When Google turns a copy of Strata away, the message in the app names the keys of that very copy.
