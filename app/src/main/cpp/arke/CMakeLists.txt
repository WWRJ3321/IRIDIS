# 4.0.0 Beta5：ARKE Spark 实验性引擎（RJ 自研，只跑 Spark X2.6 / spark2_5 的 Q4_0）作为单独的 libiris_arke.so。
# spark.cpp 用 armv8.6-a + i8mm 编译；arke_jni.cpp 用基础 ARMv8-A，先查 CPU 能力再碰引擎。
# 除 JNI 入口外全部隐藏（版本脚本 + -fvisibility=hidden），不会和 libiris_llama.so 的同名符号打架。
cmake_minimum_required(VERSION 3.22)
project(iris_arke LANGUAGES CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)
add_library(iris_arke_core OBJECT spark.cpp)
target_compile_definitions(iris_arke_core PRIVATE SX_APP_CACHE)
target_compile_options(iris_arke_core PRIVATE -O3 -march=armv8.6-a+fp16+fp16fml+dotprod+i8mm -fno-math-errno)
add_library(iris_arke SHARED arke_jni.cpp $<TARGET_OBJECTS:iris_arke_core>)
target_compile_options(iris_arke PRIVATE -O2)
target_link_libraries(iris_arke PRIVATE log)
target_link_options(iris_arke PRIVATE
  "-Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/exports.map"
  "-Wl,-Bsymbolic" "-Wl,--gc-sections" "-Wl,-z,max-page-size=16384" "-static-libstdc++")
