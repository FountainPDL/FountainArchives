# Architecture

## Layout
The brief's logical modules start as packages in `shared`, and become Gradle
modules when their size justifies the extra build cost.

| Package | Role |
|---|---|
| `core.model` | Platform-neutral types |
| `core.storage` | Storage rules and (from Phase 2) storage interfaces |
| `core.operations` | Conflict naming and (from Phase 3) the operation engine |
| `ui` | Theme and shared Compose screens |

## Decisions
- State flows down and events flow up. ViewModels arrive with real screen state in Phase 1.
- File references will distinguish filesystem paths from SAF document URIs (Phase 2).
- No dependency injection library, database or navigation library until a feature needs one.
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

## Archive libraries (decide in Phase 4)
Candidates must be evaluated for licence, maintenance, Android support and format
coverage before any format is advertised. `FileCategory.ARCHIVE` only labels names.
Most mature options are Java libraries, which cannot be used from iOS shared code.
