#!/usr/bin/env bash
# 本机（aarch64 Linux，带 i8mm）编一个 glibc 版 libiris_arke.so 给 JVM 单元测试 / 实测用。不进 APK。
# Usage: ZIG=/workspace/tools/zig/ziglang/zig JAVA_HOME=... bash host-build.sh OUT_DIR
set -eu
cd "$(dirname "$0")"
OUT=${1:-/tmp/arke-host}; mkdir -p "$OUT"
Z=${ZIG:-zig}
J=${JAVA_HOME:?}
$Z c++ -c -O3 -std=c++17 -target aarch64-linux-gnu -mcpu=cortex_a76+fp16fml+i8mm+v8_6a -fno-math-errno -fPIC -fvisibility=hidden -DSX_APP_CACHE spark.cpp -o "$OUT/spark.o"
$Z c++ -c -O2 -std=c++17 -target aarch64-linux-gnu -fPIC -fvisibility=hidden -I"$J/include" -I"$J/include/linux" arke_jni.cpp -o "$OUT/arke_jni.o"
$Z c++ -shared -target aarch64-linux-gnu -Wl,--version-script=exports.map "$OUT/spark.o" "$OUT/arke_jni.o" -o "$OUT/libiris_arke.so" -lpthread
echo "OK $OUT/libiris_arke.so"
