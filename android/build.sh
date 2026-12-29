#!/bin/bash
# Builds the app without Gradle. Usage: build.sh <out.apk> <versionCode> [test]
set -euo pipefail
cd "$(dirname "$0")"
OUT=$1 CODE=$2 KIND=${3:-}
SDK=${ANDROID_HOME:?} BT=$(ls -d "$SDK"/build-tools/3[4-9]* | sort -V | tail -1) JAR=$SDK/platforms/android-36/android.jar
[ -f "$JAR" ] || JAR=$(ls "$SDK"/platforms/android-3[4-6]*/android.jar | sort -V | tail -1)
echo "tools: $BT, $JAR"
B=$(mktemp -d); mkdir -p "$B"/{gen,cls,dex,assets}
cp assets/* "$B/assets/"; cp ../times.json "$B/assets/"
cp AndroidManifest.xml "$B/"
SRC=(src/salah/alhabib/*.java) FLAGS=()
if [ "$KIND" = test ]; then
  sed -i.bak 's#<!--TEST-->#<activity android:name=".Preview" android:exported="true" android:theme="@android:style/Theme.DeviceDefault.NoActionBar"/>#' "$B/AndroidManifest.xml"
  SRC+=(test/src/salah/alhabib/*.java); FLAGS+=(--debug-mode)
fi
"$BT/aapt2" compile --dir res -o "$B/res.zip"
"$BT/aapt2" link -I "$JAR" --manifest "$B/AndroidManifest.xml" --java "$B/gen" -A "$B/assets" --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$CODE" --version-name "1.$CODE" ${FLAGS[@]+"${FLAGS[@]}"} -o "$B/a.apk" "$B/res.zip"
javac -Xlint:-options -encoding UTF-8 --release 11 -cp "$JAR" -d "$B/cls" "$B"/gen/salah/alhabib/*.java "${SRC[@]}"
find "$B/cls" -name '*.class' -print0 | xargs -0 "$BT/d8" --release --lib "$JAR" --min-api 26 --output "$B/dex"
(cd "$B/dex" && zip -q -X "$B/a.apk" classes.dex)
"$BT/zipalign" -f -p 4 "$B/a.apk" "$OUT"
ls -l "$OUT"
