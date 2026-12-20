// 4.0.0 Beta2：LiteRT-LM 0.21 的类文件是 Java 25（class 69），AGP 8.7 自带的 R8 读不了；换成能读的 R8 8.13.25（JDK 17 能跑）。
buildscript {
    repositories { google() }
    dependencies { classpath("com.android.tools:r8:8.13.25") }
}
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
