# ---- JNI contract with libiris_llama.so ----
# Native code calls these by name; they must survive shrinking/obfuscation.
-keep class com.iris.localai.engine.llama.LlamaNative { native <methods>; *; }
-keep class com.iris.localai.knowledge.KbEmbedNative { native <methods>; *; }
-keep interface com.iris.localai.engine.llama.PieceSink { *; }
-keep interface com.iris.localai.engine.llama.LoadProgressListener { *; }
-keepclassmembers class * implements com.iris.localai.engine.llama.PieceSink { boolean onPiece(byte[]); }
-keepclassmembers class * implements com.iris.localai.engine.llama.LoadProgressListener { boolean onProgress(float); }

# ---- sherpa-onnx: JNI reflects on its Kotlin config classes' fields ----
-keep class com.k2fsa.sherpa.onnx.** { *; }

# ---- LiteRT-LM ----
# LiteRT-LM: JNI calls back into Kotlin classes by name; tool/JSON layers use reflection + Gson.
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-keep class com.google.gson.** { *; }
-dontwarn com.google.gson.**
-dontwarn javax.annotation.**
-dontwarn com.google.auto.value.**

# ---- kotlinx.serialization ----
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class com.iris.localai.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.iris.localai.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# sherpa-onnx TTS callback: JNI resolves invoke([F)Ljava/lang/Integer; by name
-keep class com.iris.localai.voice.TtsChunkCallback { *; }
-keep class com.iris.localai.voice.ZonosChunk { *; }
-keep interface com.iris.localai.voice.ZonosSink { *; }
-keep class com.iris.localai.voice.ZonosNative { *; }

# ---- JNI contract with libiris_mnn.so (full flavour) ----
-keep class com.iris.localai.engine.mnn.MnnNative { native <methods>; *; }
-keep interface com.iris.localai.engine.mnn.MnnPieceSink { *; }
-keepclassmembers class * implements com.iris.localai.engine.mnn.MnnPieceSink { boolean onPiece(byte[]); }

# commons-compress: only the bzip2 + tar readers are used; optional codecs reference absent classes.
-dontwarn org.apache.commons.compress.**
-dontwarn org.brotli.**
-dontwarn org.tukaani.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.objectweb.asm.**

# 1.13.0: verbose/debug logs are dropped from release (info+ stay for logcat diagnostics).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}

# ---- 2.2.0: Qualcomm GenieX (full flavour) ----
# libnpu_jni.so (downloaded at runtime) binds Java_com_geniex_sdk_* by name and reads/creates the
# bean classes' fields and constructors by name (LlmCreateInput, ModelConfig, GenerationConfig,
# SamplerConfig, ChatMessage, LlmGenerateResult, ProfilingData, LLMTokenCallback.onToken …).
-keep class com.geniex.sdk.** { *; }
-keep interface com.geniex.sdk.** { *; }
-dontwarn com.geniex.sdk.**
# Vlm.extractMediaPaths returns a kotlin.Pair built in native code.
-keep class kotlin.Pair { <init>(...); *; }


# 2.3.0 ③ 本地翻译: JNI entry points of libiris_bergamot.so
-keep class com.iris.localai.translate.BergamotNative { native <methods>; *; }
# 2.6.5: Edge0 (libiris_edge0.so) JNI + its stream callback (called by name from native code).
-keep class com.iris.localai.engine.edge0.Edge0Native { native <methods>; *; }
-keep interface com.iris.localai.engine.edge0.Edge0Native$Events { *; }
-keepclassmembers class * implements com.iris.localai.engine.edge0.Edge0Native$Events { void onEvent(int, int, byte[]); }

# 3.1 PdfBox-Android: fonts / filters are looked up by name; JPEG2000 and BouncyCastle are optional.
-keep class com.tom_roush.** { *; }
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn com.tom_roush.**
