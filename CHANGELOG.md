# Changelog

## 0.2.0 (unreleased): Phase 1

- Home, Browse and Settings, with a bottom bar on phones and a side rail on wide windows.
- Home screen showing storage use, quick access and added folders; sections can be
  hidden or reordered.
- Folder browsing with breadcrumbs, back navigation, list, compact and grid views,
  sorting, folders first, hidden files, extension display and item details.
- Android: optional all-files access (storage permission on Android 8 to 10) and
  read-only access to folders chosen with the system picker.
- Saved settings, five accent colours and the app's own icon set.
- Tests for sorting, settings, navigation state, directory listing and the main screens.

## 0.1.0 (unreleased): Phase 0

- Kotlin Multiplatform project with `shared`, `androidApp` and `desktopApp` modules.
- Light, dark, AMOLED and system themes (choice not yet saved after closing the app).
- Launcher, desktop and in-app artwork from the FountainPDL logos.
- Shared logic with unit tests: archive entry path validation, "keep both" naming,
  file category detection and byte size formatting. Not yet used by any app feature.
- GitHub Actions build and Termux scripts.
