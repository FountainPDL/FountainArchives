# Test report and build log

## Phase 1 (0.2.0), 2026-12-01
Evidence: GitHub Actions run 46600744672 on branch `phase-1`.

- 35 shared and JVM tests passed (storage rules, sorting, settings, navigation state,
  real directory listing in a temporary folder, desktop settings file).
- 1 desktop screen test passed: opens a location, shows details, enters and leaves a
  folder, switches to grid view and selects AMOLED. It uses in-memory storage.
- Android debug APK built. Lint: 0 errors, 4 warnings (below).
- Linux, Windows and macOS installers packaged. Shared code compiled for the iOS simulator.

### Lint warnings kept for now
| Warning | Note |
|---|---|
| `OldTargetApi` | targetSdk is 36; raising it needs behaviour testing |
| `DataExtractionRules` | Backup rules for Android 12+ are not declared yet |
| `MonochromeLauncherIcon` | No themed-icon artwork yet |
| `UseKtx` | Style suggestion; avoids adding a dependency |

### Not verified
- Behaviour on Android devices: permissions, the folder picker, SD cards, USB storage,
  document providers, rotation, back navigation and layout.
- No Android instrumentation tests.
- Running any desktop installer. iOS has not been run.
- Speed in very large folders. Sorting currently runs on the interface thread.

## Phase 0 (0.1.0), 2026-11-28
The first push (run 46157678193) built the APK and the Linux and Windows installers.
A manual run (46158203167) also packaged macOS and compiled shared code for iOS.

## Phase 2 (0.3.0), 2026-12-02
Run 46912734701 on branch `phase-2`:
- 51 shared and JVM tests passed locally; desktop screen tests (including favourites,
  search and categories) and shared tests passed in CI.
- Optimised release APK built (R8, resources shrunk). Lint: 0 errors, 5 warnings
  (the four above plus a second `UseKtx`).
- Emulator launch test (Android 14, x86_64): installed the release APK, opened Home,
  Browse (scrolled), Search, Settings, and went back, with no crash in logcat.
- Linux and Windows installers packaged.

### Not verified
- Smoothness on a real phone. Nothing here measures frame rate; please judge it yourself.
- Thumbnails, file opening and SAF folders on real devices. Real storage on SD cards and USB.
- Search and size scans on very large folder trees (limits: 50,000 folders, 3,000 results).
- Video previews on desktop (not provided). iOS has no thumbnails or file opening.
- Installing APKs is not supported yet.

## Phase 3 (0.4.0), 2026-12-03
Run 47002102273 on branch `phase-3`:
- 76 shared and JVM tests passed locally, and in CI. They include 17 engine tests on real
  folders (copy, move, replace, keep both, skip, apply to all, merge, copy onto itself,
  folder into itself, links, cancel) and 8 controller tests (selection, clipboard, queue,
  rename, create, name rules).
- Desktop screen test: long-press selects, Delete asks first, and only confirming deletes.
- Emulator (Android 14): the release APK selected a real file in Download and deleted it
  through the screens; the file was gone afterwards and nothing crashed.
- Lint: 0 errors. Windows and macOS installers packaged.

### Not verified
- Copy, move and replace on a real phone, including large files and low storage.
- Folders added with the picker (SAF): create, rename, delete, move and cross-storage copy are
  written but have not been run on a device. Folders added earlier are read-only until re-added.
- Cancelling a large copy (the engine test cancels at a conflict prompt only).
- Share on Android. Sharing is not available on desktop or iOS.
- Android Download-folder access without all-files access is refused by design.

## Phase 4 (0.5.0), 2026-12-06
Run 47698581023 on branch `phase-4`: all jobs passed.
- Shared/JVM tests: extraction engine (traversal, links, conflicts, bombs, selection, duplicates,
  failed entries, integrity test) and library tests on real archives (zip, zip-slip, AES zip
  with right/wrong password, damaged zip, 7z, tar.gz with symlink, gzip, mislabelled, garbage).
- Desktop screen test: open a zip, extract it, traversal entry not written.
- Emulator (Android 14): release APK opened a zip from Download, listed it, extracted it, and
  the `../` entry was not written.
- Lint, Windows/Linux/macOS installers, iOS compile check passed.

### Not verified
- RAR reading (no test file), encrypted 7z, multi-GB archives.
- Archives in picker (SAF) folders, previews and nested archives on a real device.
- Memory and speed with very large archives; tar listing decompresses the whole file.
