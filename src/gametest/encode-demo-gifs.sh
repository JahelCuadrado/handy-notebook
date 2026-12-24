#!/bin/sh
# Dev only: turns each frame folder written by DemoGifsClientGameTest into a looping animated WebP.
# Usage: encode-demo-gifs.sh <frames dir> <output dir>. Needs img2webp (libwebp) on PATH.
set -eu

FRAMES_DIR="$1"
OUTPUT_DIR="$2"
FRAME_MILLIS=90

mkdir -p "$OUTPUT_DIR"
for dir in "$FRAMES_DIR"/*/; do
	[ -f "${dir}0000.png" ] || continue
	name=$(basename "$dir")
	img2webp -loop 0 -lossy -q 86 -m 4 -d "$FRAME_MILLIS" "$dir"*.png -o "$OUTPUT_DIR/$name.webp" > /dev/null
	echo "$OUTPUT_DIR/$name.webp"
done
