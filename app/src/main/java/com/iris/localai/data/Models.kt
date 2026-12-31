package com.iris.localai.data

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.agent.core.AgentStep
import com.iris.localai.context.CompactState
import com.iris.localai.engine.geniex.QairtBundle
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class Role { USER, ASSISTANT }

@Serializable
data class GenerationStats(
    val promptTokens: Int = 0,
    val reusedTokens: Int = 0,
    val generatedTokens: Int = 0,
    val prefillMs: Long = 0,
    val generateMs: Long = 0,
    val droppedMessages: Int = 0,
    /** tokens discarded by KV context shift during this reply. */
    val shiftedTokens: Int = 0,
    /** Tokens in the KV cache when the reply ended (0 = unknown). */
    val kvUsed: Int = 0,
) {
    val tokensPerSecond: Float
        get() = if (generateMs > 0) generatedTokens * 1000f / generateMs else 0f
}

/**
 * one reply written in two passes (thinking ran out / think-only → answer with thinking off): add the second
 * pass's decode to the first so the bubble's tok/s covers the whole reply. Before, only the short answer pass was
 * kept, it fell under the 8-token / 300 ms floor and tok/s vanished. Pure.
 */
fun GenerationStats?.plusPass(next: GenerationStats?): GenerationStats? = when {
    this == null -> next
    next == null -> this
    else -> next.copy(
        promptTokens = promptTokens, reusedTokens = reusedTokens, prefillMs = prefillMs + next.prefillMs,
        generatedTokens = generatedTokens + next.generatedTokens, generateMs = generateMs + next.generateMs,
        shiftedTokens = shiftedTokens + next.shiftedTokens,
    )
}

@Serializable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: Role,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    /** Reasoning time for models that emit <think> blocks, in ms (0 = unknown / none). */
    val thinkingMs: Long = 0,
    val stats: GenerationStats? = null,
    /** Model that produced an assistant message (display only). */
    val modelName: String? = null,
    /** Generation ended early (stopped by user / error). */
    val interrupted: Boolean = false,
    /** Error text shown under the message; never sent back to the model. */
    val error: String? = null,
    /** Measured on the device for this reply: characters produced, first output → end, request → end. */
    val outputChars: Int = 0,
    val outputMs: Long = 0,
    val totalMs: Long = 0,
    /** 智能体 mode: the tool steps of this reply, drawn as cards above the answer. */
    val agentSteps: List<AgentStep> = emptyList(),
    /** files / pictures sent with a user message (copies in filesDir/attachments). */
    val attachments: List<Attachment> = emptyList(),
    /** skills / agent tools the user picked for this turn (「技能」 chip); one prompt line on this turn only. */
    val refs: List<TurnRef> = emptyList(),
    /** 2.0.x: an assistant reply the user edited in place (shown as 「已编辑」). */
    val edited: Boolean = false,
    /**
     * message versions (edit / regenerate keep the old ones). Empty = a single version, the
     * message itself (every chat saved before this feature). Otherwise one entry per version; the
     * entry at [activeVersion] is a placeholder — the live message fields (and, for a user message,
     * the conversation after it) are that version. See [MessageVersions].
     */
    val versions: List<MessageVersion> = emptyList(),
    val activeVersion: Int = 0,
    /** knowledge-base snippets this reply was given (shown as 「引用 n 段知识库」). */
    val kbRefs: Int = 0,
    /** where those snippets came from, 「租房合同.md · 第 3 段」 (see KbSource); empty in older chats. */
    val kbSources: List<String> = emptyList(),
    /** 「＋ 记住？」 suggestion shown under this reply (null = none / handled). */
    val memorySuggestion: String? = null,
)

/**
 * 2.0.x: one stored (inactive) version of a [ChatMessage]. [tail] is only used for user messages:
 * the messages that followed this version, restored when the user switches back to it.
 */
