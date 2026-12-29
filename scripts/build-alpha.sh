#!/usr/bin/env bash
set -euo pipefail
# Reproducible dependency-light QA build using installed Android SDK/JDK.
cd "$(dirname "$0")/.."
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:?Set ANDROID_HOME}}"
BT="$SDK/build-tools/35.0.0"
OUT="${1:-$PWD/app/build/standalone}"
mkdir -p "$OUT/classes" "$OUT/generated"
OUT="$(cd "$OUT" && pwd)"
rm -f "$OUT/base.apk" "$OUT/aligned.apk" "$OUT/classes.dex" "$OUT/res.zip"
find "$OUT/classes" -type f -name '*.class' -delete
sed 's/android:label="@string/app_name"/android:label="Nexora 0.15 Preview"/;s/<manifest /<manifest package="com.ojunny.nexora.preview15" /' app/src/main/AndroidManifest.xml | sed 's/android:name="\.MainActivity"/android:name="com.ojunny.nexora.MainActivity"/;s/android:name="\.NotificationInboxService"/android:name="com.ojunny.nexora.NotificationInboxService"/;s/android:name="\.ReminderReceiver"/android:name="com.ojunny.nexora.ReminderReceiver"/' > "$OUT/AndroidManifest.xml"
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$SDK/platforms/android-35/android.jar" --manifest "$OUT/AndroidManifest.xml" --java "$OUT/generated" --custom-package com.ojunny.nexora --min-sdk-version 26 --target-sdk-version 35 --version-code 15 --version-name 0.15.0-preview "$OUT/res.zip"
cat > "$OUT/BuildConfig.java" <<'JAVA'
package com.ojunny.nexora;
final class BuildConfig { static final boolean FAST_FOLLOWUP_QA=false; static final boolean DEBUG=true; static final String NEXORA_MANAGED_ORIGIN=""; static final boolean NEXORA_PRIVATE_PILOT=false; }
JAVA
javac -source 17 -target 17 -classpath "$SDK/platforms/android-35/android.jar" -d "$OUT/classes" "$OUT/BuildConfig.java" $(find "$OUT/generated" -name '*.java') $(find app/src/main/java -name '*.java')
jar cf "$OUT/classes.jar" -C "$OUT/classes" .
"$BT/d8" --min-api 26 --lib "$SDK/platforms/android-35/android.jar" --output "$OUT" "$OUT/classes.jar"
(cd "$OUT" && zip -q base.apk classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/base.apk" "$OUT/aligned.apk"
if [ ! -f "$OUT/debug.keystore" ]; then
  keytool -genkeypair -keystore "$OUT/debug.keystore" -storepass android -alias androiddebugkey -keypass android -dname 'CN=Nexora QA, O=Android, C=DO' -keyalg RSA -keysize 2048 -validity 10000
fi
"$BT/apksigner" sign --ks "$OUT/debug.keystore" --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey --out "$OUT/Nexora-0.15.0-preview.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT/Nexora-0.15.0-preview.apk"
"$BT/aapt2" dump badging "$OUT/Nexora-0.15.0-preview.apk" | head -20
