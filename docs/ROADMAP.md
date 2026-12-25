# Roadmap

| Phase | Scope | Status |
|---|---|---|
| 0 | Project foundation and CI | Done; CI passing |
| 1 | Navigation, dashboard, saved settings, storage access onboarding, browser shell | Done; CI passing, device testing needed |
| 2 | File browsing (thumbnails, filters), categories, recent, favourites, search | Done; CI and emulator launch test passing, device testing needed |
| 3 | File operations and operation queue (opening files already done) | Done; CI passing, device testing needed |
| 4 | Archive browsing and extraction | Done; CI and emulator archive test passing, device testing needed |
| 5 | Archive creation and management | Done (zip editing only; split volumes, 7z/tar editing and conversion still to do); CI passing, device testing needed |
| 6 | Built-in text and code editor (language detection, highlighting), hex viewer, image viewer, checksums, batch rename | Done; CI and emulator tests passing, device testing needed |
| 6b | Built-in viewers still to build: audio and video player, PDF, editable Office documents (docx, xlsx, pptx, odt), epub, fonts, SVG, animated GIF, EXIF, find and replace in text | Part 1 done: PDF, audio/video (Android), find and replace. Part 2 done: docx and odt editing, epub reading. Part 3 done: reading xlsx, ods, pptx and odp, font preview. Still to do: editing spreadsheets and slides, SVG, animated GIF, EXIF, desktop and iOS players |
| 6c | Browsing workspace: tabs; dual pane (two folders side by side, copy/move between them); split windows on tablets and desktop; drag and drop between panes, into folders, and out to other apps; pull down to refresh and a storage summary strip; app storage shortcuts (Termux home, other apps that expose files) through the folder picker; settings overhaul (grouped, searchable, per-folder view and sort, theme, default open actions) | Parts 1-3 done: tabs, split screen, storage strip, pull to refresh, Termux shortcut. Settings search, folding groups and open-in-app switch done. Still to do: drag and drop, refreshing the other pane after a copy, per-folder view and sort, settings overhaul |
| 7 | Storage analysis and trash | Not started |
| 8 | APK and app management | Not started |
| 9 | Optional network storage | Not started |
| 10 | Polish, security review, release workflow and signing | Not started |

## Standing goal: open everything inside the app

Fountain Archives should open every common file type itself, without handing off to another
app. Today it opens images and uses the system for the rest. Planned built-in viewers, added
from Phase 6 onward (earlier where cheap), in rough priority order:

- Text, code, logs, JSON/XML/CSV, Markdown: editable, large-file safe, with the programming
  language detected automatically (from extension, shebang and content) for highlighting
- Images (zoom, pan, swipe, EXIF), including SVG, WebP, GIF, HEIC where the platform decodes it
- Audio and video playback with a built-in player
- PDF and Office documents (docx, xlsx, pptx, odt) that can be viewed and edited and saved back, not read-only
- eBooks (epub), fonts, hex view for unknown binaries (the fallback, so nothing is unopenable)
- Archives (done in Phase 4) and APK details (Phase 8)

## Standing goal: feature parity with ZArchiver, Files and Windows Explorer

Every feature of ZArchiver, Google Files and Windows Explorer should exist on every platform,
including features that are desktop-only today (tabs and dual-pane, drag and drop, context menus,
keyboard shortcuts, properties dialog, details/tiles views, quick access, folder compare, and so
on). Where a platform cannot do something natively, it will be implemented in the app. Gaps and
the platform limits that cause them will be listed honestly in the test report rather than
hidden. A feature checklist per app will be added to docs/PLATFORMS.md and ticked off by phase.

Opening with another app stays available as an optional "Open with" action only.
Each viewer will be listed as verified or unverified in the test report.

The full brief is in [MASTER_PROMPT.txt](MASTER_PROMPT.txt).
