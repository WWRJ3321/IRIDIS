package com.iris.localai.agent.core

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.agent.mcp.McpManager
import com.iris.localai.agent.tools.ChatModelYield
import com.iris.localai.imagegen.ImageGenRepository
import com.iris.localai.imagegen.ImageModel
import com.iris.localai.imagegen.RepositoryImageGenBackend
import com.iris.localai.imagegen.TagLibrary
import com.iris.localai.knowledge.KnowledgeBase
import com.iris.localai.memory.AndroidSqlDriver
import com.iris.localai.memory.HistorySearchAdapter
import com.iris.localai.memory.HistoryStore
import com.iris.localai.memory.MemoryDocs
import com.iris.localai.memory.MemorySettings
import com.iris.localai.agent.tools.*
import com.iris.localai.agent.web.*
import com.iris.localai.agent.workspace.*
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class Permission(val label: String) {
    ALLOW("允许"), ASK("询问"), DENY("拒绝");

    companion object {
        fun parse(s: String?): Permission? = entries.firstOrNull { it.name.equals(s?.trim(), ignoreCase = true) }
    }
}

/** The user's answer in the in-chat confirmation (允许一次 / 总是允许 / 拒绝). */
enum class UserDecision { ALLOW_ONCE, ALWAYS_ALLOW, DENY }

/**
 * agent settings, stored apart from [com.iris.localai.data.AppSettings] (own preferences
 * file `iris_agent`, key `agent`) so no existing key changes. Unknown keys are ignored.
 */
