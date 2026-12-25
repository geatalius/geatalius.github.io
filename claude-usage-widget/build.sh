#!/bin/bash
# 필요: apt install default-jdk aapt apksigner zipalign dalvik-exchange android-sdk-platform-23
# 사용: KEYSTORE=경로 KEYSTORE_PASS=비밀번호 ./build.sh  (같은 키로 서명해야 덮어쓰기 업데이트가 된다)
set -euo pipefail
cd "$(dirname "$0")"
: "${KEYSTORE:?}" "${KEYSTORE_PASS:?}"
export KEYSTORE_PASS
SDK=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
rm -rf build && mkdir -p build/{gen,classes}
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I "$SDK" -F build/app.apk
javac -nowarn -encoding UTF-8 -source 8 -target 8 -bootclasspath "$SDK" -d build/classes \
    $(find src build/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/classes
(cd build && aapt add app.apk classes.dex >/dev/null)
zipalign -f 4 build/app.apk build/aligned.apk
apksigner sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASS --min-sdk-version 26 \
    --out build/claude-usage-widget.apk build/aligned.apk
apksigner verify --min-sdk-version 26 build/claude-usage-widget.apk
ls -l build/claude-usage-widget.apk
