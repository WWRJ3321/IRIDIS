// IRIS LocalAI — 3.2.0 JNI for ZONOS3 语音合成 (com.iris.localai.voice.ZonosNative). See iris_tts.h.
// Lives in libiris_llama only (built with IRIS_MTMD); text and paths cross as UTF-8 bytes.
#include <jni.h>
#include <android/log.h>

#include <string>
#include <vector>

#include "iris_tts.h"

#define TTS_JNI(n) Java_com_iris_localai_voice_ZonosNative_##n
#define TTS_TAG "IrisTts"

namespace {
std::string bytes_to_string(JNIEnv *env, jbyteArray a) {
    if (!a) return {};
    const jsize n = env->GetArrayLength(a);
    std::string s((size_t) n, '\0');
    if (n > 0) env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte *>(&s[0]));
    return s;
}
} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
TTS_JNI(nativeTtsLoad)(JNIEnv *env, jclass, jbyteArray lm, jbyteArray mmproj, jint threads) {
    std::string err;
    iris::Tts *t = iris::tts_load(bytes_to_string(env, lm), bytes_to_string(env, mmproj), threads, err);
    if (!t) __android_log_print(ANDROID_LOG_WARN, TTS_TAG, "load: %s", err.c_str());
    return reinterpret_cast<jlong>(t);
}

JNIEXPORT jint JNICALL
TTS_JNI(nativeTtsSampleRate)(JNIEnv *, jclass, jlong h) {
    return iris::tts_sample_rate(reinterpret_cast<iris::Tts *>(h));
}

JNIEXPORT jobjectArray JNICALL
TTS_JNI(nativeTtsVoices)(JNIEnv *env, jclass, jlong h) {
    auto *t = reinterpret_cast<iris::Tts *>(h);
    const int n = t ? iris::tts_n_voices(t) : 0;
    jclass str = env->FindClass("java/lang/String");
    jobjectArray out = env->NewObjectArray(n, str, nullptr);
    for (int i = 0; out && i < n; i++) {
        const char *name = iris::tts_voice_name(t, i);
        jstring s = env->NewStringUTF(name ? name : "");
        env->SetObjectArrayElement(out, i, s);
        env->DeleteLocalRef(s);
    }
    return out;
}

/** [sink] has `boolean onAudio(float[])`; returning false stops. */
JNIEXPORT jboolean JNICALL
TTS_JNI(nativeTtsSpeak)(JNIEnv *env, jclass, jlong h, jbyteArray text, jint voice, jbyteArray speakerWav,
                        jfloat speed, jint seed, jobject sink) {
    auto *t = reinterpret_cast<iris::Tts *>(h);
    if (!t || !sink) return JNI_FALSE;
    jclass cls = env->GetObjectClass(sink);
    jmethodID on_audio = env->GetMethodID(cls, "onAudio", "([F)Z");
    if (!on_audio) return JNI_FALSE;
    std::string err;
    const bool ok = iris::tts_speak(t, bytes_to_string(env, text), voice, bytes_to_string(env, speakerWav), speed,
                                    (unsigned) seed, [&](const float *pcm, size_t n) -> bool {
        jfloatArray a = env->NewFloatArray((jsize) n);
        if (!a) return false;
        env->SetFloatArrayRegion(a, 0, (jsize) n, pcm);
        const jboolean keep = env->CallBooleanMethod(sink, on_audio, a);
        env->DeleteLocalRef(a);
        if (env->ExceptionCheck()) { env->ExceptionClear(); return false; }
        return keep == JNI_TRUE;
    }, err);
    if (!ok) __android_log_print(ANDROID_LOG_WARN, TTS_TAG, "speak: %s", err.c_str());
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
TTS_JNI(nativeTtsCancel)(JNIEnv *, jclass, jlong h) {
    iris::tts_cancel(reinterpret_cast<iris::Tts *>(h));
}

JNIEXPORT void JNICALL
TTS_JNI(nativeTtsFree)(JNIEnv *, jclass, jlong h) {
    iris::tts_free(reinterpret_cast<iris::Tts *>(h));
}

} // extern "C"