@Serializable
data class AgentSettings(
    /** Chat mode: false = 对话 (no tools, ≤ 1.8.0 behaviour), true = 智能体. Default 对话. */
    val agentMode: Boolean = false,
    /** Tool name → on/off; missing = the tool's default ([AgentTool.defaultEnabled]). */
    val enabled: Map<String, Boolean> = emptyMap(),
    /** Tool name → "ALLOW" / "ASK" / "DENY"; missing = [PermissionPolicy.defaultFor]. */
    val permissions: Map<String, String> = emptyMap(),
    /** Tool calls per reply before the agent must answer. */
    val maxSteps: Int = DEFAULT_MAX_STEPS,
    /** workspace location, [WorkspaceLocation] name (default 下载/IRISLocalAI). */
    val workspace: String = WorkspaceLocation.DOWNLOADS.name,
    /** persisted SAF grant of Download/IRISLocalAI (read files the app did not create); null = none. */
    val workspaceTreeUri: String? = null,
    /** real path of the 自定义位置 workspace (used when [workspace] = CUSTOM). */
    val customWorkspace: String = "",
    /** [SearchProvider] name for web_search, and the SearXNG address. 2.0.0 default 谷歌（浏览器）. */
    val searchProvider: String = SearchProvider.DEFAULT.name,
    /** true once the user picked a provider in settings (an untouched AUTO is moved to the new default). */
    val searchProviderChosen: Boolean = false,
    val searxUrl: String = "",
    /** 按需载入: phone / scheduling tools are listed by name until activated. */
    val lazyTools: Boolean = true,
    /** 计划模式: multi-step tasks are planned first and wait for the user's OK. */
    val planFirst: Boolean = false,
    /** generate_image 用的生图模型 id；空 = 自动。 */
    val imageModel: String = "",
    /** 内存不够时先卸载文本模型，生完再装回。 */
    val imageMakeRoom: Boolean = true,
    /** 先问清楚：任务/生图信息不足时先追问 1–2 句再动手。默认开。 */
    val askFirst: Boolean = true,
    /** 生图低内存模式：先卸文本模型、长边 ≤768、VAE 放 CPU、用完即放；NPU 分阶段加载。默认按内存（[imageLowMemOn]）。 */
    val imageLowMem: Boolean = false,
    /** 2.7.1：用户动过低内存开关（没动过 = 按本机内存，低于约 9.5 GB 默认开）。 */
    val imageLowMemSet: Boolean = false,
    /** 提示词扩写：短描述自动补全（生图页用已加载文本模型，没有就用规则模板）。默认开。 */
    val imagePromptExpand: Boolean = true,
) {
    /** 4.0.0 Beta4 第3包：去掉的「自建 SearXNG」按默认生效（[SearchProvider.effective]）。 */
    val search: SearchProvider get() = SearchProvider.effective(SearchProvider.parse(searchProvider))
    /** 生效的低内存模式（用户设过用用户的，否则按本机内存）。 */
    val imageLowMemOn: Boolean get() = com.iris.localai.imagegen.ImageLowMem.effective(imageLowMemSet, imageLowMem)
    /** 实际上限：设成「无限」时不封顶（用户随时能停）。 */
    val stepLimit: Int get() = AgentSettings.effective(maxSteps)
    val unlimitedSteps: Boolean get() = maxSteps >= UNLIMITED
    val workspaceLocation: WorkspaceLocation get() = WorkspaceLocation.parse(workspace)

    fun isEnabled(tool: AgentTool): Boolean = enabled[tool.name] ?: tool.defaultEnabled
    fun permission(tool: AgentTool): Permission = PermissionPolicy.effective(tool, this)

    /** settings stored before 2.0 with the old default AUTO, never changed by the user → 谷歌（浏览器）. */
    fun migrated(): AgentSettings =
        (if (!searchProviderChosen && searchProvider == SearchProvider.AUTO.name) copy(searchProvider = SearchProvider.DEFAULT.name) else this)
            .retiredSearch406().renamed371()

    /** 4.0.0 Beta4 第3包：选过「自建 SearXNG」的改成默认（谷歌）；searxUrl 留着不用，无害。 */
    fun retiredSearch406(): AgentSettings =
        if (SearchProvider.parse(searchProvider) in SearchProvider.RETIRED) copy(searchProvider = SearchProvider.DEFAULT.name) else this

    /**
     * 3.7.1：旧工具名的开关 / 权限搬到新名字上（只在新名字还没设过时）。list ← list_dir / search_local / read_file，
     * read ← read_file，write ← write_file，edit ← edit_file，web ← web_search。旧键留着（降级回 3.7.0 还认）。
     */
    fun renamed371(): AgentSettings {
        fun <V> carry(m: Map<String, V>): Map<String, V> {
            val out = LinkedHashMap(m)
            for ((new, olds) in RENAMED_371) if (new !in out) olds.firstNotNullOfOrNull { m[it] }?.let { out[new] = it }
            return out
        }
        val e = carry(enabled); val p = carry(permissions)
        return if (e == enabled && p == permissions) this else copy(enabled = e, permissions = p)
    }

    fun sanitized(): AgentSettings = copy(
        maxSteps = maxSteps.coerceIn(MIN_STEPS, UNLIMITED),
        enabled = enabled.filterKeys { AgentTools.byName(it) != null },
        permissions = permissions.filter { (k, v) -> AgentTools.byName(k) != null && Permission.parse(v) != null },
        workspace = WorkspaceLocation.parse(workspace).name,
    )

    companion object {
        /** 3.7.1 新工具名 ← 旧工具名（按顺序取第一个设过的）。 */
        val RENAMED_371: Map<String, List<String>> = mapOf(
            "list" to listOf("list_dir", "search_local", "read_file"),
            "read" to listOf("read_file"),
            "write" to listOf("write_file"),
            "edit" to listOf("edit_file", "write_file"),
            "web" to listOf("web_search"),
        )
        const val DEFAULT_MAX_STEPS = 8
        const val MIN_STEPS = 1
        const val MAX_STEPS = 20
        /** 3.6.3（RJ 12-14「工具调用限制次数可以调至无限」）：滑块最右一格 = 无限（存成 21）。 */
        const val UNLIMITED = MAX_STEPS + 1
        /** 3.6.4：同一工具、同样参数连续这么多次就收尾（防小模型原地打转）。 */
        const val REPEAT_STOP = 4
        fun effective(steps: Int): Int = if (steps >= UNLIMITED) Int.MAX_VALUE else steps
    }
}

/**
 * Permission rules (OpenCode-style allow / ask / deny per tool). Defaults: reading and pure
 * tools allow; writing, editing, deleting and network ask. Pure, unit-tested.
 */
object PermissionPolicy {
    fun defaultFor(risk: ToolRisk): Permission = when (risk) {
        ToolRisk.SAFE, ToolRisk.READ -> Permission.ALLOW
        ToolRisk.WRITE, ToolRisk.DELETE, ToolRisk.NETWORK, ToolRisk.MEMORY -> Permission.ASK
    }

    fun effective(tool: AgentTool, s: AgentSettings): Permission =
        Permission.parse(s.permissions[tool.name]) ?: tool.defaultPermission ?: defaultFor(tool.risk)

    /** The settings after the user answered a confirmation: only 总是允许 is remembered. */
    fun afterDecision(s: AgentSettings, tool: AgentTool, d: UserDecision): AgentSettings =
        if (d == UserDecision.ALWAYS_ALLOW) s.copy(permissions = s.permissions + (tool.name to Permission.ALLOW.name)) else s

