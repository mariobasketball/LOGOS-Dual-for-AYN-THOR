#!/bin/bash
# Builds the app and makes the two files the updater looks for, in dist/.
# Raise versionCode and versionName in AndroidManifest.xml first, then: bash release.sh "What changed"
# Upload both files to https://huggingface.co/mariobasketball/logos-duo/upload/main
set -e
cd "$(dirname "$0")"
[ -n "$1" ] || { echo 'usage: bash release.sh "What changed"'; exit 1; }
bash build.sh
CODE=$(grep -oE 'versionCode="[0-9]+"' AndroidManifest.xml | grep -oE '[0-9]+')
NAME=$(grep -oE 'versionName="[^"]+"' AndroidManifest.xml | cut -d'"' -f2)
APK="LogosDuo-${NAME// /-}.apk"; NOTES=${1//\\/\\\\}; NOTES=${NOTES//\"/\\\"}
mkdir -p dist; cp LogosDuo.apk "dist/$APK"
printf '{"version": %s, "name": "%s", "apk": "%s", "sha256": "%s", "notes": "%s"}\n' \
  "$CODE" "$NAME" "$APK" "$(sha256sum "dist/$APK" | cut -d' ' -f1)" "$NOTES" > dist/latest.json
cat dist/latest.json
