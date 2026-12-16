#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export ECHO_TEST_AUDIO="$(mktemp -d)"
for ext in mp3 flac ogg opus; do
    ffmpeg -loglevel error -f lavfi -i sine=frequency=440:duration=1 -metadata title=Initial \
        -metadata REPLAYGAIN_TRACK_GAIN='-3.5 dB' "$ECHO_TEST_AUDIO/test.$ext"
done
ffmpeg -loglevel error -f lavfi -i sine=frequency=440:duration=1 -c:a alac "$ECHO_TEST_AUDIO/apple.m4a"
ffmpeg -loglevel error -f lavfi -i sine=frequency=440:duration=3 -c:a aac -metadata title=Initial \
    -movflags +faststart "$ECHO_TEST_AUDIO/m4a-fast.m4a"
ffmpeg -loglevel error -f lavfi -i sine=frequency=440:duration=3 -c:a aac -metadata title=Initial \
    "$ECHO_TEST_AUDIO/m4a-last.m4a"
ffmpeg -loglevel error -f lavfi -i sine=frequency=440:duration=1 -c:a pcm_s24le "$ECHO_TEST_AUDIO/pcm.wav"
ffmpeg -loglevel error -f lavfi -i "color=c=teal:size=320x180" -frames:v 1 -threads 1 "$ECHO_TEST_AUDIO/cover.jpg"
ffmpeg -loglevel error -i "$ECHO_TEST_AUDIO/apple.m4a" -i "$ECHO_TEST_AUDIO/cover.jpg" -map 0:a -map 1:v -c copy -disposition:v attached_pic "$ECHO_TEST_AUDIO/art.m4a"
./gradlew testDebugUnitTest --rerun-tasks
for ext in mp3 flac ogg opus; do
    for name in test edited; do
        ffmpeg -v error -i "$ECHO_TEST_AUDIO/$name.$ext" -map 0:a:0 -f hash -hash sha256 - > "$ECHO_TEST_AUDIO/$name.hash"
    done
    cmp "$ECHO_TEST_AUDIO/test.hash" "$ECHO_TEST_AUDIO/edited.hash"
    ffprobe -v error -show_entries stream_tags:format_tags "$ECHO_TEST_AUDIO/edited.$ext" | grep -F "Word"
    echo "$ext decoded audio matches"
done
for name in m4a-fast m4a-last apple; do
    for file in "$name.m4a" "edited-$name.m4a"; do
        ffmpeg -v error -i "$ECHO_TEST_AUDIO/$file" -map 0:a:0 -f hash -hash sha256 - > "$ECHO_TEST_AUDIO/$file.hash"
    done
    cmp "$ECHO_TEST_AUDIO/$name.m4a.hash" "$ECHO_TEST_AUDIO/edited-$name.m4a.hash"
    ffprobe -v error -show_entries format_tags "$ECHO_TEST_AUDIO/edited-$name.m4a" | grep -F "Word"
    echo "$name.m4a decoded audio matches"
done