@Serializable
data class MessageVersion(
    val content: String = "",
    val createdAt: Long = 0,
    val thinkingMs: Long = 0,
    val stats: GenerationStats? = null,
    val modelName: String? = null,
    val interrupted: Boolean = false,
    val error: String? = null,
    val outputChars: Int = 0,
    val outputMs: Long = 0,
    val totalMs: Long = 0,
    val agentSteps: List<AgentStep> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    val edited: Boolean = false,
    val tail: List<ChatMessage> = emptyList(),
    // Versions saved before per-answer attribution have no verifiable sources.
    val kbRefs: Int = 0,
    val kbSources: List<String> = emptyList(),
    val memorySuggestion: String? = null,
)

@Serializable
enum class AttachmentKind { IMAGE, TEXT, FILE, /** 3.6.3 */ AUDIO, /** 3.6.4 */ VIDEO }

/** one attached file. [text] = its text for the prompt (TEXT only, capped). */
@Serializable
data class Attachment(
    val name: String,
    val path: String,
    val mime: String? = null,
    val sizeBytes: Long = 0,
    val kind: AttachmentKind = AttachmentKind.FILE,
    val text: String? = null,
    val truncated: Boolean = false,
)

@Serializable
data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val messages: List<ChatMessage> = emptyList(),
    /** title written by the model or by the user (no more auto title). */
    val titled: Boolean = false,
    val pinned: Boolean = false,
    /** [ContextStrategy] ordinal for this conversation; null = the global default. */
    val contextStrategy: Int? = null,
    /** 「从这里开始新上下文」: only messages *after* this id are sent to the model. */
    val contextStartAfterId: String? = null,
    /** Summary of the early part of the conversation (自动摘要), sent as leading context. */
    val summary: String = "",
    /** Last message id covered by [summary]. */
    val summaryUpToId: String? = null,
    /** deterministic compaction of the early part (no model call); null = not compacted. */
    val compaction: CompactState? = null,
    /** long-term memory frozen when this conversation first used it; null = not taken yet. */
    val memorySnapshot: String? = null,
    /** [com.iris.localai.memory.MemorySettings.epoch] when [memorySnapshot] was taken. */
    val memoryEpoch: Int = 0,
    /** 角色卡: the card this chat was started with (folder id under characters/); null = none. */
    val characterId: String? = null,
)

/** Lightweight index entry so the drawer never has to load full conversations. */
@Serializable
data class ConversationSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val pinned: Boolean = false,
)

enum class ModelFormat(val label: String, val extensions: Set<String>) {
    GGUF("GGUF · llama.cpp", setOf("gguf")),
    LITERT("LiteRT-LM", setOf("litertlm", "task")),
    /** A folder (taobao-mnn layout: config.json + llm.mnn + llm.mnn.weight + tokenizer.txt …). */
    MNN("MNN", emptySet()),
    /** a Qualcomm AI Hub (QAIRT / Genie) bundle folder: genie_config.json + *.bin + tokenizer.json. Run by GenieX, NPU only. */
    QAIRT("GenieX · QAIRT", emptySet()),
    /** 实验: an Edge0 asset folder (model.json + base/lora/prerouter.gguf + assets.tsv), run by edge0-infer, CPU only. */
    EDGE0("Edge0", emptySet()),
    /** 3.3.6：外部模型（OpenAI 兼容 API），不是文件；条目来自 [com.iris.localai.engine.remote.RemoteProviders]。 */
    REMOTE("API", emptySet());

    companion object {
        fun fromFileName(name: String): ModelFormat? {
            val ext = name.substringAfterLast('.', "").lowercase()
            return entries.firstOrNull { ext in it.extensions }
        }
    }
}

