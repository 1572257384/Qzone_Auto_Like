#!/bin/bash
set -e
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK=/opt/sdk
BT=$SDK/android-14
PLAT=$SDK/android-34
JDK=/opt/jdk-17.0.21.1+2/bin
QEMU="qemu-x86_64-static -L /opt/x64root"
export PATH="$JDK:$PATH"

cd "$ROOT"
rm -rf build && mkdir -p build/classes build/dex

$QEMU "$BT/aapt2" link \
  -o build/base.apk \
  -I "$PLAT/android.jar" \
  --manifest AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0.0

"$JDK/javac" -source 8 -target 8 -nowarn \
  -classpath "$PLAT/android.jar" \
  -d build/classes $(find src -name '*.java')

"$BT/d8" --min-api 26 --lib "$PLAT/android.jar" \
  --output build/dex $(find build/classes -name '*.class')

cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q -j ../unsigned.apk classes.dex)

KS=/root/workspace/qzone-auto/qzone.keystore
$QEMU "$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey --out build/qzone-login.apk build/aligned.apk
ls -lh build/qzone-login.apk
