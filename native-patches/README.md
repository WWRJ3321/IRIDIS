# native-patches

对 llama.cpp（b12939 = 0df4073，3.2.5 起；此前 v1.1.0 = 1715275、bee2332 / b12099；编译脚本 LLAMA_DIR）的本地补丁，编译原生库前在 llama.cpp 目录 `git apply <patch>`。

- `llama-mmap-prefetch.patch`（2.5.1）：新增 `llama_set_mmap_prefetch(bool)`（全局开关，默认 true，`LLAMA_HAS_MMAP_PREFETCH` 宏标识）。false 时加载 `init_mappings(false)`（无 MAP_POPULATE / WILLNEED），整文件 `posix_fadvise` 与 `posix_madvise` 均为 RANDOM，供 MoE「专家按需加载」使用；iris_engine.cpp 在加载前设置、加载后复位为 true。
- `llama-les.patch`（2.5.4）：LES 前瞻专家调度，移植自 OpenBMB/llama.cpp-omni a64932e（MIT，`src/llama-moe-slot.*`、`src/llama-moe-experts.*`、`tools/moe/*`）。相对 bee2332 的完整 diff（先打本补丁，再打 `llama-mmap-prefetch.patch`）。IRIDIS 改动：① CPU 用 `ggml_backend_cpu_buffer_type_alloc_only()`（CPU_LES，不被 mmap 包住）放专家槽位；② 图把阶段（prefill / decode 窗口）传给槽位运行时，修复 prefill 末层只剩输出行时按行数误判阶段、读错专家的问题；③ 支持「原地 manifest」（直接指向原 GGUF，stride = 每专家字节，按家族逐段读），手机上不必另存专家文件；④ Linux/Android 无 F_NOCACHE，改 posix_fadvise。主机 aarch64 用随机小 qwen35moe 模型验证：开关 LES、解码窗口、前瞻预取、A2 拆分、剥离 GGUF、原地 manifest 的 logits 与基线逐位一致。

- 3.1.5 rebase 到 v1.1.0：上游删除了 `cparams.warmup` / `llama_set_warmup`、`llama_path_max`，build_moe_ffn 改为 `build_experts(cur, ids, mm_ids, cached)` 并自带 MoE cache、权重 scale 改由 `model.get_w_scale()` 自动套用。LES 随之调整：LES 层用槽位 id 作 `mm_ids`（bias / scale 仍按专家 id），跳过上游 MoE cache；A2 拆分条件里的 per-expert scale 改查 `get_w_scale`；`n_expert_used` 运行时覆盖保留（去掉 warmup 分支）；qwen35moe 不再传 scale 参数。

- `llama-mmap-prefetch.patch`（3.2.5 vc335 / vc336 扩充）：`llama_set_mmap_experts(bool)`（专家张量经 CPU buft override 留在文件映射、不 repack）、`ggml_cpu_set_moe_willneed(bool)`（MUL_MAT_ID 分组后对选中专家 madvise WILLNEED）；vc336 加 `llama_set_moe_prefetch(bool)` / `llama_moe_prefetch_stats()`：build_moe_ffn 在专家矩阵乘之前插入只读的 GGML_OP_CUSTOM 节点（llama_moe_prefetch_op，src/llama-mmap.cpp），把本层选中专家的全部专家张量、以及用下一层路由器预测的下一层 top-k 专家排进队列，由后台线程 madvise(WILLNEED)。三者默认关，只在 iris_engine 的中间模式开。

- 3.2.5 rebase 到 b12939（0df4073，含 b12847 的 MiniCPM5 MoE）：`llama-mmap-prefetch.patch` 原样可用；`llama-les.patch` 三处冲突按「两边都留」合并——`llama_model` 新增的 `get_yarn_attn_factor` 与 LES 成员并存；`done_getting_tensors` 先跑上游新加的「FP8 / NVFP4 权重必须有 .scale」检查（跳过 LES 合成的槽位视图），再扣除合成张量计数。上游删了 `llama_model::get_w_scale`，A2 拆分条件改用 `llm_graph_context::get_weight_scale()`。LES 仍只对 qwen35moe 生效（minicpm5_moe 按普通 MoE 加载）。

- `ggml-sched-host-overlap.patch`（3.2.5 vc338，最后打）：上游 PR #33496（issue #32994）原样移植，只改 `ggml/src/ggml-backend.cpp`。`ggml_backend_sched_prefetch_inputs` 提前把下一段的输入拷到主机副本时，若该副本的内存与当前分段正在读写的 host 张量重叠（ggml-alloc 按下一段起点分配，可能复用当前段还在用的内存），就不提前拷。HTP 与 CPU 分段交替（NPU + 专家按需加载，专家在 CPU）时，旧行为会覆盖 HTP 还在读的 host buffer 输入，输出乱码。另导出一个标记 `ggml_iris_sched_overlap_fix`（字符串 `iris-sched-host-overlap-pr33496`），native.yml 在编完后用 `llvm-nm -D` 核对 libiris_lhtp.so 已含此修复。
