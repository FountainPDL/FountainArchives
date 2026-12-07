# Roadmap

| Phase | Scope | Status |
|---|---|---|
| 0 | Project foundation and CI | Done; CI passing |
| 1 | Navigation, dashboard, saved settings, storage access onboarding, browser shell | Done; CI passing, device testing needed |
| 2 | File browsing (thumbnails, filters), categories, recent, favourites, search | Done; CI and emulator launch test passing, device testing needed |
| 3 | File operations and operation queue (opening files already done) | Done; CI passing, device testing needed |
| 4 | Archive browsing and extraction | Done; CI and emulator archive test passing, device testing needed |
| 5 | Archive creation and management | Not started |
| 6 | Built-in viewers for all file types (no external apps needed), checksums, batch rename | Not started |
| 7 | Storage analysis and trash | Not started |
| 8 | APK and app management | Not started |
| 9 | Optional network storage | Not started |
| 10 | Polish, security review, release workflow and signing | Not started |

## Standing goal: open everything inside the app

Fountain Archives should open every common file type itself, without handing off to another
app. Today it opens images and uses the system for the rest. Planned built-in viewers, added
from Phase 6 onward (earlier where cheap), in rough priority order:

- Text, code, logs, JSON/XML/CSV, Markdown (with syntax highlighting, large-file safe)
- Images (zoom, pan, swipe, EXIF), including SVG, WebP, GIF, HEIC where the platform decodes it
- Audio and video playback with a built-in player
- PDF, and Office documents (docx, xlsx, pptx, odt) as read-only views
- eBooks (epub), fonts, hex view for unknown binaries (the fallback, so nothing is unopenable)
- Archives (done in Phase 4) and APK details (Phase 8)

Opening with another app stays available as an optional "Open with" action only.
Each viewer will be listed as verified or unverified in the test report.

The full brief is in [MASTER_PROMPT.txt](MASTER_PROMPT.txt).
