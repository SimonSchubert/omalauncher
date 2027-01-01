#!/usr/bin/env bash
# sherpa-onnx, the speech recognition library voice runs on (voice/Parakeet.kt), built from its source at a pinned
# release into app/libs/sherpa-onnx.aar (gitignored), which app/build.gradle.kts adds. It links against the
# onnxruntime Android release Microsoft publishes on Maven Central, downloaded here and checked by SHA-256.
# Needs the Android NDK (NDK_VERSION in scripts/fetch-proot.sh), the SDK's cmake CMAKE_VERSION, git, unzip and,
# for the library's own Gradle 8.6 build, JAVA_HOME at JDK 17 or 21.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/app/libs"

# sherpa-onnx's release tag and the commit it points at; git checks the source against the commit hash.
# Update them together with onnxruntime: the release on Maven Central closest to the one its build-android-arm64-v8a.sh names.
SHERPA_TAG=v2.0.4
SHERPA_COMMIT=4d40f91e0ddedf4bc7937aee5a2ca5862785a745
ORT_VERSION=1.28.0
ORT_SHA=f351a0638696f54b35184290dbc001d66daae17281ad0b548d2c70347d53b8a9
CMAKE_VERSION=3.31.5

NDK_VERSION="$(sed -n 's/^NDK_VERSION=//p' "$ROOT/scripts/fetch-proot.sh")"
SDK="${ANDROID_HOME:-$(sed -n 's/^sdk\.dir=//p' "$ROOT/local.properties" 2>/dev/null)}"
NDK="$SDK/ndk/$NDK_VERSION"
[ -d "$NDK" ] || { echo "no NDK at $NDK; install ndk;$NDK_VERSION with sdkmanager" >&2; exit 1; }
[ -x "$SDK/cmake/$CMAKE_VERSION/bin/cmake" ] || { echo "no cmake at $SDK/cmake/$CMAKE_VERSION; install cmake;$CMAKE_VERSION with sdkmanager" >&2; exit 1; }
PATH="$SDK/cmake/$CMAKE_VERSION/bin:$PATH"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JDK_MAJOR="$("$JAVA" -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.specification.version = //p')"
case "$JDK_MAJOR" in
  17 | 21) ;;
  *) echo "sherpa-onnx's Gradle 8.6 needs JDK 17 or 21, not ${JDK_MAJOR:-none}: set JAVA_HOME" >&2; exit 1 ;;
esac

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
SRC="$WORK/sherpa-onnx"
echo "fetching sherpa-onnx $SHERPA_TAG"
git init -q "$SRC"
git -C "$SRC" fetch -q --depth 1 https://github.com/k2-fsa/sherpa-onnx.git "$SHERPA_COMMIT"
git -C "$SRC" checkout -q FETCH_HEAD
[ "$(git -C "$SRC" rev-parse HEAD)" = "$SHERPA_COMMIT" ] || { echo "sherpa-onnx: not commit $SHERPA_COMMIT" >&2; exit 1; }

echo "fetching onnxruntime $ORT_VERSION"
curl -fsSL "https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/$ORT_VERSION/onnxruntime-android-$ORT_VERSION.aar" \
  -o "$WORK/onnxruntime.zip"
echo "$ORT_SHA  $WORK/onnxruntime.zip" | shasum -a 256 -c --status || { echo "onnxruntime $ORT_VERSION: SHA256 mismatch" >&2; exit 1; }
unzip -q "$WORK/onnxruntime.zip" -d "$WORK/onnxruntime"

echo "building sherpa-onnx"
BUILD_SCRIPT="$SRC/build-android-arm64-v8a.sh"
MAP="-ffile-prefix-map=$WORK=/build -ffile-prefix-map=$NDK=/ndk"
grep -q '^cmake -DCMAKE_TOOLCHAIN_FILE=' "$BUILD_SCRIPT" ||
  { echo "$BUILD_SCRIPT no longer starts its cmake line with -DCMAKE_TOOLCHAIN_FILE; pass $MAP to it another way" >&2; exit 1; }
sed "s|^cmake -DCMAKE_TOOLCHAIN_FILE=|cmake -DCMAKE_C_FLAGS=\"$MAP\" -DCMAKE_CXX_FLAGS=\"$MAP\" -DCMAKE_TOOLCHAIN_FILE=|" "$BUILD_SCRIPT" >"$BUILD_SCRIPT.tmp"
cat "$BUILD_SCRIPT.tmp" >"$BUILD_SCRIPT"
rm "$BUILD_SCRIPT.tmp"
(cd "$SRC" &&
  ANDROID_NDK="$NDK" SHERPA_ONNX_ONNXRUNTIME_ROOT="$WORK/onnxruntime" \
    SHERPA_ONNX_ENABLE_JNI=ON SHERPA_ONNX_ENABLE_C_API=OFF ./build-android-arm64-v8a.sh) >"$WORK/build.log" 2>&1 ||
  { tail -30 "$WORK/build.log" >&2; exit 1; }

echo "building the library"
AAR="$SRC/android/SherpaOnnxAar"
mkdir -p "$AAR/sherpa_onnx/src/main/jniLibs/arm64-v8a"
cp "$SRC"/build-android-arm64-v8a/install/lib/lib*.so "$AAR/sherpa_onnx/src/main/jniLibs/arm64-v8a/"
(cd "$AAR" && ANDROID_HOME="$SDK" ./gradlew -q --no-daemon :sherpa_onnx:assembleRelease) >>"$WORK/build.log" 2>&1 ||
  { tail -30 "$WORK/build.log" >&2; exit 1; }

mkdir -p "$OUT"
cp "$AAR/sherpa_onnx/build/outputs/aar/sherpa_onnx-release.aar" "$OUT/sherpa-onnx.aar"
shasum -a 256 "$ROOT/scripts/fetch-sherpa.sh" | cut -d' ' -f1 >"$OUT/sherpa-onnx.aar.source"
unzip -l "$OUT/sherpa-onnx.aar"
