#!/usr/bin/env bash
# Stores the permanent signing key in this repository's GitHub Secrets so every build is signed
# with the same key (which lets new builds install over old ones).
# Usage: bash scripts/set_signing_secrets.sh /path/to/fountain-signing.txt
set -euo pipefail
FILE="${1:-}"
[ -f "$FILE" ] || { echo "Give the path of fountain-signing.txt, for example: bash scripts/set_signing_secrets.sh ~/storage/downloads/fountain-signing.txt"; exit 1; }
command -v gh >/dev/null || { echo "Install the GitHub CLI first: pkg install gh"; exit 1; }
get() { grep "^$1=" "$FILE" | head -1 | cut -d= -f2-; }
REPO="${2:-FountainPDL/FountainArchives}"
gh auth status >/dev/null 2>&1 || { echo "gh is not logged in. Run: gh auth login"; exit 1; }
get KEYSTORE_BASE64   | gh secret set FOUNTAIN_KEYSTORE_BASE64   -R "$REPO"
get KEYSTORE_PASSWORD | gh secret set FOUNTAIN_KEYSTORE_PASSWORD -R "$REPO"
get KEY_PASSWORD      | gh secret set FOUNTAIN_KEY_PASSWORD      -R "$REPO"
get KEY_ALIAS         | gh secret set FOUNTAIN_KEY_ALIAS         -R "$REPO"
for name in KEYSTORE_BASE64 KEYSTORE_PASSWORD KEY_PASSWORD KEY_ALIAS; do
  [ -n "$(get $name)" ] || { echo "ERROR: $name is missing or empty in $FILE"; exit 1; }
done
echo "Secrets now in $REPO:"
gh secret list -R "$REPO" || { echo "ERROR: could not list secrets (does your gh login have the repo scope?)"; exit 1; }
echo "Done. Secrets stored in $REPO."
echo "Keep fountain-signing.txt somewhere safe (it is the only copy of your key), then remove it from Downloads."