    /** Whether this call may run, given the setting and (for ASK) the user's answer. */
    fun mayRun(p: Permission, decision: UserDecision?): Boolean = when (p) {
        Permission.ALLOW -> true
        Permission.DENY -> false
        Permission.ASK -> decision == UserDecision.ALLOW_ONCE || decision == UserDecision.ALWAYS_ALLOW
    }
}

class AgentSettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("iris_agent", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AgentSettings> = _settings.asStateFlow()
    val current: AgentSettings get() = _settings.value

    fun update(block: (AgentSettings) -> AgentSettings) = synchronized(lock) {
        val next = block(_settings.value).sanitized()
        if (next == _settings.value) return@synchronized
        _settings.value = next
        prefs.edit().putString(KEY, json.encodeToString(AgentSettings.serializer(), next)).apply()
    }

    private fun read(): AgentSettings = prefs.getString(KEY, null)
        ?.let { runCatching { json.decodeFromString(AgentSettings.serializer(), it) }.getOrNull() }
        ?.migrated()?.sanitized() ?: AgentSettings()

    private companion object { const val KEY = "agent" }
}

/** App-wide agent state: settings, the sandboxed workspace and its undo history. */
class AgentContainer(context: Context) {
    val settings = AgentSettingsRepository(context)
    /** remote MCP servers; their enabled tools join the 9 built-in ones (capped). */
    val mcp = McpManager(context).also { m -> AgentTools.mcp = { m.injected().injected } }
    /** location; since 1.10.0 used when 应用私有目录 is chosen or Download is unavailable. */
    val privateRoot = java.io.File(context.filesDir, "workspace")
    private val ctx = context.applicationContext ?: context

    private class Ws(val choice: WorkspaceChoice, val sandbox: WorkspaceSandbox)

