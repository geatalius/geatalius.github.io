#!/bin/bash
# APK 만들기. 필요: JDK 17+, aapt, zipalign, apksigner, dalvik-exchange(dx), android.jar(API 34)
# ALL=1 을 주면 모든 음성을 넣는다 (약 170MB, 인터넷 불필요). 없으면 초급 음성만 넣는다.
# 사용: ANDROID_JAR=... KEYSTORE=... KS_PASS=... ./build.sh 출력.apk
set -euo pipefail
cd "$(dirname "$0")"; OUT=$(realpath -m "$1"); W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
mkdir -p "$W"/{assets/audio/vi,assets/audio/ko,cls,gen/com/geatalius/vietlisten}
cp ../data/sentences.tsv "$W/assets/"
for d in $(awk -F'\t' -v all="${ALL:-}" 'all || $2=="초급"{print substr($1,1,3)}' ../data/sentences.tsv | sort -u); do for l in vi ko; do cp -r ../audio/$l/$d "$W/assets/audio/$l/"; done; done
total=$(du -sm --apparent-size ../audio | cut -f1); in=$(du -sm --apparent-size "$W/assets/audio" | cut -f1)
echo "package com.geatalius.vietlisten; final class BuildInfo { static final int REMOTE_MB = $((total-in)); }" > "$W/gen/com/geatalius/vietlisten/BuildInfo.java"
aapt package -f -m -J "$W/gen" -M AndroidManifest.xml -S res -A "$W/assets" -I "$ANDROID_JAR" -0 ogg -F "$W/a.apk"
find src "$W/gen" -name '*.java' > "$W/src.txt"
javac -nowarn --release 8 -cp "$ANDROID_JAR" -encoding UTF-8 -d "$W/cls" @"$W/src.txt"
if [ -n "${CLASSES_OUT:-}" ]; then mkdir -p "$CLASSES_OUT"; cp -r "$W/cls/." "$CLASSES_OUT/"; fi
dalvik-exchange --dex --min-sdk-version=26 --output="$W/classes.dex" "$W/cls"
(cd "$W" && aapt add a.apk classes.dex >/dev/null)
zipalign -f -p 4 "$W/a.apk" "$W/b.apk"
apksigner sign --ks "$KEYSTORE" --ks-pass env:KS_PASS --min-sdk-version 26 --out "$OUT" "$W/b.apk"
apksigner verify "$OUT" && ls -la "$OUT"
