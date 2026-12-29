import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing is read from keystore.properties (not committed). Without it, release builds
// are produced unsigned rather than silently signed with the debug key.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// iris.prebuiltNative=<dir>: skip CMake, package libiris_*.so from <dir>/arm64-v8a (no NDK needed)
val prebuiltNative = (project.findProperty("iris.prebuiltNative") as String?)?.let { rootProject.file(it) }

// 4.0.0：sherpa-onnx AAR 去掉 jni/ 目录后再用（真库走组件下载；APK 里只有 src/main/jniLibs 的几 KB 占位库）。
val sherpaNoJni: File = run {
    val src = file("libs/sherpa-onnx-static-link-onnxruntime-1.13.8.aar")
    val out = layout.buildDirectory.file("sherpa/sherpa-onnx-1.13.8-nojni.aar").get().asFile
    if (src.isFile && (!out.isFile || out.lastModified() < src.lastModified())) {
        out.parentFile.mkdirs()
        ZipFile(src).use { zin ->
            ZipOutputStream(out.outputStream()).use { zout ->
                for (e in zin.entries().toList()) {
                    if (e.name.startsWith("jni/")) continue
                    zout.putNextEntry(ZipEntry(e.name))
                    if (!e.isDirectory) zin.getInputStream(e).use { it.copyTo(zout) }
                    zout.closeEntry()
                }
            }
        }
    }
    out
}

android {
    namespace = "com.iris.localai"
    compileSdk = 36
    buildToolsVersion = "35.0.0"
    // Optional: point at a specific NDK (e.g. an arm64-host NDK) via local.properties `ndk.path`.
    val customNdk = localProps.getProperty("ndk.path")
    if (customNdk != null) {
        ndkPath = customNdk
        ndkVersion = Properties().apply { file("$customNdk/source.properties").inputStream().use { load(it) } }
            .getProperty("Pkg.Revision")
    } else {
        ndkVersion = "27.2.12479018" // r27c, LTS
    }

    defaultConfig {
        applicationId = "com.iridis"
        minSdk = 31
        targetSdk = 35
        versionCode = 4000051
        versionName = "4.0.0 Beta8"

        ndk { abiFilters += "arm64-v8a" }
        if (prebuiltNative == null) externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=c++_static",
                    "-DCMAKE_BUILD_TYPE=Release",
                    "-DIRIS_KLEIDIAI=${(project.findProperty("iris.kleidiai") ?: "ON")}",
                    "-DIRIS_LTO=${(project.findProperty("iris.lto") ?: "ON")}",
                )
            }
        }
    }

    if (prebuiltNative == null) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
            }
        }
    } else {
        sourceSets["main"].jniLibs.srcDir(prebuiltNative)
    }

    // lite (default): GGUF only — the small build.  full: adds Google LiteRT-LM 0.18 (+22 MB native).
    flavorDimensions += "engines"
    productFlavors {
        create("lite") {
            dimension = "engines"
            isDefault = true
            buildConfigField("boolean", "HAS_LITERT", "false")
        }
        create("full") {
            dimension = "engines"
            versionNameSuffix = "-full"
            buildConfigField("boolean", "HAS_LITERT", "true")
            // Third engine: MNN-LLM (taobao-mnn model folders) in libiris_mnn.so.
            if (prebuiltNative == null) externalNativeBuild { cmake { arguments += "-DIRIS_MNN=ON" } }
        }
    }

    // A shared prebuilt directory may also contain the Full-only MNN bridge.
    androidComponents.onVariants(androidComponents.selector().withFlavor("engines" to "lite")) {
        it.packaging.jniLibs.excludes.add("**/libiris_mnn.so")
    }

    // 2.2.15: built-in llama.cpp Hexagon (NPU) runtime, full flavour only, as assets (scripts/build-llama-htp.sh).
    rootProject.file("prebuilt-assets").takeIf { it.isDirectory }?.let { sourceSets["full"].assets.srcDir(it) }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 2.5.0: skip AGP version-control info (extractFullReleaseVersionControlInfo failed: protobuf NoClassDefFound).
            vcsInfo.include = false
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        // 4.0.0：dex 在 APK 里压缩存放（下载体积少约 6 MB，装到手机上大小不变）
        dex { useLegacyPackaging = true }
        jniLibs {
            // Compressed in the APK (≈55% smaller download); extracted once at install time.
            useLegacyPackaging = true
            // 2.2.0: GenieX (geniex-android 0.13.0 since 3.6.2, 0.12.0 since 3.1.4, full flavour) ships 52 native libraries (≈ 92 MB AAR).
            // None go into the APK: the ones this phone needs are downloaded on demand from Maven
            // Central into app storage (GenieXRuntime, 设置 › 模型与后端), like the LiteRT NPU runtime.
            // No name overlaps ours (libiris_llama / libiris_mnn / liblitertlm_jni / sherpa).
            excludes += setOf(
                "**/libnpu_jni.so", "**/libgeniex*.so", "**/libllama.so", "**/libllama-common.so", "**/libmtmd.so",
                "**/libggml*.so", "**/libomp.so", "**/libQnn*.so", "**/libhta_hexagon_runtime_*.so",
                "**/libPlatformValidatorShared.so", "**/libcalculator.so", "**/libCalculator_skel.so",
                // 2.4.0: stable-diffusion.cpp (≈64 MB) is downloaded with the FLUX.2 / Z-Image models (ImageCatalog.SD_LIB).
                "**/libiris_sd.so",
                // 4.0.0：LiteRT-LM 引擎改为组件下载（Components.LITERT）
                "**/liblitertlm_jni.so",
                // 4.0.0 Beta2：LiteRT-LM 0.21 带的 LiteRT 运行库 / GPU 加速器也走组件
                "**/libLiteRt.so", "**/libLiteRtClGlAccelerator.so",
            )
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // 3.1: BouncyCastle (via PdfBox) post-quantum tables (≈4 MB); encrypted PDFs are never read.
            excludes += "org/bouncycastle/pqc/**"
        }
    }

    androidResources {
        // Model/voice files are never compressed in assets.
        noCompress += listOf("onnx", "bin")
        // 4.0.0：骁龙 NPU 运行库（prebuilt-assets/htp）改为组件下载（Components.NPU），不进 APK
        ignoreAssetsPatterns += "<dir>htp"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Tests read sources/assets by repo-relative paths (app/src/main/...), the same way runtests.sh runs them.
        unitTests.all { test ->
            test.workingDir = rootDir
            prebuiltNative?.let { dir ->
                val edge = dir.resolve("arm64-v8a/libiris_edge0.so")
                test.systemProperty("iris.prebuiltNative", dir.absolutePath)
                if (edge.isFile) test.inputs.file(edge)
            }
        }
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        // ProduceStateDoesNotAssignValue: false positive under K2 UAST; every producer assigns `value = withContext(..)`.
        disable += listOf("MissingTranslation", "ProduceStateDoesNotAssignValue")
    }
}

