#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
mkdir -p app/src/main/res/raw
ffmpeg -nostdin -loglevel error -f lavfi -i testsrc2=size=1920x1080:rate=30 \
  -f lavfi -i sine=frequency=440:beep_factor=4:sample_rate=48000 \
  -vf "drawtext=text='%{pts\\:hms}':fontsize=72:fontcolor=white:box=1:boxcolor=black:x=(w-tw)/2:y=80" \
  -t 300 -c:v libx264 -threads 4 -preset veryfast -crf 30 -pix_fmt yuv420p \
  -c:a aac -b:a 96k app/src/main/res/raw/test_video.mp4
