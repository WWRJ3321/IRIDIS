// IRIS LocalAI — 3.2.0 ZONOS3 语音合成 (llama.cpp zonos3 backbone + mtmd zonos3-gen mmproj).
//
// A separate llama_model + llama_context + mtmd_context, CPU only. Never shares anything with
// iris::Engine (the chat model) or the 知识库 embedder. Audio is streamed out frame window by
// frame window as mono F32 PCM at tts_sample_rate().
#pragma once

#include <functional>
#include <string>

namespace iris {

struct Tts;

/** nullptr on failure ([error] says why). [lm] = ZONOS3 backbone GGUF, [mmproj] = its zonos3-gen mmproj. */
Tts *tts_load(const std::string &lm, const std::string &mmproj, int threads, std::string &error);

int tts_sample_rate(const Tts *t);

/** Preset voices (27 for ZONOS3-Mini); null past the end. */
int tts_n_voices(const Tts *t);
const char *tts_voice_name(const Tts *t, int idx);

/**
 * Speaks [text] with preset voice [voice] (or, when [speaker_wav] is not empty, a clone of that
 * audio file). [on_audio] gets mono PCM chunks; returning false stops early. [speed] 1 = the
 * model's own pace. Thread-safe per instance (serialised).
 */
bool tts_speak(Tts *t, const std::string &text, int voice, const std::string &speaker_wav, float speed,
               unsigned seed, const std::function<bool(const float *, size_t)> &on_audio, std::string &error);

/** Asks a running tts_speak() to stop at its next frame (any thread). */
void tts_cancel(Tts *t);

void tts_free(Tts *t);

} // namespace iris
