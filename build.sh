#!/usr/bin/env bash
# Builds the APK with the plain Android SDK tools (no Gradle, no downloads).
# Needs ANDROID_HOME (or sdk.dir in local.properties) with platforms;android-35 and build-tools;35.0.0, and a JDK.
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null)}"
BT="$SDK/build-tools/35.0.0"; JAR="$SDK/platforms/android-35/android.jar"
OUT=build-manual; rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex"
sed 's|<manifest |<manifest package="org.cassettetool" |' app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$JAR" --manifest "$OUT/AndroidManifest.xml" \
  --min-sdk-version 21 --target-sdk-version 34 --version-code 6 --version-name 0.6
javac -nowarn -source 8 -target 8 -bootclasspath "$JAR" -d "$OUT/classes" $(find app/src/main/java -name '*.java') 2>"$OUT/javac.log" || { cat "$OUT/javac.log"; exit 1; }
"$BT/d8" --min-api 21 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
(cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
KS="${KEYSTORE:-keystore/debug.keystore}"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --out "$OUT/CassetteTool.apk" "$OUT/aligned.apk"
echo "Built $OUT/CassetteTool.apk"
