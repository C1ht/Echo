#!/usr/bin/env bash
# Makes the QuickTime chapter-track-only fixtures for ChaptersTest. ffmpeg always writes both a
# Nero chpl box and a chapter text track into .m4a files, so this renames the chpl box to free
# in copies of the existing fixtures. No sizes or offsets change. Needs python3 and ffprobe.
set -euo pipefail
dir="$(cd "$(dirname "$0")/.." && pwd)/app/src/test/resources/chapters"
for name in chapters chapters-tail; do
    python3 -I - "$dir/$name.m4a" "$dir/$name-qt.m4a" <<'PY'
import sys
data = bytearray(open(sys.argv[1], "rb").read())
at = data.find(b"chpl")
assert at > 0 and data.count(b"chpl") == 1, "expected exactly one chpl box"
data[at:at + 4] = b"free"
open(sys.argv[2], "wb").write(data)
PY
    ffprobe -v error -show_entries chapter=start_time,end_time:chapter_tags=title -of csv \
        "$dir/$name-qt.m4a"
done
