# Test report and build log: Phase 0 (2026-11-28)

## Run before the first push (outside Gradle)
- `shared` core packages and common tests compiled with `kotlinc` 2.4.21, JVM 17,
  warnings treated as errors, and run with JUnit 4: **16 tests passed**.

- `setup_push.sh` run against local bare repositories: README-only and empty
  repositories received the project; a second run was refused; a repository with
  other files was left unchanged without confirmation.
- Workflow YAML, version catalog TOML and Android XML parse; shell scripts pass `bash -n`.
- `fetch_apk.sh` was syntax-checked only.

## Not yet verified
- Gradle configuration and dependency resolution
- Compose UI, Android, desktop and iOS compilation
- Android lint, APK and installer packaging
- Running the app on any device
- The GitHub Actions workflow itself

The build environment could not reach Google Maven or Maven Central.
The first GitHub Actions run is the first real build.
