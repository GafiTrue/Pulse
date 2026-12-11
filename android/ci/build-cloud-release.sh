#!/usr/bin/env bash
set -euo pipefail

output=$1
run_number=$2
endpoint=https://153-51-182-113.sslip.io/
[[ "$run_number" =~ ^[1-9][0-9]{0,8}$ ]]
base=$((100000 + 2 * run_number))
(( base + 1 <= 2100000000 ))

mkdir -p "$output"
cd "$(dirname "$0")/.."
apk=app/build/outputs/apk/release/app-release-unsigned.apk

build() {
  local offset=$1 code=$((base + $1))
  ./gradlew --no-daemon --no-build-cache clean :app:assembleRelease \
    -PpulseBackendUrl="$endpoint" -PpulseVersionCode="$code" -PpulseVersionName="0.9.0-demo.$code"
}

build 0
cp "$apk" "$output/0.apk"
build 0
cmp "$apk" "$output/0.apk"
build 1
cp "$apk" "$output/1.apk"

tools="$ANDROID_HOME/build-tools/34.0.0"
for offset in 0 1; do
  code=$((base + offset))
  package=$("$tools/aapt" dump badging "$output/$offset.apk" | sed -n '1p')
  [[ "$package" == "package: name='dev.pulse.app' versionCode='$code' versionName='0.9.0-demo.$code'"* ]]
  python3 - "$output/$offset.apk" "$endpoint" <<'PY'
from sys import argv
from zipfile import ZipFile

with ZipFile(argv[1]) as apk:
    assert any(argv[2].encode() in apk.read(entry) for entry in apk.namelist()
               if entry.startswith("classes") and entry.endswith(".dex")), "Cloud URL absent from APK"
PY
done
(
  cd "$output"
  printf 'git_sha=%s\nrun_number=%s\nversion_code_0=%s\nversion_code_1=%s\nunsigned_rebuild=byte-identical\n' \
    "$(git -C "$GITHUB_WORKSPACE" rev-parse HEAD)" "$run_number" "$base" "$((base + 1))" > build.txt
  sha256sum 0.apk 1.apk build.txt > SHA256SUMS
)
