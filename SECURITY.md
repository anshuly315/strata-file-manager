# Security

## Reporting a problem

Please don't describe a security problem in a public issue.

Go to the [Security tab](https://github.com/anshuly315/strata-file-manager/security) and choose **Report a vulnerability**. If
that button isn't there, open an issue that says only that you have a security report, and you will be given a private way to
send it.

Helpful to include: the version (Settings › Updates and about), the phone and Android version, the steps, and what someone
could do with it. Leave out real passwords and personal files.

Strata is made by one person in spare time. Reports are read as soon as possible, but there is no guaranteed answer time and
no bounty. You will be credited in the changelog if you like.

## Which versions get fixes

Only the newest build. There are no older branches.

## What counts

Most useful are ways to:

- read or change files through Strata without its owner's permission, from another app or over the network
- get past the app lock, the vault or the login of a shared folder
- reach the root or shell helper from another app
- make an archive write outside the folder it is unpacked into
- get Strata to install an update it shouldn't

Already known, and by design:

- Web and FTP sharing have no password until you set one. The app warns about it.
- FTP and plain HTTP aren't encrypted. The app allows them because many home servers offer nothing else.
- With root, Strata can do anything on the phone.
- `app/debug.keystore` in this repository is public. Published builds are signed with a private key that isn't here.
  **Don't trust an APK that carries only the old key,** whose certificate SHA-1 begins with `3E:38:AD:25`.

## Checking a download

[docs/BUILDING.md](docs/BUILDING.md#install-a-published-build) shows how to compare the checksum and the signature.
