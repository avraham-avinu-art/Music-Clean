#!/bin/bash
set -euo pipefail
out=$(mktemp -d build/extra.XXXXXX)
echo "$out"
mkdir "$out/media"
m="$out/media"
ffmpeg -loglevel error -f lavfi -i 'sine=frequency=441:duration=15' "$m/test.wav"
ffmpeg -loglevel error -i "$m/test.wav" -b:a 128k -map_metadata -1 -id3v2_version 0 "$m/one.mp3"
cp "$m/one.mp3" "$m/renamed.mp3"
cp "$m/one.mp3" "$m/tag.mp3"
printf TAG >>"$m/tag.mp3"
head -c 125 /dev/zero >>"$m/tag.mp3"
ffmpeg -loglevel error -i "$m/test.wav" -b:a 64k "$m/other-rate.mp3"
ffmpeg -loglevel error -i "$m/test.wav" "$m/test.flac"
head -c 49000 "$m/one.mp3" >"$m/truncated.mp3"
printf invalid >"$m/broken.mp3"
for mode in original clean;do
  target=$(cat build/"$mode".path)
  mkdir "$out/$mode"
  java -jar build/ecj.jar -17 -proc:none -cp "$target" -d "$out/$mode" bench/AudioProbe.java docs/0.3/Orders.java
  cp="$out/$mode:$target:resources:build/deps/*:build/android.jar"
  java -cp "$cp" com.musicupdater.app.AudioProbe "$m"/* >"$out/$mode.audio"
  java -cp "$cp" com.musicupdater.app.Orders >"$out/$mode.orders"
done
cmp "$out/clean.audio" "$out/original.audio"
cmp "$out/clean.orders" "$out/original.orders"
cat "$out/clean.audio"
tail -1 "$out/clean.orders"
