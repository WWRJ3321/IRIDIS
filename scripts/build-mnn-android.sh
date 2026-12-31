#!/bin/sh
# Rebuilds third_party/mnn (MNN master + LLM, static, arm64-v8a) used by libiris_mnn.so (full flavour).
#   NDK=/path/to/android-ndk sh scripts/build-mnn-android.sh
# CPU (ARMv8.2 FP16 + KleidiAI) + OpenCL. No QNN/Hexagon (needs Qualcomm's QNN / Hexagon SDKs and
# per-SoC converted models). Takes ~15-30 min depending on the host.
# 1.8.0: moved 3.6.1 → master (pinned MNN_COMMIT) for qwen3_5_moe (Qwen3.6 MNN exports); the IRIS
# patch set is applied by scripts/mnn-port-patch.py (anchor-based, idempotent), not a .patch file.
set -eu
cd "$(dirname "$0")/.."
ROOT=$(pwd)
OUT=$ROOT/third_party/mnn
MNN_COMMIT=$(cat scripts/mnn-revision)
# The fingerprint covers the patch, build options and NDK revision. Reject
# incomplete or modified cached libraries and headers before reuse.
fingerprint() {
  sha256sum scripts/mnn-revision scripts/mnn-port-patch.py scripts/build-mnn-android.sh "$NDK/source.properties" |
    cut -d' ' -f1 | sha256sum | cut -d' ' -f1
}
if [ -z "${NDK:-}" ] || ! grep -Eq '^Pkg.Revision[[:space:]]*=[[:space:]]*30\.' "$NDK/source.properties"; then
  echo "MNN: set NDK to Android NDK r30" >&2
  exit 1
fi
BUILD_ID=$(fingerprint)
if [ "${1:-}" = --check ]; then
  test -s "$OUT/lib/arm64-v8a/libMNN.a" && test -s "$OUT/include/llm/llm.hpp" || exit 1
  test "$(cat "$OUT/VERSION")" = "$MNN_COMMIT" || exit 1
  test "$(cat "$OUT/BUILD_ID")" = "$BUILD_ID" || exit 1
  (cd "$OUT" && sha256sum --check --quiet SHA256SUMS)
  exit $?
fi

SRC="$ROOT/build/mnn-src"
git init --quiet "$SRC"
# MNN_SRC can supply the pinned commit from a local clone without altering it.
git -C "$SRC" fetch --depth 1 "${MNN_SRC:-https://github.com/alibaba/MNN.git}" "$MNN_COMMIT"
test "$(git -C "$SRC" rev-parse FETCH_HEAD)" = "$MNN_COMMIT"
git -C "$SRC" checkout --quiet --detach -f "$MNN_COMMIT"
test "$(git -C "$SRC" rev-parse HEAD)" = "$MNN_COMMIT"
python3 "$ROOT/scripts/mnn-port-patch.py" "$SRC"
B=$ROOT/build/mnn-android-$BUILD_ID
mkdir -p "$B" && cd "$B"
cmake -G Ninja "$SRC" \
 -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
 -DCMAKE_BUILD_TYPE=Release -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-31 -DANDROID_STL=c++_static \
 -DMNN_BUILD_SHARED_LIBS=OFF -DMNN_SEP_BUILD=OFF \
 -DMNN_BUILD_LLM=ON -DMNN_LOW_MEMORY=ON -DMNN_CPU_WEIGHT_DEQUANT_GEMM=ON -DMNN_SUPPORT_TRANSFORMER_FUSE=ON \
 -DMNN_BUILD_LLM_OMNI=ON \
 -DMNN_ARM82=ON -DMNN_KLEIDIAI=ON -DMNN_OPENCL=ON -DMNN_USE_LOGCAT=ON -DMNN_QNN=OFF -DMNN_HEXAGON=OFF \
 -DMNN_BUILD_FOR_ANDROID_COMMAND=ON \
 -DCMAKE_C_FLAGS="-ffunction-sections -fdata-sections" -DCMAKE_CXX_FLAGS="-ffunction-sections -fdata-sections" \
 -DCMAKE_INSTALL_PREFIX="$B/install"
ninja -j"$(nproc)"
ninja install
mkdir -p "$OUT/lib/arm64-v8a"
rm -f "$OUT/SHA256SUMS"
rm -rf "$OUT/include" && cp -r "$B/install/include" "$OUT/"
"$(ls -d "$NDK"/toolchains/llvm/prebuilt/*/bin/llvm-strip | head -1)" --strip-debug -o "$OUT/lib/arm64-v8a/libMNN.a" "$B/install/lib/libMNN.a"
printf '%s\n' "$MNN_COMMIT" > "$OUT/VERSION"
printf '%s\n' "$BUILD_ID" > "$OUT/BUILD_ID"
(cd "$OUT" && find include lib VERSION BUILD_ID -type f -print0 | LC_ALL=C sort -z | xargs -0 sha256sum > SHA256SUMS)
echo "MNN: built $MNN_COMMIT"
