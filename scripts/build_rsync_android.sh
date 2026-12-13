#!/usr/bin/env bash
set -euo pipefail

# Settings (may be overwritten: RSYNC_REF=v3.5.2 ./build_rsync_android.sh)
RSYNC_REF="${RSYNC_REF:-v3.5.2}"
XXHASH_REF="${XXHASH_REF:-v0.8.4}"
LZ4_REF="${LZ4_REF:-v1.11.1}"
NDK_VER="${NDK_VER:-r30}"
API="${API:-24}"
TARGET="${TARGET:-aarch64-linux-android}"

# URLs
RSYNC_REPO="https://github.com/RsyncProject/rsync"
XXHASH_REPO="https://github.com/cyan4973/xxhash"
LZ4_REPO="https://github.com/lz4/lz4"
NDK_URL="https://google.com{NDK_VER}-linux.zip"

# Paths
WORK_DIR="$PWD/rsync_android_build"
PREFIX="$WORK_DIR/deps"
OUT_DIR="$PWD/out/arm64-v8a"

echo "=== 1. Check and install system packages ==="
for cmd in git make gcc autoconf automake unzip curl file; do
    if ! command -v "$cmd" &> /dev/null; then
        echo "Cannot find $cmd. Installing dependencies..."
        sudo apt-get update
        sudo apt-get install -y git make gcc autoconf automake unzip curl file
        break
    fi
done

mkdir -p "$WORK_DIR" "$PREFIX/include" "$PREFIX/lib" "$OUT_DIR"
cd "$WORK_DIR"

echo "=== 2. Check Android NDK ($NDK_VER) ==="
# If ANDROID_NDK_HOME unset, download NDK locally in build dir
if [ -n "${ANDROID_NDK_HOME:-}" ] && [ -d "$ANDROID_NDK_HOME" ]; then
    NDK_PATH="$ANDROID_NDK_HOME"
    echo "Using system NDK: $NDK_PATH"
else
    NDK_PATH="$WORK_DIR/android-ndk-${NDK_VER}"
    if [ ! -d "$NDK_PATH" ]; then
        NDK_ZIP="android-ndk-${NDK_VER}-linux.zip"
        echo "Downloading Android NDK ${NDK_VER}..."
        curl -fL "$NDK_URL" -o "$NDK_ZIP"
        echo "Unpacking NDK..."
        unzip -q "$NDK_ZIP"
        rm -f "$NDK_ZIP"
    fi
    echo "Using local NDK: $NDK_PATH"
fi

TOOLCHAIN="$NDK_PATH/toolchains/llvm/prebuilt/linux-x86_64"
export AR="$TOOLCHAIN/bin/llvm-ar"
export CC="$TOOLCHAIN/bin/${TARGET}${API}-clang"
export CXX="$TOOLCHAIN/bin/${TARGET}${API}-clang++"
export LD="$TOOLCHAIN/bin/ld"
export RANLIB="$TOOLCHAIN/bin/llvm-ranlib"
export STRIP="$TOOLCHAIN/bin/llvm-strip"
export CFLAGS="-O3 -fPIE -fPIC -ffunction-sections -fdata-sections"

echo "=== 3. Build xxHash ($XXHASH_REF) ==="
rm -rf xxhash
git clone -q --depth 1 --branch "$XXHASH_REF" "$XXHASH_REPO"
make -C xxhash CC="$CC" AR="$AR" CFLAGS="$CFLAGS" libxxhash.a -j"$(nproc)"
cp xxhash/xxhash.h xxhash/xxh3.h "$PREFIX/include/"
cp xxhash/libxxhash.a "$PREFIX/lib/"

echo "=== 4. Build LZ4 ($LZ4_REF) ==="
rm -rf lz4
git clone -q --depth 1 --branch "$LZ4_REF" "$LZ4_REPO"
make -C lz4/lib CC="$CC" AR="$AR" CFLAGS="$CFLAGS" liblz4.a -j"$(nproc)"
cp lz4/lib/lz4*.h "$PREFIX/include/"
cp lz4/lib/liblz4.a "$PREFIX/lib/"

echo "=== 5. Build rsync ($RSYNC_REF) ==="
rm -rf rsync
git clone -q --depth 1 --branch "$RSYNC_REF" "$RSYNC_REPO"
cd rsync

./configure \
  --host="$TARGET" \
  --disable-openssl \
  --disable-zstd \
  --disable-acl-support \
  --disable-xattr-support \
  --disable-md2man \
  --disable-idn \
  --with-included-zlib \
  --with-included-popt \
  CPPFLAGS="-I$PREFIX/include" \
  CFLAGS="-O3 -fPIE -ffunction-sections -fdata-sections" \
  LDFLAGS="-L$PREFIX/lib -pie -Wl,--gc-sections"

make -j"$(nproc)"

echo "=== 6. Packing and prune from debug files ==="
cp rsync "$OUT_DIR/librsync.so"
"$STRIP" --strip-all "$OUT_DIR/librsync.so"

echo ""
echo "=== Done! ==="
file "$OUT_DIR/librsync.so"
ls -lh "$OUT_DIR/librsync.so"
