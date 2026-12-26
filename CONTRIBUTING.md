# Contributing

Thank you for wanting to help. Bug reports, tries on hardware we don't have, design suggestions and code all count.

## Reporting

Use the [issue forms](https://github.com/anshuly315/strata-file-manager/issues/new/choose). For a bug, the most useful things
are the steps, the version, and the phone with its Android version. Check screenshots for private file names first. Security
problems go [another way](SECURITY.md).

The features under *Working, with limits* in [docs/FEATURES.md](docs/FEATURES.md#2-working-with-limits) need people with the
right device or account. "It works on my TV" is a real contribution.

## Code

1. For anything larger than a small fix, open an issue first, so no work is wasted.
2. Build the app: [docs/BUILDING.md](docs/BUILDING.md). For how it fits together, see
   [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
3. Make a branch from `main` and keep each commit to one thing.
4. Run the checks:

   ```
   ./gradlew test :app:lintRelease
   ```

5. Open a pull request and say what you tried by hand, and on which phone. Nothing builds by itself on GitHub: the
   maintainer starts builds.

### What we look for

- **Files are never lost.** Code that writes, moves or deletes must leave the old file in place until the new one is whole,
  and needs a test where it is interrupted.
- **Logic goes in `core`, with tests.** The core modules must stay free of Android.
- **New places implement `FileSystem`,** so the browser and the copy engine work with them unchanged.
- **Every skin still works.** Take colours from `LocalSkin`, and check light, dark and one glass skin.
- **Everyone can use it.** Give controls a name for TalkBack, keep touch targets at 48 dp, and try the largest text size.
- **Plain words on screen.** Short, in sentence case, and saying what will happen.
- **Few new dependencies.** Say why it is needed, and what its licence is.

### Other people's work

Only add code, icons or fonts whose licence fits GPL-3.0. Name the source in the file, and add it to `LicencesScreen.kt`, or
to `CREDITS.md` for icons. If an AI tool wrote a good part of your change, say so and make sure you understand it.

By contributing you agree that your work is published under the project's licence, GPL-3.0. You keep your copyright.

Please also read the [code of conduct](CODE_OF_CONDUCT.md).
