#!/bin/bash
# Plays the town on a desktop with real touches and checks what happens.
#   GODOT=/path/to/Godot_v4.8 ./run.sh [screenshot-folder]
# On a headless Linux machine it runs under xvfb-run.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
out="${1:-$(mktemp -d)}"
mkdir -p "$out"
# A copy, so the desktop run leaves no .godot folder inside the APK's assets.
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
cp -r "$here/../src/main/godot/." "$work/"
cmd=("${GODOT:-godot}" --path "$work" --resolution 540x1170 --fixed-fps 30 -- "--tour=$here/touch_test.gd" "--out=$out")
if [ -z "${DISPLAY:-}" ] && command -v xvfb-run >/dev/null; then
  cmd=(xvfb-run -a -s "-screen 0 540x1170x24" "${cmd[@]}")
fi
"${cmd[@]}"
echo "screenshots: $out"