dependencies {
    // AGP 8.7 uses a detached lint classpath. Only its bytecode reader needs
    // Java 25 support for the LiteRT-LM AAR. Keep ASM out of the app runtime.
    components.withModule("com.android.tools.lint:lint") {
        allVariants { withDependencies { add("org.ow2.asm:asm:9.8") } }
    }
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.process)

    implementation(platform(libs.compose.bom))
    implementation(libs.haze)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // Google LiteRT-LM runtime (.litertlm models: Gemma 4, Qwen3.5, …) — full flavour only
    "fullImplementation"(libs.litertlm.android) {
        // litert-api 2.5 brings Lifecycle 2.10 and Compose 1.9 lint checks built for a
        // newer UAST. Use the same Lifecycle runtime as Lite, supplied by runtime-ktx
        // above. LiteRT only references LifecycleOwner and the existing coroutine scope.
        exclude(group = "androidx.lifecycle", module = "lifecycle-runtime")
    }
    // Qualcomm GenieX 0.8.0 (GGUF on Hexagon / AI Hub QAIRT bundles) — full flavour only; classes only (see packaging).
    "fullImplementation"(libs.geniex.android)
    // sherpa-onnx: on-device ASR (SenseVoice), VAD (Silero) and TTS (Kokoro). Fetched by
    // scripts/fetch-deps.sh with a pinned SHA-256. The static-link build folds onnxruntime
    // into one library (≈3 MB smaller than the shared build, one less .so to load).
    // 4.0.0：真库不进 APK（组件下载，Components.VOICE）；这里只用去掉 jni 的类（见 sherpaNoJni），APK 里放占位库。
    implementation(files(sherpaNoJni))

    // .tar.bz2 unpacking (imported sherpa-onnx voice model archives, archive-style voice pack manifests).
    implementation(libs.commons.compress)
    // 3.1: PDF text layer for chat attachments and the knowledge base (PdfBox-Android, Apache-2.0).
    implementation(libs.pdfbox.android)
    // 3.6.0 自带相机（CameraX，Apache-2.0）
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    // 4.0.0：ML Kit 文字识别（GUI 智能体的 OCR 兜底，约 6 MB）已砍。
    // 原来经 ML Kit 间接带进来的 ExifInterface（InAppGallery 读照片方向），改成直接依赖。
    implementation("androidx.exifinterface:exifinterface:1.3.2")

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.sqlite.jdbc)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
