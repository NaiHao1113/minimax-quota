#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
APP="$ROOT/app"
BUILD="$ROOT/build-beta"
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$ROOT/sdk}}"
ANDROID_JAR="${ANDROID_JAR:-$SDK_DIR/platforms/android-34/android.jar}"
D8_JAR="${D8_JAR:-}"
AAPT="${AAPT:-aapt}"
ZIPALIGN="${ZIPALIGN:-zipalign}"
APKSIGNER="${APKSIGNER:-apksigner}"
JAVA="${JAVA:-java}"
JAVAC="${JAVAC:-javac}"
KEYTOOL="${KEYTOOL:-keytool}"
KEYSTORE="${KEYSTORE:-$ROOT/debug.keystore}"
KEYSTORE_ALIAS="${KEYSTORE_ALIAS:-minimaxquota}"
KEYSTORE_PASS="${KEYSTORE_PASS:-android}"
KEY_PASS="${KEY_PASS:-$KEYSTORE_PASS}"
OUT="${OUT:-$ROOT/MiniMaxQuotaTest.apk}"
TEST_ID="com.naihao.minimaxquota.test"
TEST_LABEL="MiniMax 周额度·beta"
TEST_VERSION_NAME="1.22.6-beta"

for cmd in "$AAPT" "$JAVAC" "$JAVA" "$ZIPALIGN" "$APKSIGNER" "$KEYTOOL"; do
    if ! command -v "$cmd" >/dev/null 2>&1; then
        echo "找不到命令: $cmd" >&2
        exit 1
    fi
done

if [ -n "$D8_JAR" ]; then
    if [ ! -f "$D8_JAR" ]; then
        echo "找不到 D8 jar: $D8_JAR" >&2
        exit 1
    fi
elif ! command -v d8 >/dev/null 2>&1; then
    echo "找不到 d8；请安装 Android Build-Tools，或设置 D8_JAR 指向 R8 jar" >&2
    exit 1
fi

if [ ! -f "$ANDROID_JAR" ]; then
    echo "找不到 android.jar: $ANDROID_JAR" >&2
    exit 1
fi

rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BUILD/gen" "$BUILD/res"
cp -R "$APP/res/." "$BUILD/res/"

python3 - "$BUILD/res/values/strings.xml" "$TEST_LABEL" <<'PY'
import sys
path, label = sys.argv[1], sys.argv[2]
with open(path, "r", encoding="utf-8") as f:
    text = f.read()
old = '<string name="app_name">MiniMax 周额度</string>'
new = '<string name="app_name">' + label + '</string>'
if old not in text:
    raise SystemExit("app_name resource not found")
with open(path, "w", encoding="utf-8") as f:
    f.write(text.replace(old, new, 1))
PY

python3 - "$BUILD/res/values/edition.xml" <<'PY'
import sys
path = sys.argv[1]
with open(path, "r", encoding="utf-8") as f:
    text = f.read()
old = '<bool name="is_beta">false</bool>'
new = '<bool name="is_beta">true</bool>'
if old not in text:
    raise SystemExit("is_beta resource not found")
with open(path, "w", encoding="utf-8") as f:
    f.write(text.replace(old, new, 1))
PY

echo "[1/6] 编译资源与测试清单..."
"$AAPT" package -f \
    -M "$APP/AndroidManifest.xml" \
    -S "$BUILD/res" \
    -I "$ANDROID_JAR" \
    -J "$BUILD/gen" \
    -F "$BUILD/base.apk" \
    --rename-manifest-package "$TEST_ID" \
    --version-name "$TEST_VERSION_NAME" \
    --replace-version

echo "[2/6] 编译 Java..."
"$JAVAC" -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
    -bootclasspath "$ANDROID_JAR" \
    -d "$BUILD/classes" \
    $(find "$APP/src" "$BUILD/gen" -name '*.java')

echo "[3/6] 转换 dex..."
if [ -n "$D8_JAR" ]; then
    "$JAVA" -cp "$D8_JAR" com.android.tools.r8.D8 \
        --lib "$ANDROID_JAR" \
        --min-api 26 \
        --output "$BUILD/dex" \
        $(find "$BUILD/classes" -name '*.class')
else
    d8 --lib "$ANDROID_JAR" \
        --min-api 26 \
        --output "$BUILD/dex" \
        $(find "$BUILD/classes" -name '*.class')
fi

echo "[4/6] 打包 classes.dex..."
python3 - "$BUILD/base.apk" "$BUILD/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
print("classes.dex added")
PY

echo "[5/6] 对齐..."
"$ZIPALIGN" -f 4 "$BUILD/base.apk" "$BUILD/aligned.apk"

echo "[6/6] 签名并校验..."
if [ ! -f "$KEYSTORE" ]; then
    "$KEYTOOL" -genkeypair -noprompt \
        -keystore "$KEYSTORE" \
        -alias "$KEYSTORE_ALIAS" \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass "$KEYSTORE_PASS" -keypass "$KEY_PASS" \
        -dname "CN=MiniMax Quota Debug, OU=Local, O=Local, L=Local, S=Local, C=CN"
fi

"$APKSIGNER" sign \
    --ks "$KEYSTORE" \
    --ks-key-alias "$KEYSTORE_ALIAS" \
    --ks-pass "pass:$KEYSTORE_PASS" \
    --key-pass "pass:$KEY_PASS" \
    --min-sdk-version 26 \
    --v1-signing-enabled true \
    --v2-signing-enabled true \
    --out "$OUT" \
    "$BUILD/aligned.apk"

"$APKSIGNER" verify --verbose --print-certs "$OUT" \
    | sed -n '1,16p'
echo "--- badging ---"
"$AAPT" dump badging "$OUT" | sed -n '1,4p'
echo "TEST APK: $OUT"
ls -lh "$OUT"
