#!/usr/bin/env bash
# First-time setup from Termux: unpack the project ZIP and push it to GitHub.
# Usage: bash setup_push.sh [path/to/FountainArchives.zip]
# It never force-pushes and never writes into a non-empty project folder.
set -euo pipefail

ZIP="${1:-$HOME/storage/downloads/FountainArchives.zip}"
REPO_URL="${REPO_URL:-https://github.com/FountainPDL/FountainArchives.git}"
PROJECTS="${PROJECTS:-$HOME/projects}"
TARGET="$PROJECTS/FountainArchives"

say() { printf '\n==> %s\n' "$*"; }
die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }

for tool in git unzip; do
    command -v "$tool" >/dev/null 2>&1 || die "$tool is missing. Run: pkg install git unzip"
done
[ -f "$ZIP" ] || die "ZIP not found: $ZIP (run termux-setup-storage, or pass the ZIP path)"
git config --get user.name >/dev/null || die 'Set your name: git config --global user.name "FountainPDL"'
git config --get user.email >/dev/null || die 'Set your email: git config --global user.email "you@example.com"'
if [ -d "$TARGET" ] && [ -n "$(ls -A "$TARGET")" ]; then
    die "$TARGET already exists and is not empty. Rename or move it first."
fi

mkdir -p "$PROJECTS"
STAGE="$(mktemp -d "$PROJECTS/.fa-stage.XXXXXX")"
trap 'rm -rf -- "$STAGE"' EXIT

say "Unpacking"
unzip -q "$ZIP" -d "$STAGE"
[ -f "$STAGE/FountainArchives/settings.gradle.kts" ] || die "This is not the Fountain Archives project ZIP"

say "Cloning $REPO_URL"
git clone "$REPO_URL" "$TARGET" || die "Clone failed. Check that the repository exists and that you are signed in (gh auth login, then gh auth setup-git)."

EXTRA="$(find "$TARGET" -mindepth 1 -maxdepth 1 ! -name .git ! -name README.md ! -name .gitignore)"
if [ -n "$EXTRA" ]; then
    printf 'The repository already contains other files:\n%s\n' "$EXTRA"
    read -r -p 'Add the project on top, replacing files with the same name? Type yes: ' answer
    [ "$answer" = "yes" ] || die "Stopped. Nothing was pushed."
fi

say "Copying project files"
cp -R "$STAGE/FountainArchives/." "$TARGET/"

cd "$TARGET"
git symbolic-ref HEAD >/dev/null || die "The repository is in a detached state"
git rev-parse --verify -q HEAD >/dev/null || git symbolic-ref HEAD refs/heads/main
git add -A
if git diff --cached --quiet; then
    say "Nothing new to commit"
else
    git commit -q -m "Phase 0: Kotlin Multiplatform project foundation"
fi

say "Pushing"
git push -u origin HEAD

say "Done. Project folder: $TARGET"
echo "Watch the build:  gh run watch"
echo "Or open:          ${REPO_URL%.git}/actions"