data class LocalModel(
    val fileName: String,
    val path: String,
    val sizeBytes: Long,
    val format: ModelFormat,
    /** 用户起的显示名（[ModelAliases]），null = 按文件名。 */
    val alias: String? = null,
    /** 3.3.2：直接使用的原文件（[ModelLinks]），不在模型文件夹里；移除时不删文件。 */
    val linked: Boolean = false,
) {
    val id: String get() = fileName
    val displayName: String get() = alias ?: fileDisplayName
    /** 按文件名推出来的名字（改名前的原名）。 */
    val fileDisplayName: String get() = when (format) {
        ModelFormat.MNN -> ModelNames.displayMnn(fileName)
        ModelFormat.QAIRT -> QairtBundle.displayName(fileName)
        ModelFormat.EDGE0 -> if (fileName.startsWith("Edge0-35B", ignoreCase = true)) "Edge0-35B" else fileName
        ModelFormat.REMOTE -> fileName.substringAfter('/')
        else -> ModelNames.display(fileName)
    }
    val quantization: String? get() = if (isFolder || format == ModelFormat.REMOTE) null else ModelNames.quantization(fileName)
    /** 3.3.6：外部模型（API）。 */
    val isRemote: Boolean get() = format == ModelFormat.REMOTE
    val isFolder: Boolean get() = format == ModelFormat.MNN || format == ModelFormat.QAIRT || format == ModelFormat.EDGE0
}

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val systemPrompt: String = "",
    val temperature: Float = 0.7f,
    val topP: Float = 0.95f,
    val topK: Int = 40,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.1f,
    val maxNewTokens: Int = 2048,
    val contextLength: Int = 4096,
    /** 0 = automatic (decided by [powerMode]). */
    val threads: Int = 0,
    /** 0 = 省电 (2 threads, decode capped ~10 tok/s, throttles early), 1 = 均衡, 2 = 性能. */
    val powerMode: Int = 1,
    /** Target decode speed in tokens/s set from the composer; 0 = unlimited. */
    val targetTps: Int = 0,
    val flashAttention: Boolean = true,
    /** LiteRT-LM backend: 0 = auto, 1 = CPU, 2 = GPU. */
    val liteRtBackend: Int = 0,
    /** MNN backend: 0 = CPU (ARMv8.2 FP16), 1 = GPU (OpenCL). Falls back to CPU when OpenCL fails. */
    val mnnBackend: Int = 0,
    /** GGUF: run on the Adreno GPU (OpenCL) instead of the CPU. */
    val llamaGpu: Boolean = false,
    /** GGUF: store the KV cache as Q8_0 (needs Flash Attention). Halves KV memory traffic. */
    val kvQuant: Boolean = false,
    val deepThinking: Boolean = true,
    /** r5：已把 r4 自动打开的智能体模式关过一次（[com.iris.localai.ui.chat.TurnAgent.migrateAgentMode]）。 */
    val agentReset292: Boolean = false,
    val lastModelFile: String? = null,
    val autoLoadLastModel: Boolean = true,
    /** crash-diag: skip loading visual.mnn (treat vision models as text-only). Takes effect on next model load. */
    val mnnNoVisual: Boolean = false,
    /** 识图（mmproj）选 GPU（设置里的 CPU / GPU 分段，GPU = true）：Adreno 上视觉投影器也跑 GPU；默认 CPU。重新加载生效。 */
    val visionGpu: Boolean = false,
    /** 3.1：系统提示 KV 落盘（新对话免重算角色卡 / 智能体规则）。重新加载生效。 */
    val kvDiskCache: Boolean = true,
    /** 3.1：没手动指定线程时，按机型 + 模型自动选线程数。 */
    val autoThreads: Boolean = true,
    /** crash-diag: global override — force off mmap weight mapping on every load. Takes effect on next model load. */
    val mnnForceNoMmap: Boolean = false,
    val keepScreenOn: Boolean = true,

    // ---- Power ----
    /** Unload the model after this many idle minutes (0 = never). Frees RAM and lets the SoC idle. */
    val idleUnloadMinutes: Int = 30,
    /** Frosted glass effects. Always skipped while the system battery saver is on. */
    val glassEffects: Boolean = true,

    // ---- Local API server ----
    val apiEnabled: Boolean = false,
    val apiPort: Int = 8686,
    /** false = 127.0.0.1 only; true = listen on all interfaces (requires an API key). */
    val apiAllowLan: Boolean = false,
    val apiKey: String = "",

    // ---- Voice ----
    val asrLanguage: String = "auto",
    val ttsSpeakerId: Int = 3,
    /** Preferred speech-recognition / speech-synthesis pack ids (VoicePack.id). */
    val asrPack: String = "sense-voice-int8",
    /** 3.6.0 语音热词（换行 / 逗号分隔）：识别结果里读音一样的那段换成这些词（voice/Hotwords.kt）。 */
    val asrHotwords: String = "",
    val ttsPack: String = "kokoro-int8-multi-lang-v1_1",
    val ttsSpeed: Float = 1.0f,
    /** Read assistant replies aloud in normal chat (voice mode always speaks). */
    val autoSpeak: Boolean = false,
    /** 3.7.5（GitHub #39）：打开 App 时是否预先加载语音识别 / 朗读模型（关 = 第一次用时再加载）。分开两个开关（RJ 12-19 15:21）。 */
    val asrPreload: Boolean = true,
    val ttsPreload: Boolean = true,
    // ---- 2.3.0 ③ 本地翻译 ----
    /** "auto" = 中↔英 by detection, else a TransLang code ("zh" / "en"). */
    val translateTarget: String = "auto",
    /** "auto" (loaded model, else offline) / "model" / "offline". */
    val translateEngine: String = "auto",
    val downloadSource: DownloadSource = DownloadSource.AUTO,
    /** old default HF_MIRROR → 自动 once; [lastGoodSource] = DownloadSource name that last worked. */
    val downloadSourceMigrated: Boolean = false,
    val lastGoodSource: String = "",
    /**
     * 旧版克隆音色选择（已移除的克隆模型用）。3.2.3 vc330 起不再使用：启动时迁到 [zonosClone]
     * （装了 ZONOS3）或清空（[com.iris.localai.ui.settings.VoiceChoice.migrateLegacyClone]）。
     */
    val cloneVoiceId: String = "",

    // ---- 1.7.0 ----
    /** In-chat performance overlay (speed / CPU / memory / GPU if readable) while generating. */
    val perfOverlay: Boolean = false,
    /** 3.0.0 Beta6 自定布局（[HomeLayout.encode]），空 = 默认。 */
    val homeLayout: String = "",
    /** 风险提示弹窗（加载前内存不足、生图内存偏紧）；false = 不弹，直接加载 / 生成。 */
    val warnPopups: Boolean = true,
    /** 2.7.2：崩溃后显示报告（上次意外退出的弹窗）；false = 不弹，只记日志。弹窗里的「不再提示」就是关掉它。 */
    val crashReportPopup: Boolean = true,
    /** 3.5.1 第 2 包：开屏动画（设置 › 外观）；false = 冷启动直接进主页，不播标志动画。 */
    val splashAnimation: Boolean = true,
    /** Keep generating in the background (foreground service + progress notification). */
    val backgroundGeneration: Boolean = true,
    val askedNotificationPermission: Boolean = false,
    /** asked once for 忽略电池优化 (background generation). */
    val askedBatteryExemption: Boolean = false,
    /** Voice chat: how easily talking over the reply interrupts it. 0 = 低, 1 = 中, 2 = 高. */
    val bargeInSensitivity: Int = 1,
    /** 对话文字大小（百分比，只缩放对话正文：消息、思考块、输入框），见 [ChatTextScale]。 */
    val chatTextScale: Int = ChatTextScale.DEFAULT,
    /** Voice chat: play replies as a call (USAGE_VOICE_COMMUNICATION) so the system AEC removes them from the mic. */
    val bargeInVoiceComm: Boolean = false,

    // ---- 1.7.1 ----
    /** [com.iris.localai.engine.resources.ResourceTier] ordinal; -1 = not yet migrated from powerMode / targetTps. */
    val resourceTier: Int = -1,
    /** Default backend per engine ([ModelFormat.name] → "CPU" / "GPU" / "NPU"; missing = 自动). */
    val defaultBackends: Map<String, String> = emptyMap(),
    /** Set once the legacy backend switches (llamaGpu / liteRtBackend / mnnBackend) were moved over. */
    val backendsMigrated: Boolean = false,
    /** KV cache: 0 = F16, 1 = Q8_0, 2 = Q4_0; -1 = not yet migrated from [kvQuant]. */
    val kvCacheType: Int = -1,
    val repeatLastN: Int = 64,
    val presencePenalty: Float = 0f,
    val frequencyPenalty: Float = 0f,
    /** -1 = random seed. */
    val seed: Int = -1,
    /** Prefill batch; 0 = follow the resource tier. */
    val batchSize: Int = 0,
    val useMmap: Boolean = true,
    /** Run one tiny generation right after loading so the first reply does not pay for page-in / kernel setup. */
    val warmup: Boolean = false,
    /** [ContextStrategy] ordinal; conversations may override it. */
    val contextStrategy: Int = 1,
    /** Sliding window: number of user/assistant rounds to keep. */
    val contextKeepTurns: Int = 8,
    /** Summary strategy: compress once the history needs more than this % of the context budget. */
    val summaryTriggerPercent: Int = 75,
    /** 视觉效果: 0 = 省电, 1 = 均衡, 2 = 华丽; -1 = not yet migrated from [glassEffects]. */
    val visualEffects: Int = -1,
    /** 运行状态 rack at the top of 设置. */
    val showStatusRack: Boolean = true,
    /**
     * first-launch welcome (with the disclaimer) was accepted. Default false, so fresh
     * installs *and* upgrades from older versions (no key in the stored JSON) see it once.
     */
    val welcomeAccepted: Boolean = false,
    /**
     * 新手引导 (spotlight tour): finished or skipped. A new key (`tour253_done`, default false), so
     * users who saw the 2.5.2 five-page guide (`onboarding_done`, now ignored) also see the tour once.
     * 设置 › 关于与调试 › 新手引导 sets it back to false (replay).
     */
    @kotlinx.serialization.SerialName("tour253_done")
    val tour253Done: Boolean = false,
    /** 已看过「此次更新」的版本（versionName）；空 = 没看过。 */
    @kotlinx.serialization.SerialName("notes_seen")
    val notesSeen: String = "",
    /** 温度限速 — pace generation from this temperature (°C, 35–50); 0 = off. */
    val thermalLimitC: Int = 44, // 4.0.0 Beta5（#42，RJ 12-23）：新装默认 44°C 限速（老用户存的值不动）
    /** 引用知识库: 对话 replies quote up to 3 snippets from workspace/knowledge (only when it has files). */
    val knowledgeInChat: Boolean = true,
    /** 2.2 渲染网页代码: a closed ```html / ```svg block (or a whole-reply HTML document) shows as a sandboxed preview card. */
    val renderHtml: Boolean = true,
    /** 2.2 加载网络图片: https images in replies and previews (fetched by the app, public hosts only, no cookies). */
    val loadNetworkImages: Boolean = true,
    /** F: 开发者选项 › 开发者模式 — shows 本对话的策略 in the chat context sheet. */
    val developerMode: Boolean = false,
    /** F: the one-time 「高级设置在开发者选项」 hint on 上下文 · 记忆 · 知识库 was shown. */
    val contextHintShown: Boolean = false,

    // ---- 1.7.8 ----
    /**
     * 资源档配置: "CPU.LOW" / "GPU.HIGH" … → the user's threads / cores / nice for that tier on that
     * backend kind. Missing = generated from the core clusters ([com.iris.localai.engine.resources.TierProfiles]).
     */
    val tierProfiles: Map<String, TierProfile> = emptyMap(),
    /**
     * Reasoning budget in tokens, on top of [maxNewTokens] (thinking no longer eats the answer's
     * limit). 0 = old behaviour: reasoning and answer share [maxNewTokens].
     */
    val thinkingBudget: Int = 2048,
    /** 思考档位 chosen by long-pressing 思考. 0 = not chosen (use [thinkingBudget]), 1 低, 2 中, 3 高. */
    val thinkLevel: Int = 0,
    /** 思考自动收起——正文开始输出时把思考块收起。默认关（保持现状）。 */
    val autoFoldThinking: Boolean = false,
    // 3.7.0：2.6.7 的「过热暂停」coolPauseC / coolStopNow 删除（RJ 12-16：发热只留 限速温度、终止温度 两根滑块）；
    // 老存档里的这两个键被 ignoreUnknownKeys 忽略。

    // ---- 2.1.0 ----
    /** 触感反馈: haptics for sends, steps, long-press, sliders… (ui/feedback/IrisFeedback). */
    val haptics: Boolean = true,
    /** 提示音: tiny soft sounds; never while silenced, in DND or during a voice session. */
    val sound: Boolean = true,

    // ---- 2.2.0 ----
    /** 旧「默认 GGUF 引擎」（"llama" / "geniex"）。早已没有界面；只留给 [com.iris.localai.data.migrated] 读一次旧值（GenieX → GGUF 默认后端 NPU）后改回 llama。 */
    val ggufEngine: String = "llama",

    // ---- 2.1.4 外观 ----
    /** 配色: [com.iris.localai.ui.theme.IrisPalette.id] — "default" / "sakura" / "mint" / "lilac" / "cream" / "mist" / "sky". */
    val themePalette: String = "default",
    /** 界面风格: [com.iris.localai.ui.theme.IrisStyle.id] — "soft" (柔光, default) / "classic" (经典). */
    val uiStyle: String = "soft",
    /** 自定义背景: file name in filesDir/backgrounds ([com.iris.localai.ui.theme.BackgroundImage]); "" = none. */
    val backgroundImage: String = "",
    /** 模糊程度 of the custom background, dp (0–25). */
    val backgroundBlur: Int = 0,
    /** 遮罩深浅: % of the theme background laid over the picture (0–90). */
    val backgroundScrim: Int = 40,
    /** 外观 ›「动态混色背景」: drifting theme-colour blobs at the home top. Default off. */
    val dynamicBlend: Boolean = false,
    /**
     * 3.6.7 第 2 包：外观 ›「太阳系背景」：主页黑白方块太阳系在后面转，聊天页淡淡一层。
     * 3.7.2（RJ 12-18「太阳系默认关闭」）：默认关。换新键名 homeSolarOn——设置存档带默认值（encodeDefaults），老键 homeSolar 里
     * 人人都存着 true，沿用老键就关不掉；新键老存档里没有 → 读成 false，大家都先关着，想要再到外观里打开。旧 homeSolar / homeFish 键被 ignoreUnknownKeys 忽略。
     */
    val homeSolarOn: Boolean = false,
    /**
     * 3.6.7 第 3 包（RJ 12-16）：背景行星中心的位置 = 中心 y / 画面高（0.15–0.85）；负数 = 默认，对准主页 LOGO 中心。
     * 主页空白处长按 2 秒上下拖动设置，拖回 LOGO 附近吸住 = 默认；外观 ›「恢复默认位置」清回 -1。
     */
    val solarOffsetY: Float = -1f,
    /** 3.6.5：外观 ›「经典输入框」：换回上下两层的旧输入框（默认关 = 新输入框，工具一排在下）。 */
    val classicComposer: Boolean = false,
    /** 3.7.5（RJ 12-19 15:21）：对话模式输入框的「联网」开关——开着时这一轮只带联网工具走一次，不开整个智能体。 */
    val chatWebSearch: Boolean = false,
    /** 外观 ›「纯色背景」: one plain colour; no gradients, glow, blend, glass or picture. */
    val solidBackground: Boolean = false,
    /** 语音 › 朗读引擎: "local" (本机模型 / 克隆音色) or "system" (Android 系统 TTS). */
    val ttsEngine: String = "local",
    /** 性能 ›「终止温度」°C (0 = off, 40–60): stop everything and unload all models. */
    val thermalCutoffC: Int = 48, // 4.0.0 Beta5：新装默认 48°C 终止
    /** 4.0.0 Beta5 第 2 包（RJ 12-23「做你认为对的」）：升级时两根都是「无限制」的，一次性改成 44 / 48；做过就不再动。 */
    val thermalDefaults5: Boolean = false,
    /** 4.0.0 Beta2 性能 ›「长任务模式」：42.5°C 暂停并卸载，39.5°C 自动重新加载接着写（LongTask）。 */
    val longTaskMode: Boolean = false,
    /** 4.0.0 Beta2 语音 ›「语音输入自动美化」（Beta3 起再按常用词库改同音错字，WordFix，不用模型）：去语气词、口吃重复，补标点（DictationPolish）。 */
    val dictationPolish: Boolean = true,

    // ---- 2.1.7 ----
    /** 「默认模型」: file name loaded by tapping the chat logo (and by auto-load); "" = 上次使用的模型. */
    val defaultModelFile: String = "",
    /** 「识图清晰度」: long side (px) of the picture copy a vision model reads — 384 快速 / 512 标准 / 1024 清晰 ([com.iris.localai.util.VisionQuality]). */
    val visionSide: Int = 512,

    // ---- 2.2 文件 ----
    /** 「文件」 page view: "LIST" (default) or "CARDS" (「卡片」; a stored "ARCHIVE" reads as LIST) — [com.iris.localai.files.FileViewStyle]. */
    val fileViewStyle: String = "LIST",

    // ---- 3.0 ----
    /** 应用内灵动岛：长任务（生图、下载…）在顶部显示进度胶囊。 */
    val dynamicIsland: Boolean = true,
    /** 生成界面闲言碎语：等待时轮换的小句子。 */
    val idleQuips: Boolean = true,
    /** Beta3 悬浮窗：闲置时贴边半隐。 */
    val floatPeek: Boolean = true,
    /** Beta3 悬浮窗：小球直径（dp）。 */
    val floatSize: Int = 48,
    /** 4.0.0 Beta8 悬浮窗：小球闲置时的不透明度（%），调低防烧屏。 */
    val floatAlpha: Int = 60,
    /** Beta3 悬浮窗：菜单里显示哪些功能（[com.iris.localai.floating.FloatingLogic.Mode] 名）。 */
    val floatItems: Set<String> = setOf("TRANSLATE", "SCREEN", "ASK"),
    /** 自定义提示词：键 = [com.iris.localai.prompts.PromptKey.id]，值 = 用户改写的文本（空 = 用默认）。 */
    val promptOverrides: Map<String, String> = emptyMap(),
    /** 彩蛋：已发现的彩蛋 id。 */
    val eggsFound: Set<String> = emptySet(),

    // ---- 3.1.2 ----
    /** 「聊天默认模型」：新建对话（普通聊天）时自动切到这个模型；"" = 不指定（沿用原逻辑）。 */
    val chatDefaultModelFile: String = "",
    /** 「智能体默认模型」：打开智能体或在智能体模式下新建对话时自动切到这个模型；"" = 不指定。 */
    val agentDefaultModelFile: String = "",
    /** 「思考默认折叠」：思考块一出现就是收起的。默认关。 */
    val foldThinkingByDefault: Boolean = false,

    // ---- 3.2.0 ----
    /** ZONOS3 预设音色名（[com.iris.localai.voice.ZonosVoices.ALL]）；"" = 按女 / 男声。 */
    val zonosVoice: String = "",
    /** ZONOS3 模仿的克隆音色 id（[com.iris.localai.voice.ClonedVoice.id]）；"" = 不克隆，用预设音色。 */
    val zonosClone: String = "",

    // ---- 3.2.3 vc330：检查更新 ----
    /** 启动时自动检查新版本（每 24 小时最多一次）。 */
    val autoUpdateCheck: Boolean = true,
    /** 上次自动检查的时间（毫秒）。 */
    val lastUpdateCheck: Long = 0L,
    /** 用户选了「忽略此版本」的 tag（如 v3.3.0）。 */
    val skippedUpdateTag: String = "",

    // ---- 3.7.0 ----
    /** App 内更新的下载镜像（https://，可含 {url}）；空 = 只用 GitHub（默认）。App 里不写死任何镜像。 */
    val updateMirror: String = "",
    /** 新手引导 3.7.0 新增步骤看过了（看过旧导览的用户只补看这几步一次；全新安装走完整导览时一起记为看过）。 */
    @kotlinx.serialization.SerialName("tour370_done")
    val tour370Done: Boolean = false,
    /** 远程公告（docs/remote.json）看过的 id。 */
    val noticesSeen: Set<String> = emptySet(),
    /** 上次拉远程公告的时间（毫秒），跟自动检查更新一样每 24 小时最多一次。 */
    val lastNoticeCheck: Long = 0L,

    // ---- 3.7.4 ----
    /** 设置首页打开过几次（只用来决定右上角小地球显示前两次，RJ 12-19）。 */
    val settingsOpens: Int = 0,
    /** 全新安装时已经问过「要看看新手引导吗」（设置里点重看时也记为 true，直接放）。 */
    val tourOffered: Boolean = false,
)

