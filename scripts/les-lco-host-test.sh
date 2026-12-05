#!/usr/bin/env bash
# 3.2.5 vc340: host checks for MiniCPM5 LCO / LES (native-patches/llama-les-lco.patch). No device needed.
#   bash scripts/les-lco-host-test.sh [real-LCO.gguf]
# Env: LLAMA_DIR (patched llama.cpp, default third_party/llama.cpp), B (cmake build dir of it, reused
# when it already has src/libllama.a), W (scratch dir). Needs cmake, ninja, a C++17 compiler, python3 + numpy.
# Every comparison is byte-for-byte on the token ids and all logits rows (cmp).
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
ROOT=$PWD
export LLAMA_DIR="${LLAMA_DIR:-$ROOT/third_party/llama.cpp}"
B="${B:-$ROOT/build/host-llama-lco}"
W="${W:-$ROOT/build/lco-test}"
REAL="${1:-}"
CXX="${CXX:-c++}"
mkdir -p "$W"
if [ ! -f "$B/src/libllama.a" ]; then
  cmake -S "$LLAMA_DIR" -B "$B" -G Ninja -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF -DGGML_OPENMP=OFF \
    -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_TOOLS=OFF -DLLAMA_BUILD_SERVER=OFF \
    -DLLAMA_BUILD_COMMON=OFF -DLLAMA_BUILD_APP=OFF >/dev/null
  cmake --build "$B" --target llama -j"$(nproc 2>/dev/null || echo 2)" || exit 1
fi
T="$W/les_lco_host_test"
"$CXX" -std=c++17 -O2 -Wall -Wextra -Wno-deprecated-declarations -I "$LLAMA_DIR/include" -I "$LLAMA_DIR/ggml/include" \
  native-test/les_lco_host_test.cpp \
  "$B/src/libllama.a" "$B/ggml/src/libggml.a" "$B/ggml/src/libggml-cpu.a" "$B/ggml/src/libggml-base.a" \
  -lpthread -ldl -o "$T" || exit 1

PASS=0; FAILN=0
ok()   { echo "PASS $*"; PASS=$((PASS+1)); }
bad()  { echo "FAIL $*"; FAILN=$((FAILN+1)); }
same() { if cmp -s "$1" "$2"; then ok "$3"; else bad "$3 ($1 vs $2 differ)"; fi; }

cd "$W"
python3 "$ROOT/native-test/lco/mk_minicpm5.py" plain.gguf pred.gguf >/dev/null
python3 "$ROOT/native-test/lco/convert_les_gguf.py" pack --model plain.gguf --out lco.gguf --predictor pred.gguf --thinking keep --force >/dev/null
python3 "$ROOT/native-test/lco/convert_les_gguf.py" verify --model plain.gguf --packed lco.gguf >/dev/null && ok "official packer verify (tiny LCO)"
python3 "$ROOT/native-test/lco/corrupt.py" lco.gguf . >/dev/null
s=$(stat -c%s lco.gguf); head -c $((s - 300000)) lco.gguf > truncated.gguf
python3 "$ROOT/native-test/lco/mk_qwen35moe.py" q35.gguf >/dev/null

export LCO_TEST_NO_REPACK=1   # the ordinary-file baseline would otherwise repack its experts
run() { "$T" run "$@" >/dev/null 2>"$W/last.err" || { bad "run $*"; tail -3 "$W/last.err"; }; }

"$T" geo lco.gguf >/dev/null && ok "geometry from header (LCO)"
rc=0; "$T" geo plain.gguf >/dev/null || rc=$?; [ $rc -eq 10 ] && ok "geometry: plain MiniCPM5 has no LES layout" || bad "geometry plain rc=$rc"

# MiniCPM5 LCO: ordinary file == LCO mapped in place (bank 0) == LCO streamed (bank N), all LES variants
run plain.gguf 0 0 0 0 plain.bin 16 2
run lco.gguf   0 0 0 0 b0.bin    16 2
same plain.bin b0.bin "LCO bank 0 (mapped in place) == ordinary GGUF"
for cfg in "32 0 0 0 s_plain" "32 0 8 0 s_w8" "32 0 8 4 s_w8k4" "32 1 8 4 s_w8k4p" "32 1 16 4 s_w16k4p" "32 1 0 4 s_w0k4p"; do
  set -- $cfg; run lco.gguf "$1" "$2" "$3" "$4" "$5.bin" 16 2
  same b0.bin "$5.bin" "LCO slot bank $1 predictor=$2 window=$3 depth=$4 == bank 0"
done
same s_w8k4.bin s_w8k4p.bin "trained predictor on == off (same window / depth)"
run lco.gguf 0 0 0 0 b0_t4.bin 16 4; run lco.gguf 32 1 8 4 s_t4.bin 16 4
same b0_t4.bin s_t4.bin "LCO bank 32 + predictor == bank 0 (4 threads)"
LCO_TEST_UBATCH=4 run lco.gguf 0 0 0 0 b0_ub4.bin 16 2; run lco.gguf 16 1 8 4 s16.bin 16 2
same b0_ub4.bin s16.bin "LCO bank 16 < 32 experts (n_ubatch capped to 4) == bank 0 ubatch 4"

