#!/usr/bin/env sh
# Fetches pinned third-party dependencies that are not on Maven:
#   - llama.cpp source (built from source by Gradle/CMake into libiris_llama.so)
#   - sherpa-onnx Android AAR (speech recognition / synthesis / VAD)
#   - MNN prebuilt static lib for the full flavour (third_party/mnn; ~6 MB tar.gz, SHA-256 pinned).
#     Pass --build-mnn to compile it from source instead (needs NDK r30, 15-30 min).
#   - QNN 2.50 C API headers (third_party/qnn-api/include) for libiris_imagegen.so, taken from
#     Qualcomm's geniex-qairt-plugin repo at a pinned commit (headers only; never committed here).
# Re-running is safe: existing, verified copies are kept.
set -eu
cd "$(dirname "$0")/.."

LLAMA_REPO="https://github.com/ggml-org/llama.cpp"
LLAMA_COMMIT="88405c1afe4557e6e90e078650d94d61a3a568aa"  # b13171 (tag), 2026-12-11 (3.6.2; b12939 = 0df4073 since 3.2.5: MiniCPM5 MoE / minicpm5_moe from b12847; v1.1.0 = 1715275 before)

SHERPA_VERSION="1.13.8"
SHERPA_SHA256="b22c3fc1b6a45666d28892bb2f7694beeb77a8362d7ebd77c1a5431ec9435471"
SHERPA_AAR="app/libs/sherpa-onnx-static-link-onnxruntime-${SHERPA_VERSION}.aar"

if [ -L third_party/llama.cpp ] || [ -f third_party/llama.cpp/CMakeLists.txt ]; then
  echo "llama.cpp: present"
else
  echo "llama.cpp: fetching $LLAMA_COMMIT"
  mkdir -p third_party/llama.cpp
  git -C third_party/llama.cpp init --quiet
  git -C third_party/llama.cpp fetch --quiet --depth 1 "$LLAMA_REPO" "$LLAMA_COMMIT"
  git -C third_party/llama.cpp checkout --quiet FETCH_HEAD
fi
actual=$(git -C third_party/llama.cpp rev-parse HEAD)
if [ "$actual" != "$LLAMA_COMMIT" ]; then
  echo "llama.cpp: expected $LLAMA_COMMIT but found $actual" >&2
  exit 1
fi
# IRIDIS patches (LES, mmap prefetch switch): iris_engine.cpp needs them since 2.5.4. Order matters; idempotent.
# 3.2.5 vc338: ggml-sched-host-overlap.patch = upstream PR #33496 (scheduler prefetch must not overwrite host memory
# the current split still uses; garbage output with HTP/CPU alternating splits, issue #32994).
# 3.2.5 vc340: llama-les-lco.patch = MiniCPM5 LCO (LES packed experts, omni c4ae744).
# 3.2.5 vc341: llama-lco-inplace.patch = exact expert WILLNEED / read-ahead ranges for packed (strided) expert views, last.
# Later patches touch files of earlier ones, so a per-patch "reverse-applies" check is wrong on a patched
# tree. Instead: find the longest prefix k of the stack such that the tracked files equal
# <pinned commit> + patches 1..k (built in a scratch index, compared by content), then apply k+1..N.
PATCHES="native-patches/llama-les.patch native-patches/llama-mmap-prefetch.patch native-patches/ggml-sched-host-overlap.patch native-patches/llama-les-lco.patch native-patches/llama-lco-inplace.patch"
L=third_party/llama.cpp
TMPIDX="$(cd "$L" && cd "$(git rev-parse --git-dir)" && pwd)/iris-patch-index"
stack_state() {  # prints k, or "none" when the tree matches no prefix of the stack
  n=0; best=none
  rm -f "$TMPIDX"
  GIT_INDEX_FILE="$TMPIDX" git -C "$L" read-tree HEAD
  GIT_INDEX_FILE="$TMPIDX" git -C "$L" diff --quiet 2>/dev/null && best=0
  for p in $PATCHES; do
    n=$((n+1))
    GIT_INDEX_FILE="$TMPIDX" git -C "$L" apply --cached "$PWD/$p" 2>/dev/null || break
    GIT_INDEX_FILE="$TMPIDX" git -C "$L" diff --quiet 2>/dev/null && best=$n
  done
  rm -f "$TMPIDX"
  echo "$best"
}
k=$(stack_state)
if [ "$k" = none ]; then
  echo "llama.cpp: tree has local changes that are not a prefix of the IRIDIS patch stack; reset it with" >&2
  echo "  git -C $L checkout -- . && git -C $L clean -fd   (or delete $L) and re-run" >&2
  exit 1
