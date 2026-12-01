<p align="center"><img src="docs/branding/logo-transparent.png" width="320" alt="Fountain Archives"></p>

# Fountain Archives

A file manager and archive utility by FountainPDL, built with Kotlin Multiplatform
and Compose Multiplatform.

## Status: Phase 1 (0.2.0)

Works now:

- Home screen with storage use, quick access folders and folders you added.
- Folder browsing with breadcrumbs, list, compact and grid views, sorting and hidden files.
- File and folder details.
- Themes, accent colours, saved settings and a configurable home screen.
- Android storage access: optional file access, or only the folders you pick.

**Not included yet:** opening files, search, file operations and archive tools. This
version does not change your files. See [the roadmap](docs/ROADMAP.md).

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

## Installing the debug APK

The debug app id is `com.fountainpdl.archives.debug`. Each GitHub runner signs with
its own temporary debug key, so Android may refuse to update over an older debug
build. Uninstall the old one first. Stable release signing is planned.