/** How a conversation's history is fitted into the model's context window. */
enum class ContextStrategy(val label: String, val hint: String) {
    SLIDING_WINDOW(I18n.s(R.string.data_28cd8a), I18n.s(R.string.data_275fef)),
    TOKEN_BUDGET(I18n.s(R.string.data_b8f718), I18n.s(R.string.data_64a081)),
    SUMMARY(I18n.s(R.string.data_b929ee), I18n.s(R.string.data_ab6492)),
    KV_SHIFT(I18n.s(R.string.settings_6649d1), I18n.s(R.string.data_e80b39));

    companion object {
        fun of(i: Int?): ContextStrategy = entries.getOrElse(i ?: -1) { TOKEN_BUDGET }
    }
}


object ModelNames {
    private val QUANT = Regex(
        "(IQ\\d_[A-Z]+|Q\\d_K_[SML]|Q\\d_K|Q\\d_\\d|Q\\d|F16|BF16|F32|INT[48]|q8|q4)",
        RegexOption.IGNORE_CASE,
    )

    fun quantization(fileName: String): String? =
        QUANT.findAll(fileName.substringBeforeLast('.')).lastOrNull()?.value?.uppercase()

    /** "Qwen3-1.7B-MNN" → "Qwen3 1.7B" (the format tag already says MNN). */
    fun displayMnn(folder: String): String {
        val base = folder.replace(RX_1, "")
        val cleaned = base.replace(RX_2, " ").replace(RX_3, " ").trim()
        return cleaned.ifEmpty { folder }
    }