# vc341: LCO mapped in place + expert WILLNEED / read-ahead (中间模式 path) == bank 0; runtime top-k (激活专家数)
LCO_TEST_WILLNEED=1 run lco.gguf 0 0 0 0 b0_wn.bin 16 2
same b0.bin b0_wn.bin "LCO bank 0 + WILLNEED / read-ahead == bank 0"
LCO_TEST_KVTOPK=2 run plain.gguf 0 0 0 0 plain_k2.bin 16 2
LCO_TEST_TOPK=2 run lco.gguf 0 0 0 0 b0_k2.bin 16 2
LCO_TEST_TOPK=2 LCO_TEST_WILLNEED=1 run lco.gguf 0 0 0 0 b0_k2wn.bin 16 2
LCO_TEST_TOPK=2 run lco.gguf 32 1 8 2 s_k2.bin 16 2
LCO_TEST_TOPK=2 run lco.gguf 32 0 0 2 s_k2w0.bin 16 2
if cmp -s b0.bin b0_k2.bin; then bad "top-k 2 changed nothing"; else ok "top-k 2 differs from the file's top-4"; fi
same plain_k2.bin b0_k2.bin "LCO top-k 2 (runtime) == ordinary GGUF top-k 2 (load override)"
same b0_k2.bin b0_k2wn.bin "LCO top-k 2 bank 0 + WILLNEED == bank 0"
same b0_k2.bin s_k2.bin "LCO top-k 2 bank 32 + predictor window 8 K 2 == bank 0"
same b0_k2.bin s_k2w0.bin "LCO top-k 2 bank 32 window 0 == bank 0"

# load / cancel / unload / reload: no leaked fds or threads
for b in 32 0; do
  if "$T" cycle lco.gguf "$b" "$([ $b -gt 0 ] && echo 1 || echo 0)" 4 > cycle.txt 2>/dev/null; then ok "load/cancel/unload x4 (bank $b): $(tail -1 cycle.txt)"; else bad "cycle bank $b: $(tail -2 cycle.txt | tr '\n' ' ')"; fi
done

# refusals: error, not crash
for f in unknown_requires bad_version bad_json bad_stride stride_unaligned oob_offset family_misaligned count_mismatch \
         nff_mismatch missing_carrier unknown_family bad_alignment no_layout carrier_not_i8 truncated; do
  for b in 32 0; do
    if "$T" fail "$f.gguf" "$b" >/dev/null 2>"$W/last.err"; then ok "refused: $f (bank $b): $(grep -o 'LES[^\n]*\|tensor .* not within[^\n]*' "$W/last.err" | head -1 | cut -c1-90)"; else bad "refused: $f (bank $b)"; fi
  done
done
"$T" fail plain.gguf 32 >/dev/null 2>&1 && ok "refused: slot bank on a file without les.moe.layout" || bad "plain + bank accepted"
"$T" fail lco.gguf 0 1 >/dev/null 2>&1 && ok "refused: trained predictor without a slot bank" || bad "predictor without bank accepted"
for f in unknown_requires bad_json oob_offset no_layout; do
  rc=0; "$T" geo "$f.gguf" >/dev/null 2>&1 || rc=$?; [ $rc -eq 12 ] && ok "geometry rejects $f" || bad "geometry $f rc=$rc"
done

# qwen35moe in-place LES (iris_engine manifest) stays bit-exact
"$T" manifest q35.gguf q35.json >/dev/null
"$T" runq q35.gguf - 0 0 0 q_base.bin 16 2 >/dev/null 2>&1
for cfg in "32 0 0 q_s" "32 8 8 q_w8k8" "32 8 4 q_w8k4" "32 16 8 q_w16k8"; do
  set -- $cfg; "$T" runq q35.gguf q35.json "$1" "$2" "$3" "$4.bin" 16 2 >/dev/null 2>&1 || bad "runq $cfg"
  same q_base.bin "$4.bin" "qwen35moe in-place LES bank $1 window=$2 depth=$3 == no LES"
done

if [ -n "$REAL" ]; then
  # official MiniCPM5 LCO file: streamed (+/- trained predictor) == mapped in place; short fixed run
  unset LCO_TEST_NO_REPACK
  P="The capital of France is"
  "$T" run "$REAL" 0   0 0  0  real_b0.bin   8 2 "$P" | tee real_b0.txt
  "$T" run "$REAL" 160 1 16 16 real_s.bin    8 2 "$P" 2>/dev/null | tee real_s.txt
  "$T" run "$REAL" 160 0 16 16 real_snp.bin  8 2 "$P" 2>/dev/null | tee real_snp.txt
  same real_b0.bin real_s.bin  "real LCO bank 160 + trained predictor == bank 0"
  same real_b0.bin real_snp.bin "real LCO bank 160 predictor off == bank 0"
  # vc341: 激活专家数 8, mapped in place + WILLNEED / read-ahead (the path when the file fits in memory) vs streamed.
  # (top-k 16 + WILLNEED needs the file to fit in RAM: on a 7 GB host with the file on a FUSE mount it died with
  # SIGBUS / BUS_ADRERR at a different file offset each run, i.e. a failed page read, so it is not run here)
  LCO_TEST_TOPK=8 LCO_TEST_WILLNEED=1 "$T" run "$REAL" 0 0 0 0 real_k8.bin 8 2 "$P" | tee real_k8.txt
  LCO_TEST_TOPK=8 "$T" run "$REAL" 160 1 16 8 real_k8s.bin 8 2 "$P" 2>/dev/null | tee real_k8s.txt
  same real_k8.bin real_k8s.bin "real LCO top-k 8: bank 160 + predictor == bank 0"
fi

echo "les-lco host tests: $PASS passed, $FAILN failed"
[ "$FAILN" -eq 0 ]
