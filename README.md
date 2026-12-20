<p align="center"><img src="docs/branding/logo-transparent.png" width="320" alt="Fountain Archives"></p>

# Fountain Archives

A file manager and archive utility by FountainPDL, built with Kotlin Multiplatform
and Compose Multiplatform.

## Status: Phase 6 (0.7.0)

New: built-in text and code editor with automatic language detection, hex viewer, picture viewer, checksums and
batch rename. Video, audio, PDF and Office files still open in another app until Phase 6b.

## Phase 5 (0.6.0)

Works now:

- Create archives from selected files and folders: zip, 7z, tar, tar.gz, tar.bz2, tar.xz, and single
  file gz, bz2, xz. Choose a name and a compression level. Zip and 7z can be password protected
  (AES-256); the password is never saved.
- Change a zip in place: add files and folders, remove entries, rename entries. Not available for
  other formats or for archives in Android picker folders (copy them to a normal folder first).

- Archives: open zip, 7z, tar, tar.gz/bz2/xz, gz, bz2, xz and RAR (RAR4 and older only; RAR5 is
  reported as unsupported). Browse folders, search, preview or open files inside, open nested
  archives, test integrity, and extract everything or a selection (here, or into a chosen folder).
- Passwords for encrypted zip and 7z are kept in memory only, never saved, and wiped when the
  archive closes.
- Extraction refuses unsafe paths (`..`, absolute paths), never creates links, stops on
  decompression bombs (asks first for suspicious ratios), and asks before replacing files.

- Home screen with storage use, quick access folders and folders you added.
- Folder browsing with breadcrumbs, list, compact and grid views, sorting and hidden files.
- File and folder details.
- Themes, accent colours, saved settings and a configurable home screen.
- Android storage access: optional file access, or only the folders you pick.
- Categories, search with filters, favourites, recently opened, thumbnails, folder sizes.
- Opening a file with another app.
- Select files, then copy, cut and paste, delete, rename, create folders and files, and share (Android). Conflicts ask what to do; progress shows with a Cancel button.

**Not included yet:** trash and undo (delete is permanent), a separate operations history screen and archive tools. This
version changes files only when you ask it to, and asks first before deleting or replacing. See [the roadmap](docs/ROADMAP.md).

## Modules

| Module | Purpose |
|---|---|
| `shared` | Shared Kotlin: core logic, theme and UI (Android, desktop, optional iOS) |
| `androidApp` | Android launcher and packaging |
| `desktopApp` | Desktop launcher and installers |

## Build with GitHub Actions

Every push to `main` runs the shared tests and a screen test, builds the debug APK,
runs Android lint, and packages Linux (`.deb`) and Windows (`.msi`) installers. The macOS
installer and iOS compile check run for `v*` tags or from **Actions > Build > Run workflow**.

Download builds from the run's **Artifacts** section. No local Gradle or Android
SDK is needed. No Gradle wrapper is committed; the workflow pins the Gradle version.

## Termux

```bash
pkg install git unzip gh
termux-setup-storage
gh auth login        # GitHub.com, HTTPS, browser
gh auth setup-git
git config --global user.name "FountainPDL"
git config --global user.email "you@example.com"   # use your own
```

First push from the project ZIP in Download:

```bash
cd ~ && unzip -p ~/storage/downloads/FountainArchives.zip FountainArchives/scripts/setup_push.sh > setup_push.sh && bash setup_push.sh
```

Everyday commands, run inside `~/projects/FountainArchives`:

```bash
git status
git add -A && git commit -m "Describe the change" && git push
gh run list --limit 5
gh run watch
gh run view --log-failed     # shows why a build failed
bash scripts/fetch_apk.sh    # saves the APK to Download
```

## Installing the APK

Install the artifact `FountainArchives-android` (`bash scripts/fetch_apk.sh`). It is an
optimised release build with id `com.fountainpdl.archives`, so it installs next to the old
debug app (`.debug`), and settings are not shared between them. The artifact
`FountainArchives-android-debug` is only for diagnosing problems.

Without a permanent key, each GitHub run signs with a temporary key, so Android may
refuse to update over an older build; uninstall first. To keep one key, add the secrets
`FOUNTAIN_KEYSTORE_BASE64`, `FOUNTAIN_KEYSTORE_PASSWORD`, `FOUNTAIN_KEY_ALIAS` and
`FOUNTAIN_KEY_PASSWORD` to the repository. Keep a backup of the keystore: losing it means
users must uninstall to update.
