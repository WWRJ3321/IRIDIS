package com.iris.localai.ui.agent

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.agent.tools.ActivateTool
import com.iris.localai.agent.tools.AgentTool
import com.iris.localai.agent.tools.MemoryTool
import com.iris.localai.agent.tools.ReadFileTool
import com.iris.localai.agent.tools.SearchLocalTool
import com.iris.localai.agent.tools.WriteFileTool
import com.iris.localai.agent.workspace.StorageLayout
import com.iris.localai.ui.components.Chevron
import com.iris.localai.ui.components.Fold
import com.iris.localai.ui.components.IrisMenu
import com.iris.localai.ui.components.IrisMenuItem
import com.iris.localai.ui.components.IrisSwitch
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.ui.tour.TourId
import com.iris.localai.ui.tour.tourTarget
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.Check
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.localai.IrisApp
import com.iris.localai.agent.core.AgentSettings
import com.iris.localai.agent.tools.AgentTools
import com.iris.localai.agent.core.Permission
import com.iris.localai.agent.workspace.WorkspaceLocation
import com.iris.localai.agent.workspace.WorkspaceResolver
import com.iris.localai.agent.workspace.SafWorkspaceFiles
import com.iris.localai.agent.tools.listAll
import com.iris.localai.ui.components.ConfirmDialog
import com.iris.localai.ui.components.Divider
import com.iris.localai.ui.components.GroupFootnote
import com.iris.localai.ui.components.IrisDialog
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.components.ScrollBody
import com.iris.localai.ui.components.SectionTitle
import com.iris.localai.ui.components.GroupGap
import com.iris.localai.ui.components.SegmentedControl
import com.iris.localai.ui.components.SettingsGroup
import com.iris.localai.ui.components.SettingsRow
import com.iris.localai.ui.components.SliderRow
import com.iris.localai.ui.components.SubpageScaffold
import com.iris.localai.ui.components.SwitchRow
import com.iris.localai.ui.components.SegmentedRow
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** one-line texts of 设置 › 智能体 (unit-tested). */
object AgentText {
    val PLAN_FIRST: String get() = I18n.s(R.string.agent_82dbde)
    val LAZY: String get() = I18n.s(R.string.agent_088993)
    val NAV: String get() = I18n.s(R.string.agent_7b8eeb)
    val MODE: String get() = I18n.s(R.string.agent_7228e9)
    val STEPS: String get() = I18n.s(R.string.agent_171de9)
    val PERMISSION_NOTE: String get() = I18n.s(R.string.agent_08d02e)
    val TOOLS: String get() = I18n.s(R.string.agent_82e503)
    val WORKSPACE_NOTE: String get() = I18n.s(R.string.agent_3c92e3)
    /** workspace location texts. */
    val LOCATION: String get() = I18n.s(R.string.agent_c637d6)
    val SAF: String get() = I18n.s(R.string.agent_4365e4)
    val SAF_HINT: String get() = I18n.s(R.string.agent_51ab4f)
    val SAF_DONE: String get() = I18n.s(R.string.agent_107ee5)
    val SAF_WRONG: String get() = I18n.s(R.string.agent_4c8ee5)
    fun path(p: String) = I18n.s(R.string.agent_f89c73, p)
    val PERMISSION_OPTIONS = listOf(Permission.ALLOW, Permission.ASK, Permission.DENY)

