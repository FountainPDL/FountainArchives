#!/usr/bin/env bash
# Launch test for CI (runs inside an Android emulator). Installs the APK, opens the main
# screens and fails if the app crashes or a screen is missing.
# Usage: scripts/ci_smoke_test.sh <folder containing the APK>
set -euo pipefail
APK_DIR="${1:?folder with the APK}"
PKG=com.fountainpdl.archives
OUT=smoke-out
mkdir -p "$OUT"
APK="$(ls "$APK_DIR"/*.apk | head -n 1)"
echo "Installing $APK"
adb install -r "$APK"
adb shell appops set "$PKG" MANAGE_EXTERNAL_STORAGE allow || true
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true

# Sample files so Browse and Search have something to show.
printf 'hello\n' > "$OUT/notes-sample.txt"
python3 - "$OUT" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1] + "/sample.zip", "w") as z:
    z.writestr("inside.txt", "inside the archive\n")
    z.writestr("folder/deep.txt", "deep\n")
    z.writestr("../escape.txt", "must never be written\n")
PY
adb shell mkdir -p /sdcard/Download/FountainSmoke
adb push "$OUT/sample.zip" /sdcard/Download/FountainSmoke/sample.zip >/dev/null
adb shell mkdir -p /sdcard/Download/FountainSmoke
adb push "$OUT/notes-sample.txt" /sdcard/Download/FountainSmoke/notes-sample.txt >/dev/null

adb logcat -c
adb shell am start -W -n "$PKG/.MainActivity" >/dev/null
sleep 5

dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/$1.xml" >/dev/null 2>&1 || true; }

# Prints "x y" for the centre of the first node whose text or description equals $2 in file $1.
find_node() {
    python3 - "$1" "$2" <<'PY'
import re, sys
import xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(1)
found = []
for n in root.iter("node"):
    if sys.argv[2] in (n.get("text"), n.get("content-desc")):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
        if m:
            a, b, c, d = map(int, m.groups())
            found.append(((a + c) // 2, (b + d) // 2))
if not found:
    sys.exit(1)
# With several matches the last one is the topmost, such as a dialog button over a toolbar icon.
print(*found[-1])
PY
}

has_text() { grep -q "$2" "$OUT/$1.xml" 2>/dev/null; }

crashed() {
    if adb logcat -d | grep -q "FATAL EXCEPTION"; then
        echo "App crashed:"; adb logcat -d | grep -A 25 "FATAL EXCEPTION" | head -n 60
        adb logcat -d > "$OUT/logcat.txt"; exit 1
    fi
    adb shell pidof "$PKG" >/dev/null || { echo "App process is gone"; adb logcat -d > "$OUT/logcat.txt"; exit 1; }
}

tap_label() { # name, label
    dump "$1"
    local xy
    xy="$(find_node "$OUT/$1.xml" "$2")" || { echo "Could not find '$2' on screen"; adb logcat -d > "$OUT/logcat.txt"; adb exec-out screencap -p > "$OUT/$1.png"; exit 1; }
    adb shell input tap $xy
    sleep 2
    crashed
    echo "Opened: $2"
}

dump home
crashed
has_text home "Fountain" || { echo "Home screen did not show"; adb exec-out screencap -p > "$OUT/home.png"; exit 1; }
echo "Home shown"
adb exec-out screencap -p > "$OUT/home.png"

tap_label before-browse "Browse"
dump browse; adb exec-out screencap -p > "$OUT/browse.png"
# Scroll the listing a few times to exercise the lazy list.
for _ in 1 2 3; do adb shell input swipe 540 1600 540 600 200; sleep 1; done
crashed

# Real file operation: select a file and delete it through the screens.
tap_label open-internal "Internal storage"
tap_label open-download "Download"
tap_label open-smoke "FountainSmoke"

# Archives: open a zip, see inside it, extract it, and check the path-traversal entry was refused.
tap_label open-zip "sample.zip"
sleep 2
dump zip
has_text zip "inside.txt" || { echo "Archive contents not shown"; adb exec-out screencap -p > "$OUT/zip.png"; exit 1; }
echo "Archive opened and listed"
tap_label zip-menu "More actions"
tap_label zip-extract "Extract here"
sleep 4
adb shell cat /sdcard/Download/FountainSmoke/sample/inside.txt | grep -q "inside the archive" || { echo "Extraction did not produce the file"; adb exec-out screencap -p > "$OUT/extract.png"; exit 1; }
if adb shell ls /sdcard/Download/FountainSmoke/escape.txt /sdcard/Download/escape.txt >/dev/null 2>&1; then echo "Path traversal entry was written!"; exit 1; fi
echo "Archive extracted safely"
adb shell input keyevent KEYCODE_BACK
sleep 2
crashed
dump files

# Built-in viewer: a text file opens inside the app, with its content visible.
tap_label open-txt "notes-sample.txt"
sleep 2
dump txt
has_text txt "hello" || { echo "Text viewer did not show the file"; adb exec-out screencap -p > "$OUT/viewer.png"; exit 1; }
has_text txt "Plain text" || { echo "Language label missing"; exit 1; }
echo "Text file opened in the built-in viewer"
adb shell input keyevent KEYCODE_BACK
sleep 2
crashed
xy="$(find_node "$OUT/files.xml" "notes-sample.txt")" || { echo "Sample file not listed"; adb exec-out screencap -p > "$OUT/files.png"; exit 1; }
set -- $xy
adb shell input swipe "$1" "$2" "$1" "$2" 900   # long press selects
sleep 2
dump selected
has_text selected "1 selected" || { echo "Long press did not select"; adb exec-out screencap -p > "$OUT/selected.png"; exit 1; }
tap_label press-delete "Delete"
tap_label confirm-delete "Delete"
sleep 3
if adb shell ls /sdcard/Download/FountainSmoke/notes-sample.txt >/dev/null 2>&1; then
    echo "File was not deleted"; adb exec-out screencap -p > "$OUT/after-delete.png"; exit 1
fi
echo "File operation worked: file deleted"
crashed

tap_label before-search "Search"
dump search; adb exec-out screencap -p > "$OUT/search.png"

tap_label before-settings "Settings"
dump settings; adb exec-out screencap -p > "$OUT/settings.png"
has_text settings "thumbnails" || echo "Note: thumbnails setting not visible without scrolling"

tap_label before-home "Home"
adb shell input keyevent KEYCODE_BACK
sleep 1
crashed
adb logcat -d > "$OUT/logcat.txt"
echo "Smoke test passed"