fi
n=0
for p in $PATCHES; do
  n=$((n+1))
  if [ "$n" -le "$k" ]; then
    echo "llama.cpp: $p already applied"
  else
    git -C "$L" apply "$PWD/$p" || { echo "llama.cpp: cannot apply $p" >&2; exit 1; }
    echo "llama.cpp: applied $p"
  fi
done

sha() { if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi; }
if [ -f "$SHERPA_AAR" ] && [ "$(sha "$SHERPA_AAR")" = "$SHERPA_SHA256" ]; then
  echo "sherpa-onnx: present"
else
  echo "sherpa-onnx: downloading $SHERPA_VERSION"
  mkdir -p app/libs
  curl -fL --retry 3 -o "$SHERPA_AAR" \
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/v${SHERPA_VERSION}/sherpa-onnx-static-link-onnxruntime-${SHERPA_VERSION}.aar"
  [ "$(sha "$SHERPA_AAR")" = "$SHERPA_SHA256" ] || { echo "sherpa-onnx: checksum mismatch" >&2; exit 1; }
fi

# ---- MNN prebuilt (full flavour, third_party/mnn) ----
MNN_COMMIT="b0239771b07b317a258fbc384683bbd540741406" # 4.0.0 Beta1：3.6.2（ci/mnn-out 的预编译包还是旧的 9f097c5，需重传后更新 SHA；见 build-mnn-android.sh）
# v2.0.0-beta release asset is gone (404). mnn.yml publishes the tar to the ci/mnn-out branch; pinned by SHA-256 below.
# Override with MNN_URL=... (e.g. a release asset) if that branch is ever rebuilt.
MNN_TAR_SHA256="fede068b24f8ec3059d61a590773eee30686cb381a383c88da65155e8b5acaf9"
MNN_URL="${MNN_URL:-https://raw.githubusercontent.com/WWRJ3321/IRIDIS/ci/mnn-out/mnn-prebuilt-arm64.tar.gz}"
if [ "${1:-}" = "--build-mnn" ]; then
  NDK="${NDK:?set NDK=/path/to/android-ndk-r30}" sh scripts/build-mnn-android.sh
else
  if [ -f third_party/mnn/lib/arm64-v8a/libMNN.a ] && grep -q "$MNN_COMMIT" third_party/mnn/VERSION 2>/dev/null; then
    echo "MNN: present"
  else
    echo "MNN: downloading prebuilt ($MNN_COMMIT)"
    rm -rf third_party/mnn third_party/mnn.tmp
    curl -fL --retry 3 -o /tmp/mnn-prebuilt.tar.gz "$MNN_URL"
    [ "$(sha /tmp/mnn-prebuilt.tar.gz)" = "$MNN_TAR_SHA256" ] || { echo "MNN: checksum mismatch" >&2; exit 1; }
    mkdir -p third_party
    tar -xzf /tmp/mnn-prebuilt.tar.gz -C third_party
    grep -q "$MNN_COMMIT" third_party/mnn/VERSION || { echo "MNN: VERSION mismatch" >&2; exit 1; }
  fi
fi
# ---- QNN C API headers (libiris_imagegen.so) ----
QNN_API_REPO="https://github.com/qualcomm/geniex-qairt-plugin"
QNN_API_COMMIT="2c3d4fcd2e3c8c917da6308c1459ccf83086b29f"
if [ -f third_party/qnn-api/include/QnnInterface.h ] && [ -f third_party/qnn-api/include/System/QnnSystemInterface.h ]; then
  echo "qnn-api headers: present"
else
  echo "qnn-api headers: fetching geniex-qairt-plugin@$QNN_API_COMMIT"
  rm -rf third_party/qnn-api third_party/.qnn-api.tmp
  mkdir -p third_party/.qnn-api.tmp
  git -C third_party/.qnn-api.tmp init --quiet
  git -C third_party/.qnn-api.tmp remote add origin "$QNN_API_REPO"
  git -C third_party/.qnn-api.tmp fetch --quiet --depth 1 origin "$QNN_API_COMMIT"
  git -C third_party/.qnn-api.tmp checkout --quiet FETCH_HEAD
  [ "$(git -C third_party/.qnn-api.tmp rev-parse HEAD)" = "$QNN_API_COMMIT" ] || { echo "qnn-api: commit mismatch" >&2; exit 1; }
  mkdir -p third_party/qnn-api
  cp -R third_party/.qnn-api.tmp/qnn-api/include third_party/qnn-api/include
  rm -rf third_party/.qnn-api.tmp
  [ -f third_party/qnn-api/include/QnnInterface.h ] || { echo "qnn-api: headers missing" >&2; exit 1; }
fi
echo "done"
