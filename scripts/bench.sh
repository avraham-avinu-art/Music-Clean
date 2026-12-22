#!/bin/bash
set -euo pipefail
cp="$(cat build/clean.path):resources:build/deps/*:build/android.jar"
out=$(mktemp -d build/bench.XXXXXX)
echo "$out"
java -jar build/ecj.jar -17 -proc:none -cp "$(cat build/clean.path)" -d "$out" bench/Measure.java src/Partitions.java
for mode in true false; do
 heap=3g
 if [[ $mode == true ]];then heap=128m;fi
 java -XX:ActiveProcessorCount=2 -Xmx"$heap" -Ddir="$out" -Dcompact="$mode" -cp "$out:$cp" com.musicupdater.app.Measure 100 1000 10000 20000
done
for n in 100 1000 10000 20000;do cmp "$out/true-$n" "$out/false-$n"; done
echo 'All ordered membership vectors identical'
