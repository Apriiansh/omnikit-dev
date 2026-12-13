#!/usr/bin/env bash
# Reproducible LGPL-2.1 FFmpeg build script for Android (arm64-v8a & armeabi-v7a).
# Produces an executable CLI named libffmpeg.so for packaging in jniLibs/.
# No GPL or nonfree components are enabled.
set -euo pipefail

FFMPEG_VERSION="${FFMPEG_VERSION:-7.1.1}"
ANDROID_API="${ANDROID_API:-26}"
NDK_HOME="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to your Android NDK path}"
OUT_DIR="${OUT_DIR:-$(pwd)/out}"

HOST_TAG="linux-x86_64"
TOOLCHAIN="$NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG"

if [ ! -d "ffmpeg-$FFMPEG_VERSION" ]; then
  curl -fsSL "https://ffmpeg.org/releases/ffmpeg-$FFMPEG_VERSION.tar.xz" -o "ffmpeg-$FFMPEG_VERSION.tar.xz"
  tar -xf "ffmpeg-$FFMPEG_VERSION.tar.xz"
fi

build_abi() {
  local ABI="$1"
  local ARCH="$2"
  local CPU="$3"
  local TRIPLE="$4"
  local EXTRA_CFLAGS="${5:-}"

  echo "=== Building LGPL FFmpeg $FFMPEG_VERSION for $ABI ==="
  pushd "ffmpeg-$FFMPEG_VERSION" >/dev/null
  make distclean >/dev/null 2>&1 || true

  ./configure \
    --prefix="$OUT_DIR/install-$ABI" \
    --target-os=android \
    --arch="$ARCH" \
    --cpu="$CPU" \
    --cc="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang" \
    --cxx="$TOOLCHAIN/bin/${TRIPLE}${ANDROID_API}-clang++" \
    --ar="$TOOLCHAIN/bin/llvm-ar" \
    --nm="$TOOLCHAIN/bin/llvm-nm" \
    --ranlib="$TOOLCHAIN/bin/llvm-ranlib" \
    --strip="$TOOLCHAIN/bin/llvm-strip" \
    --enable-cross-compile \
    --disable-gpl \
    --disable-nonfree \
    --enable-version3 \
    --enable-small \
    --disable-doc \
    --disable-debug \
    --disable-ffplay \
    --disable-ffprobe \
    --enable-ffmpeg \
    --disable-shared \
    --enable-static \
    --enable-jni \
    --enable-mediacodec \
    --enable-encoder=h264_mediacodec,hevc_mediacodec,aac,flac,pcm_s16le,opus \
    --enable-muxer=mp4,matroska,webm,mp3,adts,ogg,opus,wav \
    --extra-cflags="-O2 -fPIE $EXTRA_CFLAGS" \
    --extra-ldflags="-pie -Wl,-z,max-page-size=16384"

  make -j"$(nproc)"
  mkdir -p "$OUT_DIR/jniLibs/$ABI"
  cp ffmpeg "$OUT_DIR/jniLibs/$ABI/libffmpeg.so"
  "$TOOLCHAIN/bin/llvm-strip" "$OUT_DIR/jniLibs/$ABI/libffmpeg.so"
  popd >/dev/null
}

build_abi "arm64-v8a" "aarch64" "armv8-a" "aarch64-linux-android"
build_abi "armeabi-v7a" "arm" "armv7-a" "armv7a-linux-androideabi" "-march=armv7-a -mfloat-abi=softfp -mfpu=neon"

echo "Done. Copy $OUT_DIR/jniLibs/* into feature/media/src/main/jniLibs/"
