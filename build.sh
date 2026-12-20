#!/bin/bash
# 构建「空间秒赞」APK —— 只用 JDK + Android build-tools + platform，不依赖 Gradle
set -e

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK=/opt/sdk
BT=$SDK/android-14
QEMU="qemu-x86_64-static -L /opt/x64root"
PLAT=$SDK/android-34
JDK=/opt/jdk-17.0.21.1+2/bin
JAVAC=$JDK/javac
KEYTOOL=$JDK/keytool
export PATH="$JDK:$PATH"

cd "$ROOT"
rm -rf build && mkdir -p build/classes build/dex

VER=$(cat VERSION)
CODE=$(python3 -c "v='$VER'.split('.');print(int(v[0])*10000+int(v[1])*100+int(v[2]))")
echo "[1/6] aapt2 link (manifest)  version=$VER code=$CODE"
mkdir -p build/gen
$QEMU "$BT/aapt2" compile --dir res -o build/res.zip
$QEMU "$BT/aapt2" link \
  -o build/base.apk \
  -I "$PLAT/android.jar" \
  --manifest AndroidManifest.xml \
  -R build/res.zip \
  --auto-add-overlay \
  --java build/gen \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code "$CODE" \
  --version-name "$VER"

echo "[2/6] javac"
"$JAVAC" -source 8 -target 8 -nowarn \
  -classpath "$PLAT/android.jar" \
  -d build/classes \
  $(find src build/gen -name '*.java')

echo "[3/6] d8"
"$BT/d8" --min-api 26 --lib "$PLAT/android.jar" \
  --output build/dex \
  $(find build/classes -name '*.class')

echo "[4/6] 打包 dex"
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q -j ../unsigned.apk classes.dex)

echo "[5/6] 签名"
KS="$ROOT/qzone.keystore"
if [ ! -f "$KS" ]; then
  "$KEYTOOL" -genkeypair -keystore "$KS" \
    -alias androiddebugkey -storepass android -keypass android \
    -dname "CN=QzoneAuto,O=DSH,C=CN" -keyalg RSA -keysize 2048 -validity 10000 \
    -noprompt >/dev/null 2>&1
fi
$QEMU "$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner" sign \
  --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey \
  --out build/qzone-auto.apk build/aligned.apk

echo "[6/6] 完成"
ls -lh build/qzone-auto.apk
# 构建成功后版本号 +0.0.1，下次用
python3 -c "v='$VER'.split('.');open('VERSION','w').write(f'{v[0]}.{v[1]}.{int(v[2])+1}\n')"
