#!/bin/bash
set -euo pipefail
mkdir -p build/deps
cd build
fetch(){
  if [[ ! -s $2 ]]; then
    # Transient repository throttling (HTTP 429) should not fail the build
    # after only a few seconds. Never publish a partially downloaded file.
    rm -f "$2.part"
    curl -fsSL --retry 8 --retry-all-errors --retry-delay 5 --connect-timeout 30 \
      "$1" -o "$2.part"
    mv "$2.part" "$2"
  fi
}
m=https://repo.maven.apache.org/maven2
fetch "$m/org/eclipse/jdt/ecj/3.39.0/ecj-3.39.0.jar" ecj.jar
for p in junit/junit/4.13.2/junit-4.13.2 org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3 org/json/json/20240303/json-20240303 org/xerial/sqlite-jdbc/3.46.1.0/sqlite-jdbc-3.46.1.0 org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36; do
 fetch "$m/$p.jar" "deps/${p##*/}.jar"
done
fetch "$m/com/ibm/icu/icu4j/76.1/icu4j-76.1.jar" deps/icu.jar
fetch "$m/org/jsoup/jsoup/1.18.3/jsoup-1.18.3.jar" deps/jsoup.jar
for p in documentfile/documentfile/1.0.1/documentfile-1.0.1 core/core/1.13.1/core-1.13.1; do
 f=${p##*/}
 if [[ ! -s deps/$f.jar ]];then
 fetch "https://dl.google.com/dl/android/maven2/androidx/$p.aar" "$f.aar"
 unzip -p "$f.aar" classes.jar >"deps/$f.jar"
 fi
done
for f in build-tools_r35_linux platform-35_r02; do
 fetch "https://dl.google.com/android/repository/$f.zip" "$f.zip"
done
sha256sum -c ../scripts/dependencies.sha256
for f in build-tools_r35_linux platform-35_r02; do unzip -qo "$f.zip"; done
python3 - <<'PY'
import zipfile
with zipfile.ZipFile('android-35/android.jar') as z,zipfile.ZipFile('android.jar','w') as o:
 for i in z.namelist():
  if i.startswith(('android/','dalvik/','org/xmlpull/','org/json/')):o.writestr(i,z.read(i))
PY
