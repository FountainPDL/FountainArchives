# Platform status

| Target | Configured | Packaged by CI | Notes |
|---|---|---|---|
| Android 8.0+ | Yes | Debug APK | No storage permission requested yet |
| Linux | Yes | `.deb` | Built on the runner's architecture |
| Windows | Yes | `.msi` | Unsigned, so SmartScreen may warn |
| macOS | Yes | `.dmg` on tags/manual runs | Unsigned and not notarised; runner architecture only |
| iOS | Optional (`-Pfountain.ios=true`) | No | Compile check only; no Xcode host project or signing |

## Expected gaps
- Android: other apps' private folders are inaccessible. Many locations need SAF.
- iOS: sandboxed; only app files and user-picked documents. No APK or installed-app features.
- Desktop: no APK installation or installed-Android-app browsing.
