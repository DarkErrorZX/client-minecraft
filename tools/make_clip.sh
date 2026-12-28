#!/bin/sh
# Fundalul animat din meniu. Folosire: sh tools/make_clip.sh clip.mp4
# Il lumineaza, fiindca meniul pune umbra peste el. Sare peste prima zecime de secunda, unde inregistrarea este incetosata.
out="$(dirname "$0")/../src/main/resources/assets/mayacraft/clip"
mkdir -p "$out"
ffmpeg -loglevel error -y -ss 0.1 -i "$1" -an -vf "fps=30,scale=1280:720:flags=lanczos,eq=gamma=1.45:saturation=1.15" -c:v mjpeg -q:v 5 -f mjpeg "$out/meniu.mjpg"