    // ---- 2.5.0 Beta5: 读写文件 + 本地搜索 as one row (each tool keeps its own enabled / permission key) ----
    // 3.7.1：文件五件套 list / read / write / edit / tidy 一行开关（文案 b371_tool_files*）
    val FILES_LABEL: String get() = I18n.s(R.string.b371_tool_files)
    val FILES_DESC: String get() = I18n.s(R.string.b371_tool_files_sub)
    /** list, read, write, edit, tidy — one switch and one permission value in settings. */
    val FILE_TOOLS: List<AgentTool> get() = listOf(
        com.iris.localai.agent.tools.ListTool, com.iris.localai.agent.tools.ReadTool, com.iris.localai.agent.tools.WriteTool,
        com.iris.localai.agent.tools.EditTool, com.iris.localai.agent.tools.TidyTool,
    )
    /** Tools shown on their own row: not the merged file tools, not 长期记忆 (on 上下文、记忆和知识库), not the internal 载入工具. */
    /** one short line per tool in 设置 (the model still gets the full [AgentTool.description]). */
    private val SHORT = mapOf(
        "plan" to "多步任务先列计划",
        "web_search" to "搜网页和新闻",
        "web_fetch" to "打开网页读文字",
        "browser" to "在内置浏览器里点击、输入",
        "screen" to "看屏幕、代你点按（需无障碍）",
        "skill" to "按需读取技能说明",
        "generate_image" to "本机生图，存到工作区",
        "phone" to "闹钟、日历、打开 App 等手机操作",
        "kb_search" to "检索知识库",
        "recall" to "翻找较早的对话记录",
    )
    fun shortDesc(tool: AgentTool): String = when (tool.name) {
        // 3.7.1：新工具的说明走六语文案
        com.iris.localai.agent.tools.WebTool.name -> I18n.s(R.string.b371_tool_web_sub)
        com.iris.localai.agent.tools.CalculatorTool.name -> I18n.s(R.string.b371_tool_calc_sub)
        com.iris.localai.agent.tools.SearchKnowledgeTool.name -> I18n.s(R.string.b404_tool_kb_short)
        else -> SHORT[tool.name]?.takeIf { I18n.uiLang() == "zh-CN" } ?: tool.description
    }
    fun listedTools(): List<AgentTool> = AgentTools.all.filter { t ->
        FILE_TOOLS.none { it.name == t.name } && t.name != MemoryTool.name && t.name != ActivateTool.name
    } + AgentTools.onDemand // 4.0.0 Beta4：检索知识库（知识库有文件且「应用知识库」开着时才给模型）
    /** 4.0.0 Beta4：设置里的工具名；检索知识库走六语文案，其余沿用 [AgentTool.label]。 */
    fun label(tool: AgentTool): String =
        if (tool.name == com.iris.localai.agent.tools.SearchKnowledgeTool.name) I18n.s(R.string.b404_tool_kb) else tool.label
    fun subtitle(tool: AgentTool): String? =
        if (tool.name == com.iris.localai.agent.tools.SearchKnowledgeTool.name) I18n.s(R.string.b404_tool_kb_sub) else null
    /** 3.7.3：设置里逐个开关的行数（文件五件套算一行）。 */
    fun rows(): List<String> = listOf("files") + listedTools().map { it.name }
    /** 已开几行。 */
    fun onCount(s: AgentSettings): Int = (if (filesOn(s)) 1 else 0) + listedTools().count { s.isEnabled(it) }
    /** 所有内置工具（文件五件套 + 单列的），不含长期记忆 / 载入工具。 */
    fun permTools(): List<AgentTool> = FILE_TOOLS + listedTools()
    /** 「全部允许」：每个工具都是允许。 */
    fun allAllowed(s: AgentSettings): Boolean = permTools().all { s.permission(it) == Permission.ALLOW }
    /** 全部允许 = 都设允许；单条询问 = 去掉逐个设置，回到默认（读类直接执行，写 / 删 / 联网 / 记忆每次确认）。 */
    fun withAllAllowed(s: AgentSettings, all: Boolean): AgentSettings {
        val names = permTools().map { it.name }.toSet()
        return if (all) s.copy(permissions = s.permissions + names.map { it to Permission.ALLOW.name })
        else s.copy(permissions = s.permissions - names)
    }
    /** On while any of the three is on (so the row never hides a tool that can still run). */
    fun filesOn(s: AgentSettings): Boolean = FILE_TOOLS.any { s.isEnabled(it) }
    fun withFilesOn(s: AgentSettings, on: Boolean): AgentSettings = s.copy(enabled = s.enabled + FILE_TOOLS.map { it.name to on })
    /** 拒绝 when all three are denied, 允许 when all three are allowed, otherwise 询问. */
    fun filesPermission(s: AgentSettings): Permission {
        val ps = FILE_TOOLS.map { s.permission(it) }
        return when {
            ps.all { it == Permission.DENY } -> Permission.DENY
            ps.all { it == Permission.ALLOW } -> Permission.ALLOW
            else -> Permission.ASK
        }
    }
    /** 允许 / 拒绝 = all; 询问 = list / read allowed, write / edit / tidy ask. tidy (move / delete) asks every time anyway. */
    fun withFilesPermission(s: AgentSettings, p: Permission): AgentSettings = s.copy(
        permissions = s.permissions + FILE_TOOLS.map { t ->
            t.name to (if (p == Permission.ASK && t.risk == com.iris.localai.agent.tools.ToolRisk.READ) Permission.ALLOW else p).name
        },
    )

    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0)
        else -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0)
    }
}

