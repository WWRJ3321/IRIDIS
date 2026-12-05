// 3.2.5 vc340: host checks for the MiniCPM5 LCO / LES port (native-patches/llama-les-lco.patch).
// Links libllama only (no iris_engine, no Android). Driven by scripts/les-lco-host-test.sh.
//
//   les_lco_host_test run  <model> <bank> <predictor 0|1> <window> <depth> <out.bin> [n_gen] [threads] [prompt]
//       loads the model (bank 0 = experts mapped in place / ordinary file; bank > 0 = LES slot bank),
//       prefills the prompt, decodes n_gen tokens greedily and writes every token id and every
//       logits row to out.bin, so two runs compare byte for byte with cmp.
//   les_lco_host_test fail <model> <bank> [predictor 0|1]
//       the load must be refused (nullptr), not crash; exit 0 when it is.
//   les_lco_host_test geo  <model>
//       prints llama_moe_experts_geometry_from_file's result code / geometry / error.
//   les_lco_host_test manifest <model> <out.json>
//       writes the in-place experts manifest iris_engine.cpp writes for qwen35moe (same format).
//   les_lco_host_test runq <model> <manifest|-> <bank> <window> <depth> <out.bin> [n_gen] [threads]
//       like run, with an experts manifest (qwen35moe in-place LES) or none ("-").
// vc341 env for run: LCO_TEST_TOPK=n sets the runtime top-k on the context (llama_set_n_expert_used,
// what iris_engine does for 激活专家数 on an LCO file); LCO_TEST_KVTOPK=n overrides <arch>.expert_used_count
// at load (what iris_engine does for an ordinary GGUF); LCO_TEST_WILLNEED=1 turns on the expert WILLNEED and
// read-ahead (中间模式 / LCO mapped in place). Decode speed goes to stderr ("decode: x tok/s").
#include "llama.h"
#include "gguf.h"
#include "ggml.h"
#include "ggml-cpu.h"
#include <chrono>

#include <cctype>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>
#include <dirent.h>

static void quiet_log(enum ggml_log_level level, const char * text, void *) {
    if (level >= GGML_LOG_LEVEL_WARN || getenv("LCO_TEST_VERBOSE")) {
        fputs(text, stderr);
    }
}

static void set_les_env(int window, int depth) {
    setenv("LLAMA_MOE_DECODE_WINDOW", std::to_string(window).c_str(), 1);
    setenv("LLAMA_MOE_LOOKAHEAD_PREFETCH", depth > 0 ? "1" : "0", 1);
    setenv("LLAMA_MOE_LOOKAHEAD_PREFETCH_DEPTH", std::to_string(depth).c_str(), 1);
}

