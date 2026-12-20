#!/usr/bin/env bash
# Downloads the APK from the newest successful build into Android's Download folder.
# Needs: pkg install gh ; gh auth login ; termux-setup-storage
set -euo pipefail
command -v gh >/dev/null 2>&1 || { echo "Install GitHub CLI: pkg install gh" >&2; exit 1; }
cd "$(dirname "$0")/.."
[ -d "$HOME/storage/downloads" ] || { echo "Run termux-setup-storage first" >&2; exit 1; }
# Newest release first: it is what every build of main publishes.
TAG="$(gh release list --limit 1 --json tagName --jq '.[0].tagName // empty' 2>/dev/null || true)"
if [ -n "$TAG" ]; then
    OUT="$HOME/storage/downloads/FountainArchives-$TAG"
    [ -e "$OUT" ] && { echo "Already downloaded: $OUT"; exit 0; }
    gh release download "$TAG" --pattern '*.apk' --dir "$OUT"
    echo "APK saved in Download/FountainArchives-$TAG"
    exit 0
fi
RUN_ID="$(gh run list --workflow build.yml --branch main --json databaseId,conclusion \
    --jq '[.[] | select(.conclusion=="success")][0].databaseId // empty')"
# A desktop job can fail while the APK is fine, so fall back to the newest completed run.
if [ -z "$RUN_ID" ]; then
    RUN_ID="$(gh run list --workflow build.yml --branch main --status completed --limit 1 \
        --json databaseId --jq '.[0].databaseId // empty')"
fi
[ -n "$RUN_ID" ] || { echo "No finished build found" >&2; exit 1; }
OUT="$HOME/storage/downloads/FountainArchives-build-$RUN_ID"
[ -e "$OUT" ] && { echo "Already downloaded: $OUT"; exit 0; }
gh run download "$RUN_ID" -n FountainArchives-android -D "$OUT"
echo "APK saved in Download/FountainArchives-build-$RUN_ID"
