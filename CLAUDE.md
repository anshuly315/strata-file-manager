# Strata: instructions for AI assistants

Strata is an Android file manager (Kotlin, Jetpack Compose, Android 11 and newer). The app is in `app/`, everything that needs
no Android screen in `core/`. This repository is public.

- **Before touching a screen, read [`LOOK.md`](LOOK.md).**
- How it is put together: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md). What it can do: [`docs/FEATURES.md`](docs/FEATURES.md).
- A `HANDOVER-*.md` in this folder is the next task. Delete it when the task is done.

## Build and check

[`docs/BUILDING.md`](docs/BUILDING.md) has the setup. Before calling anything finished:

```
python tools/look_check.py
./gradlew test :app:lintDebug :app:assembleDebug
```

One Gradle build at a time, no emulator running beside it, and no edits to sources while they compile. Judge scrolling and
motion on a release build only.

## Ask the owner first, every time

- Pushing, publishing, or installing on their phone. An earlier yes covers what was asked then, not later work.
- How something looks: show a picture first. After an audit or a check: show the list, then fix what they pick.
- Anything that could lose data, a new library, a new online service, the licence.

Local commits are fine: small, one subject each, with their tests.

## Never

- Uninstall the owner's Strata or clear its data, even to get past a signature refusal.
- Print or commit a key, token or password, or put an email address or device serial in the repository.
- Publish the Windows 11 or MiXplorer icon packs. `tools/publish.sh` refuses them; leave that check alone.
- Force-push, use a bare `git stash`, or undo or commit an edit you didn't make. Other sessions may share this machine.
- Remove a feature quietly, loosen a test to make it pass, or make up a result, a figure or a screenshot.

## Before you say "done"

1. It was tried in the running app, not only compiled.
2. You tried to break it: no network, an empty folder, a very long name, double taps, turning the phone, reopening the app.
3. You read your own diff. A fix has a test that fails without it.
4. `CHANGELOG.md` says what people will notice.
5. The report keeps apart what was seen, what was only read in the code, and what was not checked.