    /** "Qwen3-4B-Instruct-Q4_K_M.gguf" → "Qwen3 4B Instruct" */
    fun display(fileName: String): String {
        var base = fileName.substringBeforeLast('.')
        quantization(fileName)?.let { q ->
            base = base.replace(QUANT_SUFFIX_RX.getOrPut(q) { Regex("[-_.]?${Regex.escape(q)}$", RegexOption.IGNORE_CASE) }, "")
        }
        val cleaned = base.replace(RX_2, " ").replace(RX_3, " ").trim()
        return polish(cleaned).ifEmpty { fileName }
    }

    /** the home pill's name: display name without packaging words (GGUF / MNN / Instruct / Chat). */
    fun short(display: String): String {
        val n = display.replace(RX_4, " ")
            .replace(RX_3, " ").trim()
        return n.ifEmpty { display }
    }

    /** "gemma 4 E2B it qualcomm sm8750" → "Gemma 4 E2B NPU": capitalised, no "it" suffix, chip tag → NPU. */
    fun polish(name: String): String {
        var n = name.replace(RX_5, " NPU")
        n = n.replace(RX_6, "")
        n = n.replace(RX_3, " ").trim()
        return n.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}

// 预编译的正则（原先在函数体内每次调用都编译）。
private val RX_1 = Regex("[-_.]?MNN$", RegexOption.IGNORE_CASE)
private val RX_2 = Regex("[_-]+")
private val RX_3 = Regex("\\s+")
private val RX_4 = Regex("(?i)(?<=\\s|^)(gguf|mnn|instruct|chat|hf)(?=\\s|$)")
private val RX_5 = Regex("\\s+qualcomm\\s+sm\\d+\\b", RegexOption.IGNORE_CASE)
private val RX_6 = Regex("\\s+it(?=\\s|$)")
/** 量化名 → 结尾匹配正则的缓存。 */
private val QUANT_SUFFIX_RX = java.util.concurrent.ConcurrentHashMap<String, Regex>()
