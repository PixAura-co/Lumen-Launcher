#!/usr/bin/env bash
# Wipes PixAura-co/Lumen-Launcher and pushes this project to main.
# Run from the folder that contains this script (the project root). Needs git and push access.
set -euo pipefail
SRC="$(cd "$(dirname "$0")" && pwd)"
WORK="$(mktemp -d)"
git clone https://github.com/PixAura-co/Lumen-Launcher.git "$WORK/repo"
cd "$WORK/repo"
git rm -rq . 2>/dev/null || true
cp -a "$SRC"/. .
rm -f push-to-github.sh
git add -A
git commit -m "Lumen Launcher: full Android 4.4 KitKat project"
git push origin HEAD:main
echo "Pushed. Watch the Actions tab for the APK build."
