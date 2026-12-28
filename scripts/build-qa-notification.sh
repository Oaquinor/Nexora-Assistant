#!/usr/bin/env bash
set -euo pipefail
# This package identifier is used solely to exercise the genuine production allowlist
# on an isolated disposable CI emulator. Never install on a personal phone or publish it.
[[ "${CI:-}" == "true" && "${GITHUB_ACTIONS:-}" == "true" ]] || { echo 'CI emulator only'; exit 1; }
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == "1" ]] || { echo 'Not an emulator; refusing'; exit 1; }
if adb shell pm path com.whatsapp 2>/dev/null | grep -q '^package:'; then echo 'Package already present; refusing'; exit 1; fi
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:?}"
BT="$SDK/build-tools/35.0.0"
if [[ ! -x "$BT/aapt2" || ! -f "$SDK/platforms/android-35/android.jar" ]]; then
  manager="$(find "$SDK/cmdline-tools" -type f -name sdkmanager | sort -V | tail -1)"
  "$manager" --sdk_root="$SDK" "platforms;android-35" "build-tools;35.0.0"
fi
OUT="$(mktemp -d "${RUNNER_TEMP:?}/nexora-qa-notification.XXXXXX")"
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT/classes"
"$BT/aapt2" compile --dir qa/notification-fixture/res -o "$OUT/res.zip"
"$BT/aapt2" link -I "$SDK/platforms/android-35/android.jar" --manifest qa/notification-fixture/AndroidManifest.xml --min-sdk-version 30 --target-sdk-version 35 -o "$OUT/base.apk" "$OUT/res.zip"
javac -source 8 -target 8 -classpath "$SDK/platforms/android-35/android.jar" -d "$OUT/classes" qa/notification-fixture/src/com/ojunny/nexora/qa/*.java
jar cf "$OUT/classes.jar" -C "$OUT/classes" .
"$BT/d8" --min-api 30 --lib "$SDK/platforms/android-35/android.jar" --output "$OUT" "$OUT/classes.jar"
(cd "$OUT" && zip -q base.apk classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/base.apk" "$OUT/aligned.apk"
keytool -genkeypair -keystore "$OUT/qa.jks" -storepass android -alias qa -keypass android -dname "CN=Nexora synthetic CI fixture" -keyalg RSA -keysize 2048 -validity 2 >/dev/null
"$BT/apksigner" sign --ks "$OUT/qa.jks" --ks-pass pass:android --key-pass pass:android --ks-key-alias qa --out "$OUT/fixture.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify "$OUT/fixture.apk"
adb install "$OUT/fixture.apk"
adb shell pm grant com.whatsapp android.permission.POST_NOTIFICATIONS
