#!/bin/bash
# Only run on an isolated test emulator.
set -euo pipefail
if [[ ${COMPILE_ONLY:-0} != 1 ]];then [[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') = 1 ]];fi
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
python3 scripts/android-reference.py "$out" ${UPSTREAM:+"$UPSTREAM"}
mkdir "$out/classes"
java -jar build/ecj.jar -17 -proc:none -warn:none -encoding UTF-8 -cp "$base/app.jar:build/android.jar:$(echo build/deps/{junit*,hamcrest*,documentfile*,core*,jsoup}.jar|tr ' ' ':')" -d "$out/classes" device/Smoke.java device/Legacy.java device/Fixtures.java "$out"/sources/*/*.java
"$b/d8" --min-api 30 --lib "$a" --classpath "$base/app.jar" --output "$out" "$out"/classes/*/*/*/*.class build/deps/{junit*,hamcrest*}.jar
"$b/aapt2" link -I "$a" --manifest device/AndroidManifest.xml -A "$out/assets" -o "$out/test.apk"
(cd "$out"; zip -q test.apk classes.dex)
"$b/apksigner" sign --ks build/debug.jks --ks-pass pass:android "$out/test.apk"
sha256sum build/Music-Clean.apk
unzip -p build/Music-Clean.apk classes.dex | sha256sum
if [[ ${COMPILE_ONLY:-0} == 1 ]];then exit 0;fi
adb install --no-incremental -r "$out/test.apk"
adb install --no-incremental -r "$(cat build/previous.path)"
adb shell am instrument -w org.musicclean.smoke/com.musicupdater.app.Legacy | grep LEGACY_READY
adb install --no-incremental -r build/Music-Clean.apk
adb shell input keyevent 82
timeout 420 adb shell am instrument -w org.musicclean.smoke/com.musicupdater.app.Smoke | tee "$out/result"
grep -q MUSIC_CLEAN_PASS "$out/result" || { adb logcat -d -b crash | tail -80; adb logcat -d | grep -E "ANR in|am_crash|am_anr|FATAL EXCEPTION|AndroidRuntime|musicclean.local|Fatal signal" | tail -60; exit 1; }
for name in home scan scan-more scan-options methods results library details settings player regular-player wizard group lab history filters reports compare manage progress;do
  filename=$(sed -n "s/^INSTRUMENTATION_STATUS: capture_${name}=//p" "$out/result" | tr -d '\r')
  [[ "$filename" == "$name"*.png && "$filename" != */* ]]
  adb pull "/sdcard/Pictures/MusicCleanSmoke/$filename" "$out/$name.png"
  test -s "$out/$name.png"
done
