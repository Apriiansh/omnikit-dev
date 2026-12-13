#!/usr/bin/env bash
# Reproducible MIT QuickJS build script for Android (arm64-v8a & armeabi-v7a).
# Produces libqjs.so for yt-dlp YouTube JS challenge solving.
set -euo pipefail

ANDROID_API="${ANDROID_API:-26}"
NDK_HOME="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to your Android NDK path}"
OUT_DIR="${OUT_DIR:-$(pwd)/out}"
TOOLCHAIN="$NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64"

if [ ! -d "quickjs" ]; then
  git clone --depth 1 https://github.com/bellard/quickjs.git quickjs
fi

build_abi() {
  local ABI="$1"
  local TRIPLE="$2"
  echo "=== Building QuickJS for $ABI ==="
  pushd quickjs >/dev/null
  make clean >/dev/null 2>&1 || true
  local CC="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang"
  make qjs \
    CC="$CC" \
    AR="$TOOLCHAIN/bin/llvm-ar" \
    HOST_CC="gcc" \
    CFLAGS="-O2 -fPIE -D_GNU_SOURCE -DCONFIG_VERSION=\\\"$(cat VERSION)\\\"" \
    LDFLAGS="-pie -lm -ldl -Wl,-z,max-page-size=16384"
  mkdir -p "$OUT_DIR/jniLibs/$ABI"
  cp qjs "$OUT_DIR/jniLibs/$ABI/libqjs.so"
  "$TOOLCHAIN/bin/llvm-strip" "$OUT_DIR/jniLibs/$ABI/libqjs.so"
  popd >/dev/null
}

build_abi "arm64-v8a" "aarch64-linux-android"
build_abi "armeabi-v7a" "armv7a-linux-androideabi"

echo "Done. Copy $OUT_DIR/jniLibs/* into feature/downloader/src/main/jniLibs/"
