#!/usr/bin/env bash
# Records the README demo on a connected phone and turns it into docs/demo.gif.
#
#   bash scripts/record-demo.sh [device-serial]
#
# Plays .maestro/demo.yaml (read only), which records the phone's screen, then
# crops the status and navigation bars away, so nothing of the phone's own shows,
# and makes a GIF with a palette of its own. Needs adb, maestro and ffmpeg, on the
# PATH or named by ADB, MAESTRO and FFMPEG, and the app installed and signed in
# as a rep.
set -euo pipefail
cd "$(dirname "$0")/.."
# Device paths are not Windows paths, under Git Bash too.
export MSYS_NO_PATHCONV=1

FLOW=.maestro/demo.yaml
OUT=docs/demo.gif
WIDTH=360 # pixels
FPS=12
SPEED=1.25 # the phone takes a moment over each step; the GIF need not
WORK=build/demo # relative: adb and ffmpeg may be Windows programs

adb=${ADB:-adb}
maestro=${MAESTRO:-maestro}
ffmpeg=${FFMPEG:-ffmpeg}
serial=${1:-$("$adb" devices | awk 'NR > 1 && $2 == "device" { print $1; exit }')}
[ -n "$serial" ] || { echo "no phone connected" >&2; exit 1; }
phone() { "$adb" -s "$serial" "$@"; }

# What to crop: the bars' frames as the window manager reports them.
bars=$(phone shell dumpsys window | grep -oE "type=(statusBars|navigationBars) frame=\[[0-9,]+\]\[[0-9,]+\]" | sort -u)
size=$(phone shell wm size | grep -oE "[0-9]+x[0-9]+" | tail -1)
w=${size%x*}
h=${size#*x}
top=$(sed -n 's/.*statusBars frame=\[0,0\]\[[0-9]*,\([0-9]*\)\].*/\1/p' <<< "$bars" | head -1)
bottom=$(sed -n 's/.*navigationBars frame=\[0,\([0-9]*\)\].*/\1/p' <<< "$bars" | head -1)
top=${top:-0}
bottom=${bottom:-$h}

# The flow starts and stops the recording itself (startRecording), once the
# app is on the screen it opens with: nothing before or after it is filmed.
mkdir -p "$WORK" "$(dirname "$OUT")"
rm -rf "$WORK/maestro"
"$maestro" --device "$serial" test --test-output-dir "$WORK/maestro" "$FLOW"
video=$(find "$WORK/maestro" -name demo.mp4 | head -1)
[ -n "$video" ] || { echo "the flow made no recording" >&2; exit 1; }

"$ffmpeg" -y -loglevel error -i "$video" -vf \
  "setpts=PTS/$SPEED,crop=$w:$((bottom - top)):0:$top,fps=$FPS,scale=$WIDTH:-2:flags=lanczos,split[a][b];[a]palettegen=stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=5:diff_mode=rectangle" \
  "$OUT"
echo "$OUT: $(( $(wc -c < "$OUT") / 1024 )) KB"