static int generate(llama_model * m, const char * out, int n_gen, int threads, const std::string & prompt) {
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = 512;
    cp.n_batch = 64;
    cp.n_ubatch = getenv("LCO_TEST_UBATCH") ? atoi(getenv("LCO_TEST_UBATCH")) : 64;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    llama_context * c = llama_init_from_model(m, cp);
    if (!c) {
        fprintf(stderr, "context failed\n");
        return 3;
    }
    if (getenv("LCO_TEST_TOPK")) {
        llama_set_n_expert_used(c, atoi(getenv("LCO_TEST_TOPK")));
    }
    const llama_vocab * v = llama_model_get_vocab(m);
    const int nv = llama_vocab_n_tokens(v);
    std::vector<llama_token> toks(prompt.size() + 16);
    const int n = llama_tokenize(v, prompt.c_str(), (int) prompt.size(), toks.data(), (int) toks.size(), true, false);
    if (n <= 0) {
        fprintf(stderr, "tokenize failed\n");
        return 4;
    }
    toks.resize(n);
    FILE * f = fopen(out, "wb");
    if (!f) {
        return 5;
    }
    int rc = 0;
    if (llama_decode(c, llama_batch_get_one(toks.data(), (int) toks.size()))) {
        rc = 6;
    }
    std::string text;
    const auto t0 = std::chrono::steady_clock::now();
    for (int i = 0; rc == 0 && i < n_gen; ++i) {
        const float * lg = llama_get_logits_ith(c, -1);
        fwrite(lg, sizeof(float), nv, f);
        llama_token best = 0;
        for (int k = 1; k < nv; ++k) {
            if (lg[k] > lg[best]) {
                best = k;
            }
        }
        fwrite(&best, sizeof(best), 1, f);
        char piece[256];
        const int pn = llama_token_to_piece(v, best, piece, sizeof(piece), 0, true);
        if (pn > 0) {
            text.append(piece, pn);
        }
        if (llama_decode(c, llama_batch_get_one(&best, 1))) {
            rc = 7;
        }
    }
    fclose(f);
    const double secs = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
    fprintf(stderr, "decode: %d tokens in %.2f s = %.2f tok/s\n", n_gen, secs, secs > 0 ? n_gen / secs : 0.0);
    if (getenv("LCO_TEST_WILLNEED")) {
        uint64_t st[LLAMA_MOE_PREFETCH_N_STATS] = {};
        llama_moe_prefetch_stats(st, LLAMA_MOE_PREFETCH_N_STATS, true);
        fprintf(stderr, "prefetch: predicted %llu/%llu over %llu layer-steps, queued %.1f MB\n",
                (unsigned long long) st[2], (unsigned long long) st[1], (unsigned long long) st[0], st[3] / 1e6);
    }
    printf("gen[%d]: %s\n", rc, text.c_str());
    llama_free(c);
    return rc;
}

static int write_manifest(const char * path, const char * out) {
    // same in-place manifest as iris_engine.cpp les_write_manifest (qwen35moe, one-file GGUF)
    gguf_init_params gp{true, nullptr};
    gguf_context * g = gguf_init_from_file(path, gp);
    if (!g) {
        return 2;
    }
    const std::string arch = gguf_get_val_str(g, gguf_find_key(g, "general.architecture"));
    auto geti = [&](const std::string & k) -> long long {
        const int64_t id = gguf_find_key(g, k.c_str());
        return id < 0 ? 0 : (long long) gguf_get_val_u32(g, id);
    };
    const long long n_expert = geti(arch + ".expert_count");
    const long long n_used = geti(arch + ".expert_used_count");
    const size_t data_off = gguf_get_data_offset(g);
    std::string entries;
    int ne = 0;
    for (int64_t i = 0; i < gguf_get_n_tensors(g); i++) {
        const std::string name = gguf_get_tensor_name(g, i);
        int layer = -1;
        char fam[64] = {0};
        if (sscanf(name.c_str(), "blk.%d.%63[^.].weight", &layer, fam) != 2) continue;
        const std::string family(fam);
        if (family != "ffn_gate_exps" && family != "ffn_up_exps" && family != "ffn_down_exps" && family != "ffn_gate_up_exps") continue;
        const size_t nbytes = gguf_get_tensor_size(g, i);
        const size_t bpe = nbytes / (size_t) n_expert;
        std::string tname = ggml_type_name(gguf_get_tensor_type(g, i));
        for (auto & ch : tname) ch = (char) tolower((unsigned char) ch);
        char buf[1024];
        snprintf(buf, sizeof(buf),
                 "%s{\"layer\":%d,\"tensor_family\":\"%s\",\"tensor_name\":\"%s\",\"quant_type\":\"%s\","
                 "\"repacked_file\":\"%s\",\"repacked_offset\":%zu,\"exact_byte_length\":%zu,"
                 "\"bytes_per_expert\":%zu,\"expert_stride\":%zu,\"expert_count\":%lld}",
                 ne ? "," : "", layer, family.c_str(), name.c_str(), tname.c_str(), path,
                 data_off + gguf_get_tensor_offset(g, i), nbytes, bpe, bpe, n_expert);
        entries += buf;
        ne++;
    }
    gguf_free(g);
    FILE * f = fopen(out, "wb");
    fprintf(f, "{\"schema_version\":1,\"experts_kind\":\"omni_moe_gguf\",\"layout\":\"layer_major_expert\","
               "\"model\":{\"arch\":\"%s\",\"expert_count\":%lld,\"expert_used_count\":%lld},\"entries\":[%s]}",
            arch.c_str(), n_expert, n_used, entries.c_str());
    fclose(f);
    printf("manifest: %d entries\n", ne);
    return ne > 0 ? 0 : 3;
}

