#!/bin/bash
# Persistent private workspace signing identity, never stored inside this repository.
set -euo pipefail
umask 077
root=$(realpath -m "${MUSIC_CLEAN_SIGNING_DIR:-/workspace/.music-clean-signing}")
case "$root/" in "$PWD/"*) echo "Signing directory must be outside checkout" >&2; exit 1;; esac
mkdir -p "$root"
export KEYSTORE="$root/music-clean.p12" KEY_ALIAS=musicclean
if [[ ! -f $KEYSTORE ]];then
  [[ ${1:-} == --init && ! -e "$root/pass" && ! -e "$root/fingerprint" ]] || { echo 'Missing persistent key, refusing automatic replacement'; exit 1; }
  openssl rand -hex 32 >"$root/pass"
  export KEY_PASS="$(cat "$root/pass")"
  keytool -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -alias "$KEY_ALIAS" -keyalg RSA -keysize 3072 -validity 11000 -dname "CN=Music Clean" -storepass:env KEY_PASS
  keytool -exportcert -alias "$KEY_ALIAS" -keystore "$KEYSTORE" -storepass:env KEY_PASS | sha256sum | cut -d' ' -f1 >"$root/fingerprint"
fi
export KEY_PASS="$(cat "$root/pass")"
expected=$(cat "$root/fingerprint")
[[ -n $expected ]]
bash scripts/build.sh
actual=$(build/android-15/apksigner verify --print-certs build/Music-Clean.apk | awk '/certificate SHA-256 digest/{print $NF}')
[[ $actual == "$expected" ]] || { echo "Unexpected certificate" >&2;exit 1; }
cp build/Music-Clean.apk build/Music-Clean-private.apk
echo "Verified certificate $actual"
