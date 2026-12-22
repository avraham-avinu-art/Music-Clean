#!/bin/bash
# Rebuild the last shipped source with the disposable device-test key.
set -euo pipefail
old=$(mktemp -d build/previous.XXXXXX)
git archive 61b9c2abcfaf5ee8da59396db6f9fb5282526e46 | tar -x -C "$old"
mkdir "$old/build"
for t in android-15 android-35 android.jar ecj.jar deps debug.jks; do
  ln -s "$PWD/build/$t" "$old/build/$t"
done
(cd "$old" && bash scripts/build.sh)
echo "$old/build/Music-Clean.apk" >build/previous.path