static int count_dir(const char * path) {
    DIR * d = opendir(path);
    if (!d) return -1;
    int n = 0;
    while (readdir(d)) n++;
    closedir(d);
    return n;
}

static int g_abort_after = -1;
static bool abort_cb(void *) {
    return g_abort_after >= 0 && --g_abort_after < 0;
}

// load -> decode (cancelled mid-graph on odd rounds) -> decode one token -> free, n times;
// the process must end with the same open files and threads it started with
static int cycle(const char * path, int bank, int pred, int rounds) {
    const int fd0 = count_dir("/proc/self/fd"), th0 = count_dir("/proc/self/task");
    for (int r = 0; r < rounds; ++r) {
        llama_model_params mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        mp.load_mode = LLAMA_LOAD_MODE_MMAP;
        mp.moe_slot_bank = bank;
        mp.moe_expert_predictor = pred != 0;
        set_les_env(bank > 0 ? 8 : 0, bank > 0 ? 4 : 0);
        llama_model * m = llama_model_load_from_file(path, mp);
        if (!m) return 2;
        llama_context_params cp = llama_context_default_params();
        cp.n_ctx = 256; cp.n_batch = 64; cp.n_ubatch = 64; cp.n_threads = 2; cp.n_threads_batch = 2;
        cp.abort_callback = abort_cb;
        llama_context * c = llama_init_from_model(m, cp);
        if (!c) return 3;
        std::vector<llama_token> t = {464, 2068, 7586, 21831, 18045, 625, 262, 16931};
        g_abort_after = (r & 1) ? 40 : -1;   // odd rounds: cancel inside the prefill graph
        const int rc1 = llama_decode(c, llama_batch_get_one(t.data(), (int) t.size()));
        g_abort_after = -1;
        llama_memory_clear(llama_get_memory(c), true);
        const int rc2 = llama_decode(c, llama_batch_get_one(t.data(), (int) t.size()));
        llama_token one = 13;
        const int rc3 = llama_decode(c, llama_batch_get_one(&one, 1));
        printf("round %d: prefill rc=%d (cancel=%d) retry rc=%d decode rc=%d\n", r, rc1, r & 1, rc2, rc3);
        llama_free(c);
        llama_model_free(m);
        if (rc2 != 0 || rc3 != 0) return 4;
    }
    const int fd1 = count_dir("/proc/self/fd"), th1 = count_dir("/proc/self/task");
    printf("fds %d -> %d, threads %d -> %d\n", fd0, fd1, th0, th1);
    return (fd1 == fd0 && th1 == th0) ? 0 : 5;
}

