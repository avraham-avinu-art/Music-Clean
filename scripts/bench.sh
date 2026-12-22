#!/bin/bash
set -eu
cp="$(cat build/clean.path):resources:build/deps/*:build/android.jar"
out=$(mktemp -d build/bench.XXXXXX)
java -jar build/ecj.jar -17 -proc:none -cp "$(cat build/clean.path)" -d "$out" bench/Measure.java
java -XX:ActiveProcessorCount=2 -Xmx3g -cp "$out:$cp" com.musicupdater.app.Measure 100 1000 10000 20000
