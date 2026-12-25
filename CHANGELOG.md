# Changelog

## 0.15.0

- Settings: a search box at the top, groups that fold away, and a new "Open files inside the app" switch
  (turn it off to send files to other apps instead of the built-in viewers).

## 0.14.1

- Pulling a folder down only refreshes it. The storage panel opens from the folder name.

## 0.14.0

- Tabs are tucked away: a small arrow in the header shows or hides the tab strip.
- The storage panel opens when you tap the folder name (or pull the list down) instead of always showing.
- Each row has a ⋮ menu: Open, Select, Details, Rename, Copy, Cut, Delete, Compress, Share.
- APK files can be installed from the app. The first time, Android asks you to allow installs from Fountain Archives.

## 0.13.2

- Pulling a folder down now does both: it reloads the folder and opens the list of every storage with its free
  space. Tap the bar, or pull again, to close or reopen it.

## 0.13.1

- Pull down to refresh now keeps its spinner on screen for a moment, so a fast reload no longer looks like nothing happened.
- Tap the storage bar to open a list of every storage with its free space, and jump to any of them.

## 0.13.0 (Phase 6c, part 3)

- A slim bar under the path shows how much space is free on the storage you are browsing.
- Pull down on a folder, or on the Browse screen, to refresh it.
- Android: an "Add Termux files" button (shown when Termux is installed) opens the folder picker at Termux's home.

## 0.12.0 (Phase 6c, part 2)

- Split screen: tap "Split" in the tab strip to see two folders at once. They sit side by side on wide screens and
  one above the other on narrow ones. Tap a pane to work in it (it gets a coloured border). Select files and use
  "Copy to other pane" or "Move to other pane" in the menu. "Unsplit" goes back to one folder.

## 0.11.0 (Phase 6c, part 1)

- Browsing tabs: a tab strip above the folder lists your open tabs. "+ Tab" opens another tab at the current
  folder, tap a tab to switch, "×" closes it. Up to 8 tabs, each remembers its own folder.

## 0.10.0 (Phase 6b, part 3)

- Excel (.xlsx), OpenDocument spreadsheets (.ods), PowerPoint (.pptx) and OpenDocument presentations (.odp) open
  inside the app as text: sheets as tab-separated rows, slides as their text. Reading only for now.
- Fonts (.ttf, .otf) open in a preview with sample text (Android).

## 0.9.0 (Phase 6b, part 2)

- Word (.docx) and OpenDocument (.odt) documents open inside the app as text, one paragraph per line, and can be
  edited and saved. Only paragraphs you change are rewritten; pictures, tables and styles are kept.
- epub books open as plain text in reading order (read-only).

## 0.8.0 (Phase 6b, part 1)

