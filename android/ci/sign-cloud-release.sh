#!/usr/bin/env bash
set -euo pipefail
set +x
umask 077

unsigned=$1
signed=$2
keystore=$3
: "${PULSE_KEYSTORE_PASSWORD:?Missing key password}" "${PULSE_CERT_SHA256:?Missing pinned certificate fingerprint}"
: "${GITHUB_SHA:?Missing source revision}" "${GITHUB_RUN_NUMBER:?Missing run number}"
expected=$(printf '%s' "$PULSE_CERT_SHA256" | tr -d ':' | tr '[:upper:]' '[:lower:]')
[[ "$expected" =~ ^[0-9a-f]{64}$ ]]
base=$((100000 + GITHUB_RUN_NUMBER * 2))

(
  cd "$unsigned"
  sha256sum -c SHA256SUMS
  grep -Fxq "git_sha=$GITHUB_SHA" build.txt
  grep -Fxq "run_number=$GITHUB_RUN_NUMBER" build.txt
  grep -Fxq "unsigned_rebuild=byte-identical" build.txt
)
mkdir -p "$signed"
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
tools="$ANDROID_HOME/build-tools/34.0.0"
for offset in 0 1; do
  code=$((base + offset))
  name="pulse-cloud-$offset.apk"
  "$tools/zipalign" -f 4 "$unsigned/$offset.apk" "$tmp/aligned.apk"
  "$tools/apksigner" sign --ks "$keystore" --ks-type PKCS12 --ks-key-alias pulse-cloud \
    --ks-pass env:PULSE_KEYSTORE_PASSWORD --key-pass env:PULSE_KEYSTORE_PASSWORD \
    --out "$signed/$name" "$tmp/aligned.apk"
  "$tools/apksigner" verify --print-certs "$signed/$name" > "$signed/$name.cert.txt"
  actual=$(sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p' "$signed/$name.cert.txt")
  test "$actual" = "$expected"
  package=$("$tools/aapt" dump badging "$signed/$name" | sed -n '1p')
  [[ "$package" == "package: name='dev.pulse.app' versionCode='$code' versionName='0.9.0-demo.$code'"* ]]
  printf '%s\n' "$package" > "$signed/$name.version.txt"
done
cp "$unsigned/build.txt" "$signed/"
(
  cd "$signed"
  sha256sum pulse-cloud-0.apk pulse-cloud-1.apk > SHA256SUMS
)
