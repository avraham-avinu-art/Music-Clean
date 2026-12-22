#!/bin/bash
set -euo pipefail
b=build/android-15
a=build/android-35/android.jar
out=$(mktemp -d build/apk.XXXXXX)
mkdir "$out/classes"
python3 scripts/adapt.py "$out"
java -jar build/ecj.jar -17 -proc:none -warn:none -encoding UTF-8 -cp "$(echo build/deps/{documentfile*,core*,jsoup}.jar|tr ' ' ':'):build/android.jar" -d "$out/classes" engine/*.java src/*.java "$out"/Descriptor*.java
(cd "$out/classes"; zip -qr ../app.jar .)
"$b/aapt2" compile --dir res -o "$out/res.zip"
"$b/aapt2" link -A assets -I "$a" --manifest AndroidManifest.xml -o "$out/base.apk" "$out/res.zip"
"$b/d8" --min-api 30 --lib "$a" --output "$out" "$out/app.jar" build/deps/{documentfile*,core*,jsoup}.jar
(cd "$out"; zip -q base.apk classes*.dex)
(cd resources; zip -qr "../$out/base.apk" music-catalog)
"$b/zipalign" -f 4 "$out/base.apk" "$out/align.apk"
if [[ -z ${KEYSTORE:-} ]]; then
 export KEYSTORE=build/debug.jks KEY_PASS=android KEY_ALIAS=debug
 if [[ ! -e $KEYSTORE ]]; then keytool -genkeypair -keystore "$KEYSTORE" -storepass:env KEY_PASS -alias debug -keyalg RSA -keysize 2048 -validity 3650 -dname CN=Debug; fi
fi
"$b/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" --ks-pass env:KEY_PASS --out "$out/Music-Clean.apk" "$out/align.apk"
"$b/apksigner" verify --verbose "$out/Music-Clean.apk"
cp "$out/Music-Clean.apk" build/Music-Clean.apk
echo "$out" >build/apk.path
