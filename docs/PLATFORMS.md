# Platform status

| Target | Configured | Packaged by CI | Notes |
|---|---|---|---|
| Android 8.0+ | Yes | Debug APK | Optional storage access, or SAF folders only |
| Linux | Yes | `.deb` | Built on the runner's architecture |
| Windows | Yes | `.msi` | Unsigned, so SmartScreen may warn |
| macOS | Yes | `.dmg` on tags/manual runs | Unsigned and not notarised; runner architecture only |
| iOS | Optional (`-Pfountain.ios=true`) | No | Compile check only; no Xcode host project, signing, storage access or saved settings |

## Android storage access
- **Allow file access:** all-files access on Android 11+, or the read storage
  permission on Android 8 to 10. Needed to browse shared and removable storage by path.
  Publishing on Google Play requires a permissions declaration for all-files access.
- **Add a folder:** the system picker; only read access is kept. Works without permissions.
- Without either, only the app's own folder can be browsed. Storage size is still shown.

## Feature parity checklist (ZArchiver, Files, Windows Explorer)
The goal is every feature on every platform. Ticked means built and passing CI.

- [x] Browse, sort, filter, search, favourites, recent, thumbnails, grid and list views
- [x] Copy, cut, paste, delete, rename, new folder, properties, share, conflict handling, progress and cancel
- [x] Open, browse, test and extract zip, 7z, tar family, gz, bz2, xz, rar (RAR4 and older), passwords
- [x] Create zip (AES), 7z (AES), tar family, single-file formats; edit zip contents in place
- [x] Text and code viewer and editor, language detection, hex viewer, image viewer with zoom and swipe
- [x] Checksums (MD5, SHA-1, SHA-256, SHA-512, CRC-32) with compare; batch rename with preview
- [x] App icons on app-named folders in Android/data, obb and media
- [ ] Audio and video player, PDF and Office viewing and editing, epub, fonts (Phase 6b)
- [ ] Tabs, dual pane, drag and drop, keyboard shortcuts, context menus on desktop and tablets (Phase 6c)
- [ ] ZArchiver: two tabs/panes, pull down for the storage view. Files: split windows, app storage such as Termux. Explorer: dragging files, richer settings (Phase 6c)
- [ ] Details and tiles views, quick access pins, folder compare, duplicate finder, empty-folder cleaner
- [ ] Trash, storage analysis, large file finder (Phase 7)
- [ ] APK install, app list, backup, uninstall (Phase 8, Android only)
- [ ] Network storage: FTP, SFTP, SMB, WebDAV, cloud drives (Phase 9)
- [ ] Split and multi-volume archives, editing 7z and tar, converting between formats
- [ ] Root mode for Android/data and Android/obb on rooted phones (not possible without root)

## Expected gaps
- Android: other apps' private folders are inaccessible. Many locations need SAF.
- iOS: sandboxed; only app files and user-picked documents. No APK or installed-app features.
- Desktop: no APK installation or installed-Android-app browsing.
