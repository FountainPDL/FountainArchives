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

## Expected gaps
- Android: other apps' private folders are inaccessible. Many locations need SAF.
- iOS: sandboxed; only app files and user-picked documents. No APK or installed-app features.
- Desktop: no APK installation or installed-Android-app browsing.
