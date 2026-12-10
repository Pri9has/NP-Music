#!/usr/bin/env bash
# Builds the FFmpeg decoders N Music uses (ALAC, APE, WavPack) as static libraries for the
# :ffmpeg module, plus the headers its JNI code compiles against. Output goes to
# src/main/jni/ffmpeg/ (android-libs/<abi>/lib*.a and the libav* headers).
#
# FFmpeg is used under the GNU LGPL 2.1 or later. Only LGPL parts are enabled: no --enable-gpl
# and no --enable-nonfree. The source is the unmodified upstream release named below.
#
# Usage: ANDROID_NDK_HOME=/path/to/ndk ./build_ffmpeg.sh
set -euo pipefail

FFMPEG_VERSION="n6.1.2"
DECODERS=(alac ape wavpack)
ABIS=(arm64-v8a armeabi-v7a)
API=26 # the app's minSdk

NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-}}"
[[ -d "$NDK" ]] || { echo "Set ANDROID_NDK_HOME to an Android NDK"; exit 1; }
HOST="$(uname -s | tr '[:upper:]' '[:lower:]')-x86_64"
TOOLS="$NDK/toolchains/llvm/prebuilt/$HOST/bin"
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="$HERE/src/main/jni/ffmpeg"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

git clone --quiet --depth 1 --branch "$FFMPEG_VERSION" https://github.com/FFmpeg/FFmpeg.git "$WORK/src"
cd "$WORK/src"

COMMON=(
  --target-os=android --enable-static --disable-shared --enable-pic
  --disable-doc --disable-programs --disable-everything
  --disable-avdevice --disable-avformat --disable-swscale --disable-postproc --disable-avfilter
  --disable-symver --disable-v4l2-m2m --disable-vulkan --enable-swresample
  --nm="$TOOLS/llvm-nm" --ar="$TOOLS/llvm-ar" --ranlib="$TOOLS/llvm-ranlib" --strip="$TOOLS/llvm-strip"
)
for decoder in "${DECODERS[@]}"; do COMMON+=("--enable-decoder=$decoder"); done

rm -rf "$OUT"
mkdir -p "$OUT"
for abi in "${ABIS[@]}"; do
  case "$abi" in
    arm64-v8a)
      ARGS=(--arch=aarch64 --cpu=armv8-a --cross-prefix="$TOOLS/aarch64-linux-android$API-") ;;
    armeabi-v7a)
      ARGS=(--arch=arm --cpu=armv7-a --cross-prefix="$TOOLS/armv7a-linux-androideabi$API-"
            --extra-cflags="-march=armv7-a -mfloat-abi=softfp" --extra-ldflags="-Wl,--fix-cortex-a8") ;;
  esac
  ./configure --prefix="$WORK/install/$abi" --libdir="$OUT/android-libs/$abi" "${ARGS[@]}" "${COMMON[@]}"
  make -j"$(nproc)"
  make install-libs install-headers
  make distclean
done

# Headers are the same for both ABIs (little-endian, unaligned access allowed).
cp -R "$WORK/install/${ABIS[0]}/include/." "$OUT/"
cp COPYING.LGPLv2.1 "$OUT/"
echo "$FFMPEG_VERSION ${DECODERS[*]}" > "$OUT/VERSION"
echo "FFmpeg $FFMPEG_VERSION built for ${ABIS[*]} with decoders: ${DECODERS[*]}"
