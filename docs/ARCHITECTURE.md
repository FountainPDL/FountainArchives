# Architecture

## Layout
The brief's logical modules start as packages in `shared`, and become Gradle
modules when their size justifies the extra build cost.

| Package | Role |
|---|---|
| `core.model` | Platform-neutral types |
| `core.storage` | File models, the `StorageGateway` interface, sorting, archive path rules |
| `core.settings` | Settings model and the `SettingsStore` interface |
| `app` | `AppController`: navigation, browsing and settings state as a `StateFlow` |
| `platform` | Storage gateways and settings stores (Android, desktop, shared JVM) |
| `core.operations` | `FileBackend` (single-entry changes), `OperationEngine` (copy, move, delete of whole selections), `OperationQueue`, conflict naming and name rules |
| `ui` | Theme and shared Compose screens |

## Decisions
- File changes: `OperationEngine` is shared and tested on real folders. It never follows links,
  merges folders that share a name, asks before replacing a file, copies to a temporary name
  before replacing, and removes a moved original only after its copy succeeds. Storage-specific
  work lives in `FileBackend` (`PathFileBackend` for paths, `AndroidFileBackend` adds SAF).
- Delete is permanent until a trash exists (Phase 7), and the interface says so.
- State flows down and events flow up. `AppController` is plain shared Kotlin; on
  Android an `AndroidViewModel` owns it so state survives rotation.
- `FileRef` keeps filesystem paths and SAF document URIs as different types.
- No Navigation Compose: three destinations and a folder trail are held in
  `AppController`. Revisit when screens need their own arguments or deep links.
- Settings use SharedPreferences (Android) and a properties file (desktop) behind
  `SettingsStore`, not DataStore. The interface allows a later change.
- No dependency injection library or database until a feature needs one.
- Process death is not restored yet: after Android reclaims the app it starts on Home.
- Android: minSdk 26, compileSdk 37, targetSdk 36.
- Package: `com.fountainpdl.archives`.
- Versions live in `gradle/libs.versions.toml`; Gradle's version is in the workflow.

## Design tokens
Violet primary, magenta secondary, silver text on a near-black violet "night"
background. AMOLED uses true black backgrounds. See `ui/Theme.kt`.

## Native code
The project contains no hand-written Java, C or C++. Compose desktop depends on
Skiko, which bundles native Skia libraries. Compose and AndroidX may also ship
small prebuilt native libraries in the APK.

## Archives (Phase 4)
Common code defines `ArchiveService`/`ArchiveHandle` (streaming `process(wanted, visitor)`),
`ArchiveTree`, `ExtractionPaths` (sanitising and limits) and `ExtractEngine` (plan, then stream
on the IO dispatcher through `FileBackend.openWriter`). Implementations live in `jvmShared`
(`JvmArchiveService`, `libs/Readers.kt`) using commons-compress, zip4j, xz and junrar.
Creation (Phase 5): `ArchiveCreator`/`ArchiveBuilder` in common code, `CreateEngine` (scan, name
conflict, build to a temporary file, copy to the destination through `FileBackend.openWriter`), and
`libs/Writers.kt` for zip4j, commons-compress and xz. Editing: `ArchiveEditor` with `libs/ZipEditor.kt`
(zip4j rewrites the zip and swaps it in). `JvmArchiveService` implements all three interfaces.
These are Java libraries, so iOS has no archive support yet (`archives = null`).
