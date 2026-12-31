#!/usr/bin/env bash
# Builds a debug-signed APK without Gradle.
# Ubuntu/Debian: apt install default-jdk aapt apksigner zipalign dalvik-exchange android-sdk-platform-23
set -euo pipefail
cd "$(dirname "$0")"
JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
M=app/src/main
B=build-cli
rm -rf "$B"; mkdir -p "$B/classes" dist
sed 's/<manifest /<manifest package="com.dmrcassist.app" /' $M/AndroidManifest.xml > "$B/AndroidManifest.xml"
aapt2 compile --dir $M/res -o "$B/res.zip"
aapt2 link -I "$JAR" --manifest "$B/AndroidManifest.xml" -A $M/assets \
  --min-sdk-version 21 --target-sdk-version 34 --version-code 10 --version-name 2.4 --java "$B/gen" \
  -o "$B/base.apk" "$B/res.zip"
javac -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath "$JAR" -d "$B/classes" $M/java/com/dmrcassist/app/*.java "$B"/gen/com/dmrcassist/app/R.java
dalvik-exchange --dex --min-sdk-version=21 --output="$B/classes.dex" "$B/classes"
(cd "$B" && zip -qj base.apk classes.dex)
zipalign -f 4 "$B/base.apk" "$B/aligned.apk"
KS=${KEYSTORE:-debug.keystore}
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias androiddebugkey \
  -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --out dist/DMRCAssist.apk "$B/aligned.apk"
apksigner verify dist/DMRCAssist.apk
echo "Built dist/DMRCAssist.apk"