private data class WsFile(val path: String, val file: File, val size: Long, val modified: Long)

@Composable
fun AgentSettingsPage(
    onBack: () -> Unit, onOpenBrowser: () -> Unit = {}, onOpenFiles: () -> Unit = {},
    /**
     * MCP 服务 opens as its own route in MainActivity's AnimatedContent (push / pop slide and
     * predictive back like every other subpage). null = shown in place (old behaviour).
     */
    onOpenMcp: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val agent = remember { (context.applicationContext as IrisApp).container.agent }
    val s by agent.settings.settings.collectAsStateWithLifecycle()
    val revision by agent.revision.collectAsStateWithLifecycle()
    val ws by agent.workspace.collectAsStateWithLifecycle()
    // the old Download/IRISLocalAI folder could not be moved automatically.
    val legacyHint by agent.legacyFolderHint.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    // MCP 服务 subpage.
    var showMcp by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (showMcp) {
        androidx.activity.compose.BackHandler { showMcp = false }
        McpPage(onBack = { showMcp = false })
        return
    }
    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (!WorkspaceResolver.isWorkspaceTree(SafWorkspaceFiles.treeDocId(uri))) {
            message = AgentText.SAF_WRONG
            return@rememberLauncherForActivityResult
        }
        // write too, so 智能体 can edit files the user put in the folder.
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.onFailure { runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        agent.settings.update { it.copy(workspaceTreeUri = uri.toString()) }
        agent.changed()
        message = AgentText.SAF_DONE
        // with the grant, files the user had put at the root can be moved into workspace/ now.
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { agent.migrateLayout() }.getOrNull() }
            r?.let { StorageLayout.notice(it) }?.let { message = AgentText.SAF_DONE + "\n" + it }
        }
    }

    val files by produceState(emptyList<WsFile>(), revision, ws) {
        value = withContext(Dispatchers.IO) { agent.sandbox.listAll().map { (p, f) -> WsFile(p, f, f.length(), f.lastModified()) } }
    }
    val granted by produceState(false, revision, s.workspaceTreeUri) {
        value = withContext(Dispatchers.IO) { agent.externalFiles() != null }
    }
    val undoInfo by produceState<Pair<Int, String?>>(0 to null, revision) {
        value = withContext(Dispatchers.IO) { agent.undo.count() to agent.undo.peek()?.let { "${it.action} ${it.path}" } }
    }

    SubpageScaffold(I18n.s(R.string.chat_72fbb9), onBack) {
        ScrollBody {
            SectionTitle(I18n.s(R.string.agent_f0789e))
            SettingsGroup(Modifier.tourTarget(TourId.AGENT_MODE)) {
                SwitchRow(I18n.s(R.string.agent_28a44c), s.agentMode, subtitle = AgentText.MODE, icon = IrisIcons.Agent) { on ->
                    agent.settings.update { it.copy(agentMode = on) }
                }
                Divider()
                SliderRow(
                    I18n.s(R.string.agent_c3e1c1), s.maxSteps.toFloat(), AgentSettings.MIN_STEPS.toFloat()..AgentSettings.UNLIMITED.toFloat(),
                    if (s.unlimitedSteps) I18n.s(R.string.b363_unlimited) else I18n.s(R.string.agent_8fdb54, s.maxSteps), subtitle = AgentText.STEPS,
                    steps = AgentSettings.UNLIMITED - AgentSettings.MIN_STEPS - 1,
                ) { v -> agent.settings.update { it.copy(maxSteps = v.toInt()) } }
                // 2.0.x: the less-used switches fold away.
                Divider()
                // 先问清楚（默认开）
                SwitchRow(I18n.s(R.string.s267_ask), s.askFirst) { on -> agent.settings.update { it.copy(askFirst = on) } }
                Divider()
                // 3.7.3：不再折叠（RJ 12-18）
                SwitchRow(I18n.s(R.string.agent_97de54), s.planFirst, subtitle = AgentText.PLAN_FIRST) { on -> agent.settings.update { it.copy(planFirst = on) } }
                Divider()
                SwitchRow(I18n.s(R.string.agent_e816f9), s.lazyTools, subtitle = AgentText.LAZY) { on -> agent.settings.update { it.copy(lazyTools = on) } }
            }

            // one group under 「工具」 (the per-kind headers held one row each); 读取/写入文件 +
            // 本地搜索 are one row, 长期记忆 is on 上下文、记忆和知识库, the internal 载入工具 is not listed.
            // 2.0.x: one line per tool — switch, and the permission as a value that opens a menu.
            // 3.7.3（RJ 12-18）：工具不再逐个列在这页——一行「单条询问 / 全部允许」，一行点开逐个开关（紧凑，不带说明）。
            SectionTitle(AgentText.TOOLS)
            var toolSheet by remember { mutableStateOf(false) }
            SettingsGroup {
                SegmentedRow(
                    I18n.s(R.string.b373_tool_perm),
                    listOf(I18n.s(R.string.b373_tool_ask), I18n.s(R.string.b373_tool_allow)),
                    if (AgentText.allAllowed(s)) 1 else 0,
                    { i -> agent.settings.update { AgentText.withAllAllowed(it, i == 1) } },
                )
                Divider()
                SettingsRow(
                    I18n.s(R.string.b373_tool_each), icon = IrisIcons.Agent,
                    subtitle = I18n.s(R.string.b373_tool_each_sub, AgentText.onCount(s), AgentText.rows().size),
                    onClick = { toolSheet = true }, trailing = { Chevron() },
                )
            }
            if (toolSheet) {
                com.iris.localai.ui.components.IrisSheet(onDismiss = { toolSheet = false }) {
                    com.iris.localai.ui.components.SheetHeader(I18n.s(R.string.b373_tool_each))
                    SwitchRow(AgentText.FILES_LABEL, AgentText.filesOn(s)) { v -> agent.settings.update { AgentText.withFilesOn(it, v) } }
                    AgentText.listedTools().forEach { tool ->
                        SwitchRow(AgentText.label(tool), s.isEnabled(tool), subtitle = AgentText.subtitle(tool)) { v -> agent.settings.update { it.copy(enabled = it.enabled + (tool.name to v)) } }
                    }
                }
            }

            // remote MCP servers (tools join the built-in ones).
            GroupGap()
            SettingsGroup(Modifier.tourTarget(TourId.MCP)) {
                val mcpServers by agent.mcp.servers.collectAsStateWithLifecycle()
                SettingsRow(McpText.TITLE, icon = IrisIcons.Plug,
                    subtitle = if (mcpServers.isEmpty()) McpText.NAV else I18n.s(R.string.agent_392241, mcpServers.count { it.enabled }, mcpServers.size),
                    onClick = { onOpenMcp?.invoke() ?: run { showMcp = true } }, trailing = { Chevron() })
            }

            // the agent's in-app browser.
            GroupGap()
            SettingsGroup {
                SettingsRow(I18n.s(R.string.agent_912302), icon = IrisIcons.Globe, subtitle = ToolPageText.BROWSER_NAV,
                    onClick = onOpenBrowser, trailing = { Chevron() })
            }

            // GUI 智能体（无障碍，形态 A）. 2.5.0 Beta5: 无障碍保活 removed.
            GuiAgentSection()

            // search provider, skills, backup and logs.
            AgentExtraSections()

            var allFiles by remember { mutableStateOf(agent.hasAllFilesAccess()) }
            var customAsk by remember { mutableStateOf(false) }
            var showPicker by remember { mutableStateOf(false) }
            if (showPicker) WorkspaceFolderPicker(
                volumes = remember { agent.storageVolumes() },
                start = s.customWorkspace.ifBlank { null },
                validate = { agent.validateCustom(it)?.let { p -> agent.customReason(p).substringBefore(I18n.s(R.string.ws233_fallback)) } },
                onPick = { path ->
                    showPicker = false; customAsk = false
                    scope.launch { withContext(Dispatchers.IO) { agent.setCustomWorkspace(path) } }
                },
                onDismiss = { showPicker = false },
            )
            SectionTitle(I18n.s(R.string.agent_4fa8c1))
            SettingsGroup {
                // 下载/IRIDIS/workspace (2.1.1, default) or 应用私有目录, with the real path.
                Column(Modifier.fillMaxWidth().padding(bottom = IrisSpace.M)) {
                    SettingsRow(
                        AgentText.LOCATION, icon = IrisIcons.Folder,
                        subtitle = AgentText.path(WorkspaceResolver.display(ws)) + (ws.fallbackReason?.let { "\n⚠ $it" } ?: "") +
                            (legacyHint?.let { "\n⚠ $it" } ?: ""),
                        subtitleColor = if (ws.fallbackReason != null || legacyHint != null) Iris.colors.danger else Iris.colors.textTertiary,
                    )
                    val locs = WorkspaceLocation.entries
                    SegmentedControl(
                        locs.map { wsLabel(it) }, locs.indexOf(s.workspaceLocation).takeIf { !customAsk } ?: locs.indexOf(WorkspaceLocation.CUSTOM),
                        { idx ->
                            if (locs[idx] == WorkspaceLocation.CUSTOM) {
                                // a real folder needs 全部文件访问; without it the grant row shows below.
                                if (agent.hasAllFilesAccess()) showPicker = true else customAsk = true
                            } else { customAsk = false; scope.launch { withContext(Dispatchers.IO) { agent.setWorkspaceLocation(locs[idx]) } } }
                        },
                        Modifier.fillMaxWidth().padding(horizontal = IrisDimens.rowPadding),
                    )
                }
                // 自定义位置… — the picked folder, tap to choose another.
                if (s.workspaceLocation == WorkspaceLocation.CUSTOM || customAsk) {
                    Divider()
                    SettingsRow(
                        I18n.s(R.string.ws233_custom_row), icon = IrisIcons.Folder,
                        subtitle = if (!allFiles) I18n.s(R.string.ws233_need_access)
                        else s.customWorkspace.ifBlank { I18n.s(R.string.ws233_p_blank) },
                        subtitleColor = if (!allFiles) Iris.colors.danger else Iris.colors.textTertiary,
                        enabled = allFiles,
                        onClick = { showPicker = true },
                        trailing = { Chevron() },
                    )
                }
                if (ws.location == WorkspaceLocation.DOWNLOADS || customAsk || s.workspaceLocation == WorkspaceLocation.CUSTOM) {
                    Divider()
                    // 全部文件访问 — the simplest way to let 智能体 read and edit every file here.
                    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
                    androidx.compose.runtime.DisposableEffect(lifecycle) {
                        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
                            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                                allFiles = agent.hasAllFilesAccess(); agent.changed()
                                // access just granted → the custom folder can be used / picked now.
                                if (allFiles && agent.settings.current.workspaceLocation == WorkspaceLocation.CUSTOM) scope.launch { withContext(Dispatchers.IO) { agent.refreshWorkspace() } }
                                if (allFiles && customAsk) showPicker = true
                                // access may have just been granted — the old folder can be moved now.
                                if (legacyHint != null) scope.launch { withContext(Dispatchers.IO) { runCatching { agent.migrateLegacyFolder() } } }
                                // with 全部文件访问 the root's old files are visible — finish the move into workspace/.
                                if (allFiles) scope.launch {
                                    val r = withContext(Dispatchers.IO) { runCatching { agent.migrateLayout() }.getOrNull() }
                                    r?.let { StorageLayout.notice(it) }?.let { message = it }
                                }
                            }
                        }
                        lifecycle.addObserver(obs)
                        onDispose { lifecycle.removeObserver(obs) }
                    }
                    SettingsRow(
                        I18n.s(R.string.agent_5cd94f), icon = IrisIcons.Folder,
                        subtitle = if (allFiles) I18n.s(R.string.agent_174efe)
                        else I18n.s(R.string.agent_eea705),
                        onClick = {
                            runCatching {
                                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    android.net.Uri.parse("package:" + context.packageName)))
                            }.onFailure { runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
                        },
                    )
                    // the SAF grant is only a fallback — hidden once 全部文件访问 is on.
                    if (ws.location == WorkspaceLocation.DOWNLOADS && !allFiles) {
                    Divider()
                    SettingsRow(
                        AgentText.SAF, icon = IrisIcons.Folder,
                        subtitle = if (granted) AgentText.SAF_DONE else AgentText.SAF_HINT,
                        onClick = { runCatching { treeLauncher.launch(SafWorkspaceFiles.initialUri()) } },
                    )
                    }
                }
                Divider()
                SettingsRow(
                    I18n.s(R.string.agent_e9f3fb), icon = Icons.AutoMirrored.Outlined.Undo,
                    subtitle = undoInfo.second?.let { I18n.s(R.string.agent_506e19, it, undoInfo.first) } ?: I18n.s(R.string.agent_40caf8),
                    enabled = undoInfo.first > 0,
                    onClick = {
                        scope.launch {
                            message = withContext(Dispatchers.IO) { runCatching { agent.undo.undoLast(agent.sandbox) }.getOrElse { I18n.s(R.string.agent_6336b9, it.message) } } ?: I18n.s(R.string.agent_40caf8)
                            agent.changed()
                        }
                    },
                )
                Divider()
                // one row into the 文件 page (the inline list duplicated it and read whole files into memory).
                SettingsRow(
                    I18n.s(R.string.agent_9371cb), icon = IrisIcons.Folder,
                    // no second copy of the workspace path (the 位置 row above shows it).
                    subtitle = (if (files.isEmpty()) I18n.s(R.string.agent_d22dc6) else I18n.s(R.string.agent_9c50ee, files.size, AgentText.size(files.sumOf { it.size }))),
                    onClick = onOpenFiles,
                    trailing = { Chevron() },
                )
            }
            GroupFootnote(AgentText.WORKSPACE_NOTE)
            message?.let { GroupFootnote(it) }
        }
    }
}

/**
 * 2.0.x: one tool on one line — label + description, the current permission as a tappable value
 * (menu: 允许 / 询问 / 拒绝) and the on/off switch. Replaces the always-visible segmented control.
 */
/** localized names of the workspace locations. */
private fun wsLabel(l: WorkspaceLocation): String = I18n.s(when (l) {
    WorkspaceLocation.DOWNLOADS -> R.string.ws233_loc_downloads
    WorkspaceLocation.PRIVATE -> R.string.ws233_loc_private
    WorkspaceLocation.CUSTOM -> R.string.ws233_loc_custom
})
