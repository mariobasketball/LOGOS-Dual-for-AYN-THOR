#!/bin/bash
# Builds LogosDuo.apk with the plain Android tools (no Gradle). Run from Git Bash on Windows.
#
# Needs:  ANDROID_HOME       the Android SDK, with build-tools 36.0.0 and platforms/android-35
#         JAVA_HOME          a JDK, 17 or newer
#         LOGOSDUO_KEY_PASS  the password of your signing key
# May:    LOGOSDUO_KEY       where that key is; without it ~/.android/logosduo.jks, made on the first build
set -e
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:?set ANDROID_HOME to the Android SDK}"
export PATH="$(cygpath -u "${JAVA_HOME:?set JAVA_HOME to a JDK}")/bin:$PATH"
export LOGOSDUO_KEY_PASS="${LOGOSDUO_KEY_PASS:?set LOGOSDUO_KEY_PASS to the password of your signing key}"
BT="$SDK/build-tools/36.0.0"; JAR="$SDK/platforms/android-35/android.jar"
KEY="${LOGOSDUO_KEY:-$(cygpath -m "$USERPROFILE")/.android/logosduo.jks}"   # keep this file: updates must use the same key
OUT="$(cygpath -m "${TMP:-/tmp}")/logosduo-build"
rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex" "$(dirname "$KEY")"
"$BT/aapt2.exe" compile --dir res -o "$OUT/res.zip"
"$BT/aapt2.exe" link -I "$JAR" --manifest AndroidManifest.xml -o "$OUT/base.apk" "$OUT/res.zip"
javac --release 17 -Xlint:-options -cp "$JAR" -d "$OUT/classes" $(find src -name "*.java")
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 29 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name "*.class")
( cd "$OUT/dex" && jar --update --no-manifest --file "$OUT/base.apk" classes.dex )
"$BT/zipalign.exe" -f -p 4 "$OUT/base.apk" "$OUT/aligned.apk"
[ -f "$KEY" ] || keytool -genkeypair -keystore "$KEY" -storepass:env LOGOSDUO_KEY_PASS -alias duo -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Logos Duo"
java -jar "$BT/lib/apksigner.jar" sign --ks "$KEY" --ks-pass env:LOGOSDUO_KEY_PASS --out LogosDuo.apk "$OUT/aligned.apk"
rm -f LogosDuo.apk.idsig
"$BT/aapt2.exe" dump badging LogosDuo.apk | head -3
ls -l LogosDuo.apk
