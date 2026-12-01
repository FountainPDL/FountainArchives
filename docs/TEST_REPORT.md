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
