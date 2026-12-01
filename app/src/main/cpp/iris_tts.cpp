// IRIS LocalAI — 3.2.0 ZONOS3 语音合成. See iris_tts.h.
// Same pipeline as llama.cpp tools/tts/tts.cpp, streamed (inp.stream) and without libcommon:
// the zonos3 pipeline samples its own audio codes and ignores the backbone token.
#include "iris_tts.h"
#include "iris_embed.h" // backend_init_once()

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"
#include "mtmd.h"
#include "mtmd-helper.h"

namespace iris {

struct Tts {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    mtmd_context *mctx = nullptr;
    mtmd_helper_gen_audio *gen = nullptr;
    int sample_rate = 0;
    int channels = 1;
    std::atomic<bool> cancel{false};
    std::mutex mu;
};

namespace {

constexpr int kCtx = 2048; // prompt + frames of one sentence (15 frames/s → ~2 min)

void free_parts(Tts *t) {
    if (t->gen) mtmd_helper_gen_audio_free(t->gen);
    if (t->mctx) mtmd_free(t->mctx);
    if (t->ctx) llama_free(t->ctx);
    if (t->model) llama_model_free(t->model);
    t->gen = nullptr; t->mctx = nullptr; t->ctx = nullptr; t->model = nullptr;
}

// interleaved F32 → mono
void deliver(const Tts *t, const char *data, size_t len, std::vector<float> &mono) {
    const size_t n = len / sizeof(float);
    const float *f = reinterpret_cast<const float *>(data);
    const int ch = std::max(1, t->channels);
    mono.resize(n / ch);
    for (size_t i = 0; i < mono.size(); i++) {
        float s = 0.0f;
        for (int c = 0; c < ch; c++) s += f[i * ch + c];
        mono[i] = s / (float) ch;
    }
}

} // namespace

Tts *tts_load(const std::string &lm, const std::string &mmproj, int threads, std::string &error) {
    backend_init_once();
    auto *t = new Tts();
    llama_model_params mp = llama_model_default_params();
    static ggml_backend_dev_t no_devices[1] = {nullptr}; // CPU only, like the embedder
    mp.devices = no_devices;
    mp.n_gpu_layers = 0;
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;
    t->model = llama_model_load_from_file(lm.c_str(), mp);
    if (!t->model) { error = "TTS model load failed"; delete t; return nullptr; }

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = kCtx;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_seq_max = 1;
    const int n = std::max(1, threads);
    cp.n_threads = n;
    cp.n_threads_batch = n;
    cp.embeddings = true; // the audio head reads the backbone hidden states
    cp.no_perf = true;
    t->ctx = llama_init_from_model(t->model, cp);
    if (!t->ctx) { error = "TTS context init failed"; free_parts(t); delete t; return nullptr; }

    mtmd_context_params mtp = mtmd_context_params_default();
    mtp.use_gpu = false;
    mtp.n_threads = n;
    mtp.print_timings = false;
    t->mctx = mtmd_init_from_file(mmproj.c_str(), t->model, mtp);
    if (!t->mctx) { error = "TTS mmproj load failed"; free_parts(t); delete t; return nullptr; }
    const mtmd_gen_audio_info info = mtmd_gen_audio_get_info(t->mctx);
    if (info.type == MTMD_GEN_AUDIO_TYPE_NONE) { error = "mmproj cannot generate audio"; free_parts(t); delete t; return nullptr; }
    t->sample_rate = info.sample_rate > 0 ? info.sample_rate : mtmd_get_audio_sample_rate(t->mctx);
    t->channels = info.n_channels > 0 ? info.n_channels : 1;
    t->gen = mtmd_helper_gen_audio_init(t->ctx, t->mctx);
    if (!t->gen) { error = "the context cannot run this model's audio generation"; free_parts(t); delete t; return nullptr; }
    return t;
}

int tts_sample_rate(const Tts *t) { return t ? t->sample_rate : 0; }

int tts_n_voices(const Tts *t) { return t ? mtmd_gen_audio_get_info(t->mctx).n_voices : 0; }

const char *tts_voice_name(const Tts *t, int idx) { return t ? mtmd_gen_audio_voice_name(t->mctx, idx) : nullptr; }

void tts_cancel(Tts *t) { if (t) t->cancel.store(true); }

bool tts_speak(Tts *t, const std::string &text, int voice, const std::string &speaker_wav, float speed,
               unsigned seed, const std::function<bool(const float *, size_t)> &on_audio, std::string &error) {
    if (!t) { error = "not loaded"; return false; }
    std::lock_guard<std::mutex> lock(t->mu);
    t->cancel.store(false);

    mtmd_bitmap *spk = nullptr;
    if (!speaker_wav.empty()) {
        spk = mtmd_helper_bitmap_init_from_file(t->mctx, speaker_wav.c_str(), false, mtmd_helper_init_opt_default()).bitmap;
        if (!spk) { error = "cannot read the reference audio"; return false; }
    } else {
        const char *name = mtmd_gen_audio_voice_name(t->mctx, std::max(0, voice));
        if (!name) name = mtmd_gen_audio_voice_name(t->mctx, 0);
        if (name) spk = mtmd_gen_audio_get_voice(t->mctx, name);
    }

    mtmd_helper_gen_audio_reset(t->gen);
    mtmd_helper_gen_audio_inp inp = mtmd_helper_gen_audio_inp_default();
    inp.stream = true;
    inp.out_type = MTMD_HELPER_GEN_AUDIO_OUTTYPE_PCM;
    inp.seq_id = 0;
    inp.prompt = text.c_str();
    inp.prompt_len = text.size();
    inp.speaker_ref = spk;
    inp.seed = seed;
    if (speed > 0.0f && std::abs(speed - 1.0f) > 0.01f) inp.speed = speed;

    bool ok = true;
    const int rc = mtmd_helper_gen_audio_set_input(t->gen, &inp);
    if (rc != 0) { error = rc == 2 ? "input not supported by the model" : "set_input failed"; ok = false; }
    while (ok) {
        const int32_t left = mtmd_helper_gen_audio_step_prompt(t->gen, llama_n_batch(t->ctx));
        if (left < 0) { error = "prompt processing failed"; ok = false; }
        if (left <= 0) break;
    }

    std::vector<float> mono;
    auto pump = [&]() -> bool {
        int32_t sr = 0; const char *data = nullptr; size_t len = 0; int64_t ns = 0;
        if (mtmd_helper_gen_audio_get_output(t->gen, &sr, &data, &len, &ns) != 0) { error = "get_output failed"; return false; }
        if (len == 0) return true;
        deliver(t, data, len, mono);
        return mono.empty() || on_audio(mono.data(), mono.size());
    };

    if (ok) {
        const int max_frames = std::max(1, mtmd_helper_gen_audio_max_frames(t->gen) > 0 ? mtmd_helper_gen_audio_max_frames(t->gen) : kCtx);
        const float *h = llama_get_embeddings_ith(t->ctx, -1);
        bool stop = false;
        bool keep = true;
        for (int f = 0; !stop && keep && f < max_frames && !t->cancel.load(); f++) {
            const float *next = nullptr;
            if (mtmd_helper_gen_audio_step_gen(t->gen, LLAMA_TOKEN_NULL, h, &next, &stop) != 0) {
                error = "step_gen failed"; ok = false; break;
            }
            if (!next) break;
            h = next;
            keep = pump();
            if (!keep && !error.empty()) ok = false;
        }
        if (ok && keep && !t->cancel.load()) {
            if (mtmd_helper_gen_audio_flush(t->gen) != 0) { error = "flush failed"; ok = false; }
            else if (!pump() && !error.empty()) ok = false;
        }
    }
    mtmd_helper_gen_audio_reset(t->gen);
    if (spk) mtmd_bitmap_free(spk);
    return ok;
}

void tts_free(Tts *t) {
    if (!t) return;
    { std::lock_guard<std::mutex> lock(t->mu); free_parts(t); }
    delete t;
}

} // namespace iris