- PDF files open inside the app, page by page (Android's own renderer).
- Audio and video play inside the app with the usual seek bar and play/pause controls. Formats the phone
  cannot decode show a message, and "Open with another app" stays in the menu.
- Find and replace in the editor: next/previous, match case, replace one or all, match count.

## 0.7.0 (Phase 6)

- Files now open inside the app: text and code (editable, saved safely), anything binary as hex, and pictures
  with pinch zoom, double-tap and swipe between pictures in the folder.
- The programming language is detected from the file name, a `#!` line, or the content (60+ languages) and
  used for colouring. It can be changed from the viewer.
- Files over 512 KB open read-only, and over 4 MB only the start is shown, so the app never freezes.
- Checksums: MD5, SHA-1, SHA-256, SHA-512 and CRC-32 for any file, with a box to paste and compare.
- Batch rename: template with a counter, find and replace, prefix and suffix, letter case, live preview,
  clash detection, and safe swaps.
- Every build of the main branch is published as a GitHub release with the APK attached.
- Still opening in another app until Phase 6b: video, audio, PDF, Office documents, epub, APK.

## 0.6.2

- App icons now also appear in Android/media, and no longer depend on the "Show thumbnails" setting.
- Permanent signing key support is ready: `scripts/set_signing_secrets.sh` stores a key in GitHub Secrets so
  every future build installs over the last one ("package conflicts with an existing package" goes away).

## 0.6.1

- Folders named after an installed app (for example in Android/data and Android/obb) show that app's icon. Needs "Show thumbnails" on.

## 0.6.0 (unreleased): Phase 5

- Compress: select items, More actions, Compress. Formats: zip, 7z, tar, tar.gz, tar.bz2, tar.xz,
  gz, bz2, xz. Levels: store, fast, normal, maximum (capped so phones do not run out of memory).
- Zip and 7z can be encrypted with AES-256. The password is held in memory only.
- The archive is built first and only then written to its name; Cancel or a failure leaves nothing
  behind, and replacing an existing archive swaps it in only when the new one is complete.
- Links are not stored; unreadable items are listed as problems instead of stopping the job.
- Zip editing: add copied files, remove entries and rename entries inside an open zip.
- 7z archives with encrypted contents now ask for the password when opened.

## 0.5.0 (unreleased): Phase 4

- Browse archives like folders: zip, 7z, tar, tar.gz/.bz2/.xz, gz, bz2, xz, RAR (RAR4 and older).
- Extract all or selected items, here or to a folder you pick; progress, cancel and a problem list.
- Safe extraction: path traversal refused, links and special files skipped, size, entry-count and
  compression-ratio limits (with a warning you can override), temp names while replacing.
- Encrypted zip and 7z ask for a password; it is never stored and is wiped when the archive closes.
- Integrity test, previews and nested archives (extracted to a cache that is cleared on close).
- Android: archives from picker folders are copied to app cache before reading.
- Release builds keep the archive libraries through R8.

## 0.4.0 (unreleased): Phase 3

- Select items (long-press), then copy, cut, paste, delete, rename, share (Android), and
  create folders and files from the folder menu.
- Copy and move work on whole folders, merge folders with the same name, and ask what to do
  when a file already exists: replace, keep both, skip or cancel, with "do this for all".
- Replacing copies to a temporary name first, so a failure cannot destroy the old file.
  Moves delete the original only after the copy succeeded.
- Links are never followed: they are skipped when copying or moving, and only the link is
  removed when deleting. A folder cannot be copied into itself.
- Operations run in a queue with progress, a Cancel button and a list of problems afterwards.
- Delete asks for confirmation and says it is permanent (there is no trash yet).
- Android: folders added with the picker now keep read and write access. Folders added in
  earlier versions are read-only: remove them and add them again to change files there.
- New tests: 25 on real folders for the engine and controller, a desktop screen test for
  select and delete, and an emulator test that deletes a file through the screens.

## 0.3.0 (unreleased): Phase 2

- Smoothness: the APK to install is now an optimised release build (R8, not debuggable)
  instead of the debug build; screens use fade and slide transitions; folder sorting runs
  off the interface thread; revisited folders appear instantly from a small cache; list
  rows reuse a single date formatter; lazy lists use stable keys and animate changes.
- Icons: the artwork with background is the launcher icon, desktop window and installer
  icon. The transparent logo is used inside the app (Home, About) and on the Android 12+
  splash screen.
- Home categories (Images, Videos, Audio, Documents, Archives, Apps) with a cancellable
  scan, Favourites and Recently opened sections.
- Search: name search with type, size and age filters, this-folder or everywhere scope,
  progress with Stop, saved search history.
- Folder tools: filter by type, "Calculate size" for a folder, "Show in folder" from results.
- Thumbnails for images, plus video frames on Android (Settings can turn them off).
- Opening files with another app (pulled forward from Phase 3). Package files are not
  opened, and the desktop app never launches executables or scripts.
- Android release signing can use a permanent key from GitHub Secrets; without it CI
  signs with a temporary key.
- CI: emulator launch test of the release APK.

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