    private fun resolveWorkspace(): Ws {
        val loc = settings.current.workspaceLocation
        val downloads = runCatching { android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS) }.getOrNull()
        val state = runCatching { android.os.Environment.getExternalStorageState() }.getOrNull()
        val choice = WorkspaceResolver.resolve(loc, downloads, state, privateRoot,
            customPath = settings.current.customWorkspace, allFiles = hasAllFilesAccess(), volumes = storageVolumes())
            .let { ch -> ch.customProblem?.let { p -> ch.copy(fallbackReason = customReason(p)) } ?: ch }
        noteCustomFallback(choice)
        val sb = runCatching { WorkspaceSandbox(choice.root) }.getOrElse {
            WorkspaceSandbox(privateRoot).also { return Ws(WorkspaceChoice(loc, WorkspaceLocation.PRIVATE, privateRoot, "无法使用 ${choice.root.path}，智能体工作区暂时改用应用私有目录",
                appRoot = WorkspaceResolver.privateAppRoot(privateRoot)), it) }
        }
        return Ws(choice, sb)
    }

    private val ws = MutableStateFlow(resolveWorkspace())
    /** the workspace in use (location, real path, fallback reason). */
    private val workspaceFlow = MutableStateFlow(ws.value.choice)
    val workspace: StateFlow<WorkspaceChoice> = workspaceFlow.asStateFlow()

    /** The sandbox of the current workspace (changes when the location setting changes). */
    val sandbox: WorkspaceSandbox get() = ws.value.sandbox

    /**
     * the resource root holding skills/ and knowledge/ — `Download/IRIDIS` (beside the sandbox
     * `Download/IRIDIS/workspace`) or `filesDir/iridis` in 应用私有目录 mode. Never handed to a tool.
     */
    val appRoot: java.io.File get() = ws.value.choice.appRoot

    /** Re-resolves the location (after the setting changed, or storage came back). */
    fun refreshWorkspace() {
        val next = resolveWorkspace()
        ws.value = next
        workspaceFlow.value = next.choice
        changed()
    }

    /** mounted storage roots (internal shared storage + SD cards / USB) for the folder picker. */
    fun storageVolumes(): List<java.io.File> = runCatching {
        val sm = ctx.getSystemService(android.os.storage.StorageManager::class.java)
        sm.storageVolumes.filter { it.state == android.os.Environment.MEDIA_MOUNTED }.mapNotNull { it.directory }
    }.getOrNull()?.takeIf { it.isNotEmpty() } ?: listOf(android.os.Environment.getExternalStorageDirectory())

    /** Download/IRIDIS (only its workspace/ may be picked as a custom folder). */
    fun iridisRoot(): java.io.File? = runCatching {
        WorkspaceResolver.downloadsRoot(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS))
    }.getOrNull()

    fun validateCustom(path: String): CustomWorkspace.Problem? =
        CustomWorkspace.validate(path, hasAllFilesAccess(), storageVolumes(), iridisRoot())

    fun customReason(p: CustomWorkspace.Problem): String = I18n.s(when (p) {
        CustomWorkspace.Problem.BLANK -> R.string.ws233_p_blank
        CustomWorkspace.Problem.NO_ACCESS -> R.string.ws233_p_access
        CustomWorkspace.Problem.NOT_ABSOLUTE, CustomWorkspace.Problem.OUTSIDE_STORAGE -> R.string.ws233_p_outside
        CustomWorkspace.Problem.VOLUME_ROOT -> R.string.ws233_p_root
        CustomWorkspace.Problem.APP_DATA -> R.string.ws233_p_android
        CustomWorkspace.Problem.RESERVED -> R.string.ws233_p_reserved
        CustomWorkspace.Problem.NOT_WRITABLE -> R.string.ws233_p_write
    }) + I18n.s(R.string.ws233_fallback)

    /** one toast per custom path when it had to fall back (shown again only after it worked once). */
    private fun noteCustomFallback(choice: WorkspaceChoice) {
        if (choice.requested != WorkspaceLocation.CUSTOM) return
        val prefs = ctx.getSharedPreferences("iris_agent", Context.MODE_PRIVATE)
        val path = settings.current.customWorkspace
        if (choice.location == WorkspaceLocation.CUSTOM) { prefs.edit().remove(CUSTOM_TOAST_KEY).apply(); return }
        if (prefs.getString(CUSTOM_TOAST_KEY, null) == path) return
        prefs.edit().putString(CUSTOM_TOAST_KEY, path).apply()
        val text = choice.fallbackReason ?: return
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { android.widget.Toast.makeText(ctx, text, android.widget.Toast.LENGTH_LONG).show() }
        }
    }

    /** use [path] (already validated) as the agent workspace. */
    fun setCustomWorkspace(path: String) {
        val canon = CustomWorkspace.canonical(path)?.path ?: path
        settings.update { it.copy(workspace = WorkspaceLocation.CUSTOM.name, customWorkspace = canon) }
        refreshWorkspace()
    }

    fun setWorkspaceLocation(loc: WorkspaceLocation) {
        settings.update { it.copy(workspace = loc.name) }
        refreshWorkspace()
        // the newly chosen place may still have the old layout.
        runCatching { migrateLayout() }.getOrNull()?.let { r -> StorageLayout.notice(r)?.let { workspaceNote.value = it } }
        runCatching { migrateV3() }.getOrNull()?.let { r -> IridisLayout.notice(r)?.let { workspaceNote.value = it } }
    }

    /**
     * 3.7.1：第三版布局迁移（[IridisLayout]）——skills/ knowledge/ characters/ 进 config/，旧 config/ 的备份 / 日志进 backup/，
     * 有全部文件访问时记忆也进 config/memory。只在看得到全部文件时做（全部文件访问，或私有目录模式），否则一切照旧。
     * 在后台线程调用。返回 null = 没做什么。
     */
    @Synchronized
    fun migrateV3(): StorageLayout.Result? {
        val c = ws.value.choice
        val root = c.appRoot
        val privateMode = c.location == WorkspaceLocation.PRIVATE
        val allFiles = hasAllFilesAccess()
        var result: StorageLayout.Result? = null
        if (!IridisLayout.isV3(root)) {
            if (!privateMode && !allFiles) return null
            if (!root.isDirectory && !root.mkdirs()) return null
            val r = IridisLayout.migrate(root)
            if (r.ok) IridisLayout.writeMarker(root)
            if (r.moved > 0) { skills.invalidate(); changed() }
            result = r.takeIf { it.moved > 0 || !it.ok }
        }
        // 记忆：下载/IRIDIS + 全部文件访问 才放进 config/memory（RJ：没给全部文件权限时仍留私有）
        if (!privateMode && allFiles && IridisLayout.isV3(root) && memoryDocsDir != IridisLayout.sharedMemoryDir(root)) {
            val priv = java.io.File(ctx.filesDir, "memory")
            if (IridisLayout.migrateMemory(priv, root)) {
                runCatching { java.io.File(IridisLayout.sharedMemoryDir(root), IridisLayout.SHARED_FLAG).writeText("1\n") }
                switchMemory(IridisLayout.sharedMemoryDir(root))
            }
        }
        return result
    }

    /**
     * SAF grant of Download/IRIDIS (files the app did not create), only while the workspace is in Download.
     * the agent's view is limited to `workspace/` inside the tree.
     */
    fun externalFiles(): ExternalFiles? = saf(SafPaths.WORKSPACE)

    /** the whole granted tree, for the 知识库 (knowledge/) and the one-time move — never for tools. */
    private fun externalRoot(): SafWorkspaceFiles? = saf(SafPaths.ROOT)

    /** 3.7.1：知识库经 SAF 读写时的基准（v3 = config/，之前 = 根）。 */
    private fun externalConfig(): SafWorkspaceFiles? = saf(if (IridisLayout.isV3(appRoot)) listOf(IridisLayout.CONFIG) else SafPaths.ROOT)

    private fun saf(base: List<String>): SafWorkspaceFiles? {
        if (ws.value.choice.location != WorkspaceLocation.DOWNLOADS) return null
        val uri = settings.current.workspaceTreeUri?.let { runCatching { android.net.Uri.parse(it) }.getOrNull() } ?: return null
        val granted = runCatching { ctx.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission } }.getOrDefault(false)
        return if (granted) SafWorkspaceFiles(ctx, uri, base) else null
    }

    /**
     * one-time move of the user files at the root of Download/IRIDIS (the 2.1.0 workspace) into
     * Download/IRIDIS/workspace — everything except [StorageLayout.RESERVED]. Uses direct File access,
     * then the SAF grant for what File access cannot see. The marker is written only when the app saw
     * everything (全部文件访问 or SAF) and nothing failed, otherwise it runs again next time.
     * 应用私有目录 mode: moves skills/ and knowledge/ out of filesDir/workspace into filesDir/iridis once.
     * [force] ignores the marker (after the old IRISLocalAI folder was copied into the root).
     * Call off the main thread. Returns null when nothing was attempted.
     */
    @Synchronized
    fun migrateLayout(force: Boolean = false): StorageLayout.Result? {
        val c = ws.value.choice
        val root = c.appRoot
        if (!force && StorageLayout.markerExists(root)) return null
        if (c.location == WorkspaceLocation.PRIVATE) {
            val r = StorageLayout.extract(c.root, root)
            if (r.ok && root.isDirectory) StorageLayout.writeMarker(root)
            if (r.moved > 0) { skills.invalidate(); changed() }
            return r.takeIf { it.moved > 0 || !it.ok }
        }
        val direct = StorageLayout.migrate(root)
        val tree = externalRoot()
        val r = StorageLayout.combine(direct, tree?.migrateLayout())
        if (StorageLayout.complete(r, fullView = hasAllFilesAccess() || tree != null)) StorageLayout.writeMarker(root)
        if (r.moved > 0) changed()
        return r.takeIf { it.moved > 0 || !it.ok }
    }

    /**
     * Copies the 1.9.0 private workspace into Download/IRISLocalAI once (originals deleted only after
     * a verified copy). Returns null when there was nothing to do.
     */
    fun migrateIfNeeded(): MigrationResult? {
        val prefs = ctx.getSharedPreferences("iris_agent", Context.MODE_PRIVATE)
        if (prefs.getBoolean(MIGRATED_KEY, false)) return null
        val c = ws.value.choice
        if (c.location != WorkspaceLocation.DOWNLOADS) return null // try again once Download is in use
        val hasFiles = privateRoot.walkTopDown().any { it.isFile }
        val r = if (hasFiles) WorkspaceMigration.migrate(privateRoot, c.root) else MigrationResult(0, 0, 0, 0)
        if (r.ok) prefs.edit().putBoolean(MIGRATED_KEY, true).apply()
        if (hasFiles) changed()
        return r.takeIf { hasFiles }
    }

    /** one-line hint when the old Download/IRISLocalAI folder could not be moved; null = none. */
    private val legacyHintFlow = MutableStateFlow<String?>(null)
    val legacyFolderHint: StateFlow<String?> = legacyHintFlow.asStateFlow()

    /**
     * moves Download/IRISLocalAI (1.10.0 – 2.0.0) into Download/IRIDIS once, decided by
     * [LegacyWorkspace.decide]. The old folder is removed only after a verified, complete copy.
     * Call from a background thread. Returns the copy result when something was copied.
     */
    fun migrateLegacyFolder(): MigrationResult? {
        val c = ws.value.choice
        val downloads = runCatching { android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS) }.getOrNull()
        if (downloads == null) { legacyHintFlow.value = null; return null }
        val old = LegacyWorkspace.legacyRoot(downloads)
        val oldExists = old.isDirectory
        val visible = if (oldExists) old.walkTopDown().count { it.isFile && it.canRead() } else 0
        val allFiles = android.os.Build.VERSION.SDK_INT < 30 || runCatching { android.os.Environment.isExternalStorageManager() }.getOrDefault(false)
        // the old folder is copied into the resource root, then [migrateLayout] moves it into workspace/.
        // App-managed models/ and voice/ do not count as user files.
        val target = c.appRoot
        val newHasFiles = c.location == WorkspaceLocation.DOWNLOADS && target.listFiles().orEmpty()
            .filter { !StorageLayout.isInternal(it.name) && !it.name.equals(StorageLayout.MODELS, true) && !it.name.equals(StorageLayout.VOICE, true) }
            .any { f -> f.walkTopDown().any { it.isFile && !StorageLayout.isInternal(it.name) } }
        val action = LegacyWorkspace.decide(c.location == WorkspaceLocation.DOWNLOADS, oldExists, visible, allFiles, newHasFiles)
        var result: MigrationResult? = null
        legacyHintFlow.value = when (action) {
            LegacyWorkspace.Action.NONE -> null
            LegacyWorkspace.Action.HINT -> LegacyWorkspace.HINT
            LegacyWorkspace.Action.DELETE_OLD -> { runCatching { old.deleteRecursively() }; null }
            LegacyWorkspace.Action.MIGRATE -> {
                val r = WorkspaceMigration.migrate(old, target)
                result = r
                val left = old.walkTopDown().any { it.isFile }
                if (r.ok && !left) runCatching { old.deleteRecursively() }
                changed()
                if (r.copied > 0) runCatching { migrateLayout(force = true) }
                LegacyWorkspace.afterMigrate(r, left)
            }
        }
        return result
    }

    /** a saved SAF grant that is not Download/IRIDIS (e.g. the old IRISLocalAI tree) is released and forgotten. */
    fun clearStaleTreeGrant() {
        val saved = settings.current.workspaceTreeUri ?: return
        val uri = runCatching { android.net.Uri.parse(saved) }.getOrNull()
        val docId = uri?.let { SafWorkspaceFiles.treeDocId(it) }
        if (WorkspaceResolver.isWorkspaceTree(docId)) return
        if (uri != null) runCatching {
            ctx.contentResolver.releasePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        settings.update { it.copy(workspaceTreeUri = null) }
    }

    /** One-off workspace message (migration result) for the chat notice / settings page; null = none. */
    val workspaceNote = MutableStateFlow<String?>(null)

    val undo = UndoStore(java.io.File(context.filesDir, "agent-undo"))
    private val fetcher = HttpWebFetcher()
    val browser by lazy { WebViewBrowser(appContextForTools) }
    /** 4.0.1 第2包：试运行网页用的窗口（每次新建）。 */
    private val preview by lazy { WebPreview(appContextForTools) }
    private val appContextForTools: Context = context.applicationContext ?: context

    /** phone intents and skills (built-in assets + workspace/skills). */
    val phone: PhoneActions by lazy { AndroidPhoneActions(appContextForTools) }
    /** plans by conversation. */
    val plans: PlanStore by lazy { Plans.of(appContextForTools) }
    val skills: SkillCatalog by lazy {
        val am = appContextForTools.assets
        val builtIn by lazy {
            runCatching { am.list(SkillCatalog.DIR).orEmpty().mapNotNull { d ->
                runCatching { am.open("${SkillCatalog.DIR}/$d/${SkillCatalog.FILE}").bufferedReader().use { it.readText() } }.getOrNull()
                    ?.let { SkillCatalog.parse(d, it, "内置") }
            } }.getOrDefault(emptyList())
        }
        // user skills in Download/IRIDIS/skills (or filesDir/iridis/skills) — outside the sandbox.
        SkillCatalog({ builtIn }, { IridisLayout.configRoot(appRoot) })
    }

    /** Bumped after any workspace change so the file browser and the undo row refresh. */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()
    fun changed() { _revision.value++ }

    fun env(): ToolEnv = ToolEnv(sandbox, undo, fetcher = fetcher, external = externalFiles())

    // ---- 1.10.0: long-term memory + raw history ----

    /**
     * USER.md / MEMORY.md (memory.json) in filesDir/memory — outside the workspace, so file tools can't change them.
     * 3.7.1：迁移过且有全部文件访问时在 下载/IRIDIS/config/memory（智能体只读看得到，写入仍只经 memory 工具）。
     */
    @Volatile var memoryDocsDir: java.io.File = IridisLayout.memoryDir(ws.value.choice.appRoot,
        // 搬过去之后即使收回了全部文件访问，App 自己建的文件仍读得到，所以这里不再看权限
        ws.value.choice.location != WorkspaceLocation.PRIVATE, java.io.File(context.filesDir, "memory"))
        private set
    @Volatile var memoryDocs: MemoryDocs = MemoryDocs(memoryDocsDir)
        private set

    private fun switchMemory(dir: java.io.File) {
        memoryDocsDir = dir
        memoryDocs = MemoryDocs(dir)
        memoryChanged()
    }
    val memorySettings = MemorySettingsRepository(context)

    private val appContext = context.applicationContext ?: context
    /** Opened on first use (off the main thread); null when the database cannot be opened. */
    val history: HistoryStore? by lazy {
        runCatching {
            val db = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(appContext.getDatabasePath("iris_history.db").apply { parentFile?.mkdirs() }, null)
            HistoryStore(AndroidSqlDriver(db))
        }.onFailure { android.util.Log.w("IrisHistory", "history store unavailable", it) }.getOrNull()
    }

    /**
     * 知识库, index in filesDir/knowledge/index.json. 2.1.1: the files are in Download/IRIDIS/knowledge
     * (or filesDir/iridis/knowledge), outside the sandbox; kb_search reaches them only through this.
     */
    val knowledge = KnowledgeBase({ IridisLayout.configRoot(appRoot) }, java.io.File(context.filesDir, "knowledge/index.json"), { externalConfig() })

    /** Memory changed in settings or by the tool: bumps so the 记忆 page re-reads. */
    private val _memoryRevision = MutableStateFlow(0)
    val memoryRevision: StateFlow<Int> = _memoryRevision.asStateFlow()
    fun memoryChanged() {
        _memoryRevision.value++
        // 4.0.0 Beta7 第9包（A6）：删 / 改了「关于你 / 偏好」→ 已冻结的记忆快照作废，下一条消息重取（同清空记忆的做法）。
        if (runCatching { memoryDocs.store.consumeFixedChange() }.getOrDefault(false)) memorySettings.update { it.copy(epoch = it.epoch + 1) }
        // 3.7.1：记忆在 config/memory 时顺手写一份 USER.md / MEMORY.md（给人在文件管理器里看；内容以 memory.json 为准）
        val dir = memoryDocsDir
        if (dir.parentFile?.name == IridisLayout.CONFIG) Thread({
            runCatching {
                java.io.File(dir, "USER.md").writeText(memoryDocs.read(com.iris.localai.memory.MemoryTarget.USER))
                java.io.File(dir, "MEMORY.md").writeText(memoryDocs.read(com.iris.localai.memory.MemoryTarget.MEMORY))
            }
        }, "iris-memory-mirror").start()
    }

    /** 4.0.0 Beta7 第9包（A11）：记忆文件放在公共「下载/IRIDIS/config/memory」里（其它有存储权限的应用可能读到）。 */
    val memoryShared: Boolean get() = memoryDocsDir.parentFile?.name == IridisLayout.CONFIG

    /** 3.7.1：智能体看到的只读 config/。 */
    fun configView(): ConfigView = ConfigView(appRoot, {
        val cr = IridisLayout.configRoot(appRoot)
        mapOf(
            "knowledge" to java.io.File(cr, StorageLayout.KNOWLEDGE),
            "characters" to java.io.File(cr, StorageLayout.CHARACTERS),
            "skills" to java.io.File(cr, StorageLayout.SKILLS),
            "memory" to memoryDocsDir,
        )
    }, {
        if (!memorySettings.current.enabled) emptyMap()
        else mapOf("USER.md" to memoryDocs.read(com.iris.localai.memory.MemoryTarget.USER), "MEMORY.md" to memoryDocs.read(com.iris.localai.memory.MemoryTarget.MEMORY))
    })

    private val downloader = SafeWebDownloader()

    /** Tool environment of one agent reply in [conversationId]. */
    fun env(conversationId: String, exclude: Set<String>, llm: ChunkLlm? = null, chunkTokens: Int = 1200, enabledTools: List<AgentTool> = emptyList(), outputTokens: Int = 900, vision: Boolean = false,
        /** 4.0.2（M7）：无痕 / 角色卡对话——memory 工具不可用。 */
        memoryOff: Boolean = false): ToolEnv = ToolEnv(
        sandbox, undo, fetcher = fetcher, outputTokens = outputTokens,
        history = history?.let { HistorySearchAdapter(it) },
        memory = memoryDocs.takeIf { memorySettings.current.enabled && !memoryOff },
        memoryOn = { memorySettings.current.enabled && !memoryOff },
        conversationId = conversationId, recallExclude = exclude,
        external = externalFiles(),
        accessHint = accessHint(),
        browser = browser,
        searchProvider = settings.current.search,
        searxUrl = settings.current.searxUrl,
        searchBrowser = browser,
        phone = phone,
        skills = skills,
        plans = plans,
        enabledTools = enabledTools,
        llm = llm,
        chunkTokens = chunkTokens,
        knowledge = object : KnowledgeSearch {
            override fun search(query: String, limit: Int) = knowledge.search(query, limit)
            override fun cite(files: Collection<String>) = knowledge.cite(files)
            // 4.0.0 Beta6（M4-a）：智能体也走混合检索（以前只有关键词，装了嵌入模型也用不上），并能拼相邻段
            override fun hybrid(query: String, limit: Int) = knowledge.searchHybrid(query, limit)
            override fun chunks(file: String) = knowledge.chunksOf(file)
        },
        imageGen = imageGen,
        imageModelId = settings.current.imageModel,
        imageMakeRoom = settings.current.imageMakeRoom,
        imageLowMem = settings.current.imageLowMemOn,
        imageExpand = settings.current.imagePromptExpand,
        imageTags = { TagLibrary.tags(appContextForTools) },
        gui = gui,
        config = configView(),
        vision = vision,
        downloader = downloader,
        preview = preview,
    )

    /**
     * whether a runnable image model is downloaded (generate_image is listed only then).
     * Re-checked at most once a minute so the prompt (and its KV cache) does not flip turn by turn.
     */
    fun imageGenOnCached(): Boolean {
        val now = System.currentTimeMillis()
        imageGenOn?.let { if (now - imageGenChecked < 60_000L) return it }
        imageGenChecked = now
        return runCatching { imageGen.runnableModels().isNotEmpty() }.getOrDefault(false).also { imageGenOn = it }
    }
    @Volatile private var imageGenOn: Boolean? = null
    @Volatile private var imageGenChecked = 0L

    /** `screen`'s backend (set by the app container: GuiAgentRunner). */
    @Volatile var gui: GuiTaskBackend? = null

    /** unloads / reloads the chat model around a large image (set by the app container). */
    @Volatile var chatYield: ChatModelYield? = null

    /** generate_image's backend (生图 repository + engine). */
    private val imageGen: ImageGenBackend by lazy {
        RepositoryImageGenBackend(ImageGenRepository(appContext), yielder = { chatYield },
            warnPopups = { (appContext as? com.iris.localai.IrisApp)?.container?.settings?.current?.warnPopups ?: true })
    }

    /** downloaded image models generate_image can use (设置 › 智能体 › 生图). */
    fun imageModels(): List<ImageModel> = runCatching { imageGen.runnableModels() }.getOrDefault(emptyList())

    /** whether the app holds 全部文件访问 (MANAGE_EXTERNAL_STORAGE, Android 11+). */
    fun hasAllFilesAccess(): Boolean = runCatching { android.os.Environment.isExternalStorageManager() }.getOrDefault(false)

    /** hint for the model when user-placed files may be hidden by scoped storage. */
    fun accessHint(): String? =
        if (ws.value.choice.location == WorkspaceLocation.DOWNLOADS && !hasAllFilesAccess())
            "if the user put this file in the folder themselves, tell them to turn on 全部文件访问 in 设置›智能体"
        else null

    private companion object {
        const val MIGRATED_KEY = "workspace_migrated_v1"; const val CUSTOM_TOAST_KEY = "custom_ws_fallback_toast"
    }
}

/** memory / compaction settings: same prefs file as the agent (`iris_agent`), own key `memory`. */
class MemorySettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("iris_agent", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<MemorySettings> = _settings.asStateFlow()
    val current: MemorySettings get() = _settings.value

    fun update(block: (MemorySettings) -> MemorySettings) = synchronized(lock) {
        val next = block(_settings.value)
        if (next == _settings.value) return@synchronized
        _settings.value = next
        prefs.edit().putString(KEY, json.encodeToString(MemorySettings.serializer(), next)).apply()
    }

    private fun read(): MemorySettings {
        val stored = prefs.getString(KEY, null)
            ?.let { runCatching { json.decodeFromString(MemorySettings.serializer(), it) }.getOrNull() }
            ?: MemorySettings()
        // 2.0.x: 对话模式注入 is on by default now; settings saved under the old default get it once.
        val next = stored.migrated()
        if (next != stored) prefs.edit().putString(KEY, json.encodeToString(MemorySettings.serializer(), next)).apply()
        return next
    }

    private companion object { const val KEY = "memory" }
}