int main(int argc, char ** argv) {
    if (argc < 3) {
        fprintf(stderr, "usage: see the header comment\n");
        return 1;
    }
    llama_log_set(quiet_log, nullptr);
    llama_backend_init();
    const std::string mode = argv[1];
    const char * path = argv[2];

    if (mode == "geo") {
        llama_moe_experts_geometry geo{};
        char err[512] = {0};
        const int rc = llama_moe_experts_geometry_from_file(path, &geo, err, sizeof(err));
        printf("geo rc=%d layers=%d experts=%d used=%d slot=%zu experts_bytes=%zu predictor=%d err=%s marker=%s\n",
               rc, geo.n_layer, geo.n_expert, geo.n_expert_used, geo.bytes_per_slot, geo.bytes_experts,
               geo.has_predictor, err, llama_iris_les_lco_marker());
        return rc == 0 ? 0 : (rc == -1 ? 10 : (rc == -2 ? 11 : 12));
    }
    if (mode == "cycle" && argc >= 6) {
        return cycle(path, atoi(argv[3]), atoi(argv[4]), atoi(argv[5]));
    }
    if (mode == "manifest" && argc >= 4) {
        return write_manifest(path, argv[3]);
    }

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;
    // repacked (extra) CPU buffers change kernels for resident weights only; comparisons that also
    // involve an ordinary file (whose experts would be repacked) turn them off
    mp.use_extra_bufts = getenv("LCO_TEST_NO_REPACK") == nullptr;

    if (mode == "fail") {
        mp.moe_slot_bank = argc > 3 ? atoi(argv[3]) : 0;
        mp.moe_expert_predictor = argc > 4 && atoi(argv[4]) != 0;
        set_les_env(0, 0);
        llama_model * m = llama_model_load_from_file(path, mp);
        if (m) {
            fprintf(stderr, "FAIL: corrupt model was accepted\n");
            llama_model_free(m);
            return 1;
        }
        printf("refused (ok)\n");
        return 0;
    }

    if (mode == "run" && argc >= 8) {
        llama_model_kv_override kvo[2];
        memset(kvo, 0, sizeof(kvo));
        if (getenv("LCO_TEST_KVTOPK")) {
            gguf_init_params gp{true, nullptr};
            gguf_context * g = gguf_init_from_file(path, gp);
            if (g) {
                const int64_t ka = gguf_find_key(g, "general.architecture");
                if (ka >= 0) {
                    snprintf(kvo[0].key, sizeof(kvo[0].key), "%s.expert_used_count", gguf_get_val_str(g, ka));
                    kvo[0].tag = LLAMA_KV_OVERRIDE_TYPE_INT;
                    kvo[0].val_i64 = atoi(getenv("LCO_TEST_KVTOPK"));
                    mp.kv_overrides = kvo;
                }
                gguf_free(g);
            }
        }
        if (getenv("LCO_TEST_WILLNEED")) {
            ggml_cpu_set_moe_willneed(true);
            llama_set_moe_prefetch(true);
        }
        mp.moe_slot_bank = atoi(argv[3]);
        mp.moe_expert_predictor = atoi(argv[4]) != 0;
        set_les_env(atoi(argv[5]), atoi(argv[6]));
        const int n_gen = argc > 8 ? atoi(argv[8]) : 16;
        const int thr = argc > 9 ? atoi(argv[9]) : 2;
        const std::string prompt = argc > 10 ? argv[10] : "The quick brown fox jumps over the lazy dog. 1 2 3";
        llama_model * m = llama_model_load_from_file(path, mp);
        if (!m) {
            fprintf(stderr, "load failed\n");
            return 2;
        }
        const int rc = generate(m, argv[7], n_gen, thr, prompt);
        llama_model_free(m);
        return rc;
    }

    if (mode == "runq" && argc >= 8) {
        const std::string man = argv[3];
        if (man != "-") {
            mp.moe_experts_path = argv[3];
            mp.moe_slot_bank = atoi(argv[4]);
        }
        set_les_env(atoi(argv[5]), atoi(argv[6]));
        const int n_gen = argc > 8 ? atoi(argv[8]) : 16;
        const int thr = argc > 9 ? atoi(argv[9]) : 2;
        llama_model * m = llama_model_load_from_file(path, mp);
        if (!m) {
            fprintf(stderr, "load failed\n");
            return 2;
        }
        const int rc = generate(m, argv[7], n_gen, thr, "The quick brown fox jumps over the lazy dog. 1 2 3");
        llama_model_free(m);
        return rc;
    }
    fprintf(stderr, "bad arguments\n");
    return 1;
}
