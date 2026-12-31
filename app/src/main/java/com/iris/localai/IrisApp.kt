package com.iris.localai

import com.iris.localai.agent.core.AgentContainer
import com.iris.localai.agent.gui.android.GuiAgentRunner
import com.iris.localai.agent.tools.ChatModelYield
import com.iris.localai.agent.tools.GuiTaskBackend
import com.iris.localai.agent.workspace.StorageLayout
import com.iris.localai.agent.workspace.WorkspaceLocation
import com.iris.localai.character.CharacterStore
import com.iris.localai.data.Conversation
import com.iris.localai.data.DownloadSource
import com.iris.localai.data.DownloadSources
import com.iris.localai.data.MnnHub
import com.iris.localai.data.ModelAliases
import com.iris.localai.data.ModelConfigRepository
import com.iris.localai.data.ModelStorage
import com.iris.localai.data.RecommendedCatalog
import com.iris.localai.engine.EngineState
import com.iris.localai.engine.NpuIds
import com.iris.localai.engine.load.LoadKeepAlivePolicy
import com.iris.localai.engine.load.LoadTelemetry
import com.iris.localai.engine.resources.ThermalCutoff
import com.iris.localai.engine.resources.ThermalGovernor
import com.iris.localai.imagegen.ImageGenDownloader
import com.iris.localai.imagegen.ImageGenEngines
import com.iris.localai.imagegen.ImageGenIpc
import com.iris.localai.imagegen.ImportedImages
import com.iris.localai.knowledge.KbEmbedModels
import com.iris.localai.knowledge.KbSemantic
import com.iris.localai.knowledge.KbVecStore
import com.iris.localai.memory.HistoryRecords
import com.iris.localai.service.DownloadNotifier
import com.iris.localai.service.LoadKeepAliveService
import com.iris.localai.translate.TranslatePackStore
import com.iris.localai.translate.Translator
import com.iris.localai.util.HintLog
import com.iris.localai.util.diagnostics.CrashReporter
import com.iris.localai.util.io.Trees
import com.iris.localai.voice.CloneVoiceStore
import com.iris.localai.voice.CustomTtsStore
import android.app.Application
import com.iris.localai.data.ConversationRepository
import com.iris.localai.data.ModelRepository
import com.iris.localai.data.SettingsRepository
import com.iris.localai.engine.EngineManager
import com.iris.localai.voice.SpeechRecognizer
import com.iris.localai.voice.SpeechSynthesizer
import com.iris.localai.voice.VoiceModelStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Manual dependency container: every long-lived object is created exactly once here, so the
 * object graph is visible in one place and trivially replaceable in tests.
 */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(app)
    val models = ModelRepository(app)
    /** Whole-repository MNN model downloads (taobao-mnn) from Hugging Face / hf-mirror. */
    val mnnHub = MnnHub(models)
    /** 生图 model downloads (app scope, survive leaving the 生图 page). */
    val imageGenDownloader = ImageGenDownloader(scope)
    val conversations = ConversationRepository(File(app.filesDir, "conversations"))
    /** per-model backend + parameters (null fields follow the global defaults). */
    val modelConfigs = ModelConfigRepository(app)
    val engine = EngineManager(app, scope, settings, models, modelConfigs)
    /** 3.3.6：外部模型供应商（OpenAI 兼容 API）。 */
    val remote = com.iris.localai.engine.remote.RemoteProviders.get(app)
    init { models.remoteFind = { remote.find(it) } }
    /** 智能体 settings, the app-private workspace (filesDir/workspace) and its undo history. */
    val agent = AgentContainer(app)
    /** model downloads and imports follow the storage location (Download/IRIDIS when 工作区位置 is 下载). */
    init {
        ModelStorage.storageRoot = { agent.appRoot }
        ModelStorage.requestedShared = { agent.settings.current.workspaceLocation != WorkspaceLocation.PRIVATE }
    }
    /** 知识库向量检索: embedding models live in the model folders; vectors beside the index (filesDir/knowledge). */
    init { KbEmbedModels.dirs = { models.location().listDirs }; agent.knowledge.semantic = KbSemantic(app, agent.knowledge, File(app.filesDir, "knowledge/" + KbVecStore.FILE), scope) }
    /** GUI 智能体（形态 A，无障碍）第一阶段的运行器。 */
    val gui by lazy { GuiAgentRunner(app, engine, scope) }
    /** the chat's `screen` tool runs the GUI agent (created on first use). */
    init { agent.gui = object : GuiTaskBackend {
        override fun blocker() = gui.blocker()
        override suspend fun run(task: String, progress: (String) -> Unit) = gui.run(task, progress)
    } }
    /** generate_image may unload the chat model for a large image model and load it back after. */
    init { agent.chatYield = object : ChatModelYield {
        override suspend fun yieldModel(): (suspend () -> Unit)? {
            val m = engine.readyModel ?: return null
            engine.unload("为生图让出内存")
            return { engine.load(m, reason = "生图完成，重新加载") }
        }
    } }
    val voiceStore = VoiceModelStore(app)
    /** 角色卡: Download/IRIDIS/characters (or filesDir/iridis/characters). */
    val characters = CharacterStore({ com.iris.localai.agent.workspace.IridisLayout.configRoot(agent.appRoot) }, File(app.filesDir, "iridis/characters"))
    /** 本地翻译. */
    val translator by lazy { Translator(engine, settings, TranslatePackStore(app), scope) }
    val recognizer = SpeechRecognizer(app, voiceStore, settings)
    val cloneVoices = CloneVoiceStore(app)
    /** imported sherpa-onnx TTS models (设置 › 语音 › 导入). */
    val customTts = CustomTtsStore(app, voiceStore)
    val synthesizer = SpeechSynthesizer(voiceStore, settings, cloneVoices, app, customTts)
}

class IrisApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        I18n.init(this) // 2.3.1
        // the tiny restart process (AppRestart) needs none of the app.
        if (android.os.Build.VERSION.SDK_INT >= 28 && android.app.Application.getProcessName().endsWith(":restart")) return
        // 4.0.0 Beta8：记下本次安装第一次启动时 下载/IRIDIS/models 是否已经存在（旧安装留下的）。
        // 本次安装自己建的目录（只有 .nomedia）不再被当成「检测到之前下载的模型」。
        com.iris.localai.data.LostModelsHint.recordFirstLaunch(this)
        // Finish or undo an interrupted restore before opening preferences, SQLite or the search index.
        val backup = com.iris.localai.util.io.Backup
        if (!ImageGenIpc.isImageGenProcess() && !backup.recover(backup.dataDir(this))) {
            android.widget.Toast.makeText(this, I18n.s(R.string.restore_recovery), android.widget.Toast.LENGTH_LONG).show()
            // Leave the journal intact. Never open repositories against a mixed snapshot.
            android.os.Process.killProcess(android.os.Process.myPid())
            return
        }
        com.iris.localai.engine.llama.LlamaNative.appContext = this // 4.0.0 Beta5：老芯片兼容引擎组件
        // 3.0.0：悬浮窗识屏 / 问 AI 的默认提示词跟随界面语言
        com.iris.localai.prompts.Prompts.localized = { k ->
            when (k) {
                com.iris.localai.prompts.PromptKey.FLOAT_SCREEN -> I18n.s(R.string.b30_prompt_float_screen)
                com.iris.localai.prompts.PromptKey.FLOAT_ASK -> I18n.s(R.string.b30_prompt_float_ask)
                else -> null
            }
        }
        ModelAliases.init(this) // 模型自定义名，先于模型列表
        ImportedImages.init(filesDir) // 导入的生图模型（:imagegen 进程也要）
        com.iris.localai.engine.resources.AutoThreads.init(filesDir) // 3.1 自动线程数
        com.iris.localai.knowledge.KbFormats.pdf = { b -> com.iris.localai.util.io.PdfText.toText(this, b) } // 3.1 PDF 文字层
        com.iris.localai.knowledge.KbFormats.pdfCut = { b -> com.iris.localai.util.io.PdfText.read(this, b) } // Beta7 第9包：带截断标记
        // 2.7.1：生图低内存模式的默认值按本机内存（低于约 9.5 GB 默认开）
        runCatching {
            val am = getSystemService(android.app.ActivityManager::class.java)
            com.iris.localai.imagegen.ImageLowMem.autoOn = com.iris.localai.imagegen.ImageLowMem.defaultOn(android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem)
        }
        CrashReporter.install(this)
        // 3.4.6：天玑 NPU 已移除，删掉它留在应用目录里的运行库副本（npu/mtk-*）。
        java.io.File(filesDir, "npu").listFiles()?.filter { it.name.startsWith("mtk-") }?.takeIf { it.isNotEmpty() }?.let { dirs ->
            Thread({ dirs.forEach { runCatching { Trees.deleteNoFollow(it.toPath()) } } }, "iris-cleanup-npu").start()
        }
        // remove the leftover rootfs of a removed feature once, never following links.
        java.io.File(filesDir, "alpine").takeIf { it.exists() }?.let { dir ->
            Thread({ runCatching { Trees.deleteNoFollow(dir.toPath()) } }, "iris-cleanup").start()
        }
        // ggml's OpenCL backend caches compiled Adreno kernels here, so only the first GPU load compiles.
        // 3.4.1：App 升级 / 系统（GPU 驱动）更新 / 换芯片后，旧的 GPU 内核、提示 KV、LES 缓存整目录作废重建
        runCatching {
            val k = com.iris.localai.engine.load.CacheGuard.key(BuildConfig.VERSION_CODE, android.os.Build.FINGERPRINT.orEmpty(),
                if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MODEL.orEmpty() else android.os.Build.HARDWARE.orEmpty())
            for (n in com.iris.localai.engine.load.CacheGuard.DIRS)
                if (com.iris.localai.engine.load.CacheGuard.stamp(java.io.File(cacheDir, n), k)) android.util.Log.i("IrisLoad", "cache $n reset (app / system changed)")
        }
        runCatching {
            val dir = java.io.File(cacheDir, "opencl").apply { mkdirs() }
            android.system.Os.setenv("GGML_OPENCL_KERNEL_CACHE_DIR", dir.path, true)
        }
        // the separate 生图 process (ImageGenService) needs only the OpenCL cache above.
        if (ImageGenIpc.isImageGenProcess()) return
        container = AppContainer(this)
        DownloadNotifier.start(this, container) // progress notification for every model download
        com.iris.localai.task.LoadIsland.start(container.scope, container.engine) // Beta2：加载模型也上灵动岛
        // 无障碍保活 (2.2.14) removed; GuiAgentRunner still calls IrisAccessibilityService.selfEnable before a task (2.1.9).
        // 「启动时预加载上次的模型」 — start loading the last model in the background right away,
        // while the UI is still coming up (PreloadPolicy decides; same lock as every other load).
        // only when the UI actually comes up — a boot broadcast, an alarm or the API service
        // starting the process no longer maps a multi-GB model in the background.
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                owner.lifecycle.removeObserver(this)
                container.scope.launch {
                    runCatching { container.engine.preloadAtStart() }
                        .onFailure { android.util.Log.w(LoadTelemetry.TAG, "preload failed", it) }
                }
            }
        })
        // keep the process alive (foreground service) while a LiteRT model compiles for the GPU / NPU,
        // so a backgrounded app is not frozen / killed halfway (that leaves the GPU cache unfinished).
        container.scope.launch {
            var keeping = false
            container.engine.state.collect { s ->
                val want = LoadKeepAlivePolicy.keepAlive(s)
                if (want && !keeping) LoadKeepAliveService.start(this@IrisApp)
                keeping = want
            }
        }
        // 温度限速 — battery temperature (°C) and the user's limit feed ThermalGovernor.
        runCatching {
            val r = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                    val t = i.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                    if (t != Int.MIN_VALUE) ThermalGovernor.onTemperature(t / 10f)
                    if (t != Int.MIN_VALUE) checkThermalCutoff(t / 10f)
                }
            }
            registerReceiver(r, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))?.let { r.onReceive(this, it) }
        }
        // remember the download source that last worked (自动 tries it first).
        DownloadSources.lastGood = DownloadSource.byName(container.settings.current.lastGoodSource)
        DownloadSources.onLastGood = { src -> container.settings.update { it.copy(lastGoodSource = src.name) } }
        container.scope.launch {
            container.settings.settings.collect {
                ThermalGovernor.setLimit(it.thermalLimitC)
                ThermalCutoff.setCutoff(it.thermalCutoffC)
                com.iris.localai.engine.resources.LongTask.enabled = it.longTaskMode
                if (!it.longTaskMode) com.iris.localai.engine.resources.LongTask.cancel()
            }
        }
        // 终止温度: battery broadcasts can be sparse, so also poll (cheap: sticky intent +
        // thermal status / headroom) every 8 s, only while the cutoff is on and something is loaded.
        container.scope.launch {
            while (true) {
                kotlinx.coroutines.delay(8_000)
                val lt = com.iris.localai.engine.resources.LongTask
                val cutoffOn = ThermalCutoff.cutoffC > 0 && thermalActive()
                // 4.0.0 Beta2 长任务：写回复时盯温度；降温等待中（模型已卸载）也要继续读。
                val longOn = lt.enabled && (lt.replyRunning || lt.cooling)
                if (cutoffOn || longOn) {
                    val t = runCatching {
                        registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
                            ?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                    }.getOrNull()
                    val tc = if (t == null || t == Int.MIN_VALUE) Float.NaN else t / 10f
                    if (longOn) lt.check(tc)
                    if (cutoffOn) checkThermalCutoff(tc)
                }
            }
        }
        // 3.2.3 vc330：非商用语音包已移除——静默删掉旧文件；指向旧克隆模型的克隆音色改由 ZONOS3 模仿（装了的话）。
        container.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { container.voiceStore.purgeRemoved() }
            runCatching {
                val id = container.settings.current.cloneVoiceId
                if (id.isNotEmpty()) {
                    val exists = container.cloneVoices.get(id) != null
                    val zonos = container.voiceStore.isInstalled(com.iris.localai.voice.VoicePack.TTS_ZONOS3)
                    container.settings.update { com.iris.localai.ui.settings.VoiceChoice.migrateLegacyClone(it, exists, zonos) }
                }
            }
        }
        // removed the per-level speed estimates; drop their old store.
        runCatching { deleteSharedPreferences("speed_stats") }
        container.scope.launch {
            container.conversations.init()
            container.models.refresh()
        }
        // the agent workspace moved to Download/IRISLocalAI — copy the 1.9.0 private files once.
        container.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { container.agent.migrateIfNeeded() }.onFailure { android.util.Log.w("IrisWorkspace", "migration failed", it) }.getOrNull()?.let { r ->
                container.agent.workspaceNote.value =
                    if (r.ok) "已迁移 ${r.copied + r.skipped} 个工作区文件"
                    else "工作区迁移未完成：${r.failed} 个失败"
            }
            // (same coroutine, in order: the moves below touch the folder the copy above writes into)
            // package com.iridis — move Download/IRISLocalAI to Download/IRIDIS once, drop a stale SAF grant.
            runCatching { container.agent.clearStaleTreeGrant() }.onFailure { android.util.Log.w("IrisWorkspace", "tree grant cleanup failed", it) }
            runCatching { container.agent.migrateLegacyFolder() }.onFailure { android.util.Log.w("IrisWorkspace", "legacy folder migration failed", it) }.getOrNull()?.let { r ->
                if (r.copied + r.skipped > 0) container.agent.workspaceNote.value =
                    if (r.ok) "已迁移旧文件夹 ${r.copied + r.skipped} 个文件"
                    else "旧文件夹迁移未完成：${r.failed} 个失败"
            }
            // Download/IRIDIS is the resource root now; its old user files move into workspace/ once.
            runCatching { container.agent.migrateLayout() }.onFailure { android.util.Log.w("IrisWorkspace", "layout migration failed", it) }.getOrNull()
                ?.let { r -> StorageLayout.notice(r)?.let { container.agent.workspaceNote.value = it } }
            // 3.7.1：第三版布局（config/ backup/，记忆进 config/memory）；看不到全部文件时不动
            runCatching { container.agent.migrateV3() }.onFailure { android.util.Log.w("IrisWorkspace", "layout v3 migration failed", it) }.getOrNull()
                ?.let { r -> com.iris.localai.agent.workspace.IridisLayout.notice(r)?.let { container.agent.workspaceNote.value = it } }
        }
        // the raw history index (recall) follows every save; once, it indexes the saved conversations.
        container.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val store = container.agent.history ?: return@launch
            container.conversations.listener = object : ConversationRepository.Listener {
                override fun onSaved(conversation: Conversation) =
                    store.syncConversation(conversation.id, HistoryRecords.of(conversation))
                override fun onDeleted(id: String) = store.deleteConversation(id)
                override fun onDeletedAll() = store.deleteAll()
            }
            container.conversations.init()
            if (store.needsBackfill) {
                runCatching {
                    container.conversations.forEachSaved { conv -> store.syncConversation(conv.id, HistoryRecords.of(conv)) }
                    store.markBackfilled()
                }.onFailure { android.util.Log.w("IrisHistory", "backfill failed", it) }
            }
        }
    }

    /** 终止温度: a model is loaded, a reply / GUI task / image is generating. */
    private fun thermalActive(): Boolean =
        container.engine.state.value !is EngineState.Idle ||
            container.engine.readyModel != null ||
            ImageGenEngines.get(this).busy

    private fun checkThermalCutoff(tempC: Float) {
        val pm = getSystemService(android.os.PowerManager::class.java)
        val status = runCatching { pm?.currentThermalStatus ?: 0 }.getOrDefault(0)
        val headroom = if (android.os.Build.VERSION.SDK_INT >= 30) runCatching { pm?.getThermalHeadroom(10) ?: Float.NaN }.getOrDefault(Float.NaN) else Float.NaN
        if (!ThermalCutoff.check(tempC, status, headroom, thermalActive())) return
        // an MNN prefill cannot be interrupted, so the unload waits for it — say so.
        val waiting = runCatching { container.engine.busyNow }.getOrDefault(false)
        val msg = if (waiting) ThermalCutoff.noticeWaiting(tempC) else ThermalCutoff.notice(tempC)
        android.util.Log.w("IrisThermal", msg)
        container.scope.launch {
            // Stop everything first (GUI agent, every engine generation, image gen), then unload.
            runCatching { container.gui.stop() }
            runCatching { container.engine.cancelAll() }
            val img = ImageGenEngines.get(this@IrisApp)
            runCatching { img.cancel() }
            runCatching { container.engine.unload("温度过高") }
            runCatching { container.recognizer.release() }
            runCatching { container.synthesizer.release() }
            runCatching { container.translator.release() }   // the offline translation model too
            launch(Dispatchers.IO) { runCatching { img.release() } }
        }
        HintLog.add(msg, HintLog.Source.SYSTEM)
        android.os.Handler(mainLooper).post {
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::container.isInitialized) return // :imagegen / :restart processes have no container
        // The system is under real memory pressure while we are in the background: release the
        // speech models first (cheap to reload); the LLM itself follows the idle-unload policy.
        if (level >= TRIM_MEMORY_BACKGROUND) {
            container.scope.launch {
                container.recognizer.release()
                container.synthesizer.release()
                container.translator.release()
            }
        }
    }
}
