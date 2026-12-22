#!/bin/bash
# Only run on an isolated test emulator.
set -euo pipefail
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') = 1 ]]
out=$(mktemp -d build/device.XXXXXX)
b=build/android-15
a=build/android-35/android.jar
mkdir "$out/assets"
for name in one other;do
 freq=440; [[ $name != other ]] || freq=720
 ffmpeg -loglevel error -f lavfi -i "sine=frequency=$freq:duration=14" -metadata artist='אהרן רזאל' -metadata title='אור חדש' "$out/assets/$name.mp3"
done
# Append an ID3v1 block without remuxing or rewriting the Xing frame.
cp "$out/assets/one.mp3" "$out/assets/retag.mp3"
printf TAG >> "$out/assets/retag.mp3"
head -c 125 /dev/zero >> "$out/assets/retag.mp3"
echo invalid > "$out/assets/broken.mp3"
base=$(cat build/apk.path)
java -jar build/ecj.jar -17 -proc:none -warn:none -encoding UTF-8 -cp "$base/app.jar:build/android.jar" -d "$out" device/Smoke.java
"$b/d8" --min-api 30 --lib "$a" --classpath "$base/app.jar" --output "$out" "$out"/com/musicupdater/app/*.class
"$b/aapt2" link -I "$a" --manifest device/AndroidManifest.xml -A "$out/assets" -o "$out/test.apk"
(cd "$out"; zip -q test.apk classes.dex)
"$b/apksigner" sign --ks build/debug.jks --ks-pass pass:android "$out/test.apk"
sha256sum build/Music-Clean.apk
unzip -p build/Music-Clean.apk classes.dex | sha256sum
adb install -r build/Music-Clean.apk
adb install -r "$out/test.apk"
adb shell am instrument -w org.musicclean.smoke/com.musicupdater.app.Smoke | tee "$out/result"
grep -q MUSIC_CLEAN_PASS "$out/result"
