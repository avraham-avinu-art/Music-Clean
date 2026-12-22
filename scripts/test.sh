#!/bin/bash
set -euo pipefail
sha256sum -c --quiet docs/import.sha256
j=com/musicupdater/app
suite=()
for f in tests/*Test.java; do suite+=("com.musicupdater.app.$(basename "$f" .java)"); done
run(){
 local d=$1 r=$2
 shift 2
 local out
 out=$(mktemp -d build/test.XXXXXX)
 java -jar build/ecj.jar -17 -proc:none -warn:none -encoding UTF-8 -cp "$(echo build/deps/*.jar|tr ' ' ':'):build/android.jar" -d "$out" "$@" src/UpdatePause.java
 local cp="$out:$r:build/deps/*:build/android.jar"
 java -cp "$cp" com.musicupdater.app.Probe > "$out/trace"
 java -cp "$cp" org.junit.runner.JUnitCore "${suite[@]}" | tee "$out/tests"
 echo "$out" >build/"$d".path
}
run clean resources engine/*.java tests/*.java
if [[ -n ${UPSTREAM:-} ]]; then
 u=$(realpath "$UPSTREAM")
 test "$(git -C "$u" rev-parse HEAD)" = aed7bb06a4e52234ab20d396cc19e645536141d6
 g=$(mktemp -d build/ref.XXXXXX)
 python3 "$u/scripts/catalog-review-policy.py" --resource-output "$g/rules"
 python3 "$u/app/src/main/text/generate.py" --web-output "$g/web" --java-output "$g/gen"
 diff -r resources "$g/rules"
 files=()
 for f in engine/*.java tests/*.java; do
 case $f in
 */AppText.java) p="$g/gen/$j/AppText.java";;
 */Probe.java) p="$f";;
 tests/*|*/BuildDuplicateIndex.java) p="$u/app/src/test/java/$j/${f##*/}";;
 *) p="$u/app/src/main/java/$j/${f##*/}";;
 esac
 cmp "$p" "$f"
 files+=("$p")
 done
 run original "$g/rules" "${files[@]}"
 diff "$(cat build/original.path)/trace" "$(cat build/clean.path)/trace"
fi
target=$(cat build/clean.path)
java -jar build/ecj.jar -17 -proc:none -cp "$target" -d "$target" src/Partitions.java bench/PartitionCheck.java
java -Xmx128m -cp "$target:resources:build/deps/*:build/android.jar" com.musicupdater.app.PartitionCheck
