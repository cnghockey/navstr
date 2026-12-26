#!/usr/bin/env bash
# Builds the sample player with the SDK's own tools: podcast.apk in the folder this is started from.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
bt=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
jar=$(ls "$ANDROID_HOME"/platforms/android-3[3-9]/android.jar | sort -V | tail -1)
w=$(mktemp -d)
"$bt/aapt2" compile --dir "$here/res" -o "$w/res.zip"
"$bt/aapt2" link -I "$jar" --manifest "$here/AndroidManifest.xml" --java "$w/gen" -o "$w/a.apk" "$w/res.zip"
javac -source 11 -target 11 -nowarn -classpath "$jar" -d "$w/cls" $(find "$here/src" "$w/gen" -name '*.java')
"$bt/d8" --lib "$jar" --min-api 26 --output "$w" $(find "$w/cls" -name '*.class')
(cd "$w" && zip -q a.apk classes.dex)
"$bt/zipalign" -f 4 "$w/a.apk" "$w/b.apk"
[ -f ~/.android/debug.keystore ] || { mkdir -p ~/.android; keytool -genkeypair -keystore ~/.android/debug.keystore -storepass android -keypass android -alias androiddebugkey -dname CN=debug -keyalg RSA -validity 9000 2>/dev/null; }
"$bt/apksigner" sign --ks ~/.android/debug.keystore --ks-pass pass:android --out podcast.apk "$w/b.apk"
echo built podcast.apk
