package com.iris.localai.v30

import com.iris.localai.data.AppSettings
import com.iris.localai.data.DefaultModels
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.ComposerPillStyle
import com.iris.localai.ui.chat.ThinkFold
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** 3.1.2：聊天 / 智能体默认模型、思考默认折叠、输入框按钮统一尺寸、commons-compress 1.28.0。 */
class V312Test {
    private fun src(p: String) = File("src/main/$p").let { if (it.exists()) it else File("app/" + it.path) }.readText()
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()

    // ---- 1 默认模型

    @Test fun settingsDefaultsAndOldJson() {
        val d = AppSettings()
        assertEquals("", d.chatDefaultModelFile)
        assertEquals("", d.agentDefaultModelFile)
        assertFalse(d.foldThinkingByDefault)
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = json.decodeFromString(AppSettings.serializer(), """{"temperature":0.5}""")
        assertEquals("", old.chatDefaultModelFile)
        assertFalse(old.foldThinkingByDefault)
        val s = d.copy(chatDefaultModelFile = "a.gguf", agentDefaultModelFile = "b.gguf", foldThinkingByDefault = true)
        assertEquals(s, json.decodeFromString(AppSettings.serializer(), json.encodeToString(AppSettings.serializer(), s)))
    }

    @Test fun fileForMode() {
        val s = AppSettings(chatDefaultModelFile = "chat.gguf", agentDefaultModelFile = "agent.gguf")
        assertEquals("chat.gguf", DefaultModels.fileFor(false, s))
        assertEquals("agent.gguf", DefaultModels.fileFor(true, s))
    }

    @Test fun resolveFallsBackWhenMissing() {
        val installed = listOf("a.gguf", "b.gguf")
        assertEquals("a.gguf", DefaultModels.resolve("a.gguf", installed))
        assertNull(DefaultModels.resolve("", installed))
        assertNull(DefaultModels.resolve("gone.gguf", installed))
    }

    @Test fun switchTarget() {
        val inst = listOf("a.gguf", "b.gguf")
        // loaded another model → switch
        assertEquals("b.gguf", DefaultModels.switchTarget("b.gguf", inst, loaded = "a.gguf", loading = null, generating = false))
        // already loaded / loading the default → nothing
        assertNull(DefaultModels.switchTarget("a.gguf", inst, loaded = "a.gguf", loading = null, generating = false))
        assertNull(DefaultModels.switchTarget("b.gguf", inst, loaded = "a.gguf", loading = "b.gguf", generating = false))
        // loading another one → switch to the default
        assertEquals("b.gguf", DefaultModels.switchTarget("b.gguf", inst, loaded = null, loading = "a.gguf", generating = false))
        // nothing loaded → no eager load (send picks it via ensureLoaded)
        assertNull(DefaultModels.switchTarget("b.gguf", inst, loaded = null, loading = null, generating = false))
        // not set / missing / generating → existing logic
        assertNull(DefaultModels.switchTarget("", inst, "a.gguf", null, false))
        assertNull(DefaultModels.switchTarget("gone.gguf", inst, "a.gguf", null, false))
        assertNull(DefaultModels.switchTarget("b.gguf", inst, "a.gguf", null, generating = true))
    }

    @Test fun wiring() {
        val vm = src("java/com/iris/localai/ui/chat/ChatViewModel.kt")
        assertTrue(vm.contains("applyModeDefault(c.agent.settings.current.agentMode)"))
        assertTrue(vm.contains("fun toggleAgentMode(on: Boolean) { setAgentMode(on); applyModeDefault(on) }"))
        assertTrue(src("java/com/iris/localai/ui/chat/ChatScreen.kt").contains("vm.toggleAgentMode(on)"))
        assertTrue(src("java/com/iris/localai/ui/chat/ChatViewModelReply.kt").contains("ensureLoaded(modeDefault = com.iris.localai.data.DefaultModels.fileFor("))
        val em = src("java/com/iris/localai/engine/EngineManager.kt")
        assertTrue(em.indexOf("?: readyModel") < em.indexOf("models.find(modeDefault") && em.indexOf("models.find(modeDefault") < em.indexOf("?: defaultModel()"))
        val st = src("java/com/iris/localai/ui/settings/SettingsScreens.kt")
        // 3.7.3：聊天 / 智能体默认模型从设置里去掉（读设置时清空，DefaultModels 拿到 "" 不切换）
        assertFalse(st.contains("R.string.v312_dm_chat") || st.contains("R.string.v312_dm_agent"))
    }

    // ---- 2 思考默认折叠

    @Test fun thinkingInitialFold() {
        assertTrue(ThinkFold.initialExpanded(requested = true, foldByDefault = false))
        assertFalse(ThinkFold.initialExpanded(requested = true, foldByDefault = true))
        assertFalse(ThinkFold.initialExpanded(requested = false, foldByDefault = false))
        // auto-fold unchanged
        assertTrue(ThinkFold.shouldFold(true, true, true))
        assertFalse(ThinkFold.shouldFold(false, true, true))
        assertTrue(src("java/com/iris/localai/ui/chat/MessageItem.kt").contains("ThinkFold.initialExpanded(initiallyExpanded, foldByDefault)"))
        assertTrue(src("java/com/iris/localai/ui/settings/SettingsScreens.kt").contains("R.string.v312_fold_default"))
    }

    // ---- 3 输入框按钮

    @Test fun composerPillsSameSize() {
        assertTrue(abs(ComposerPillStyle.COMPACT_HEIGHT_DP - ComposerPillStyle.PILL_HEIGHT_DP) <= 2f)
        assertTrue(ComposerPillStyle.COMPACT_HEIGHT_DP > 28f) // 智能体 / 技能 bigger than 3.1.1
        assertTrue(ComposerPillStyle.PILL_HEIGHT_DP < 36f) // 速度 / 思考 smaller than 3.1.1
        assertTrue(abs(ComposerPillStyle.COMPACT_ICON_DP - ComposerPillStyle.PILL_ICON_DP) <= 1f)
        assertTrue(abs(ComposerPillStyle.COMPACT_FONT_SP - ComposerPillStyle.PILL_FONT_SP) <= 1f)
        assertTrue(abs(ComposerPillStyle.COMPACT_H_PADDING_DP - ComposerPillStyle.PILL_H_PADDING_DP) <= 2f)
        assertTrue(ComposerPillStyle.PLUS_SIZE_DP > 28f && ComposerPillStyle.PLUS_ICON_DP > 22f)
        // 3.5.4 第 2 包：「+」按钮去掉，附件改为抽屉
        assertTrue(src("java/com/iris/localai/ui/chat/Composer.kt").contains("AttachTray("))
    }

    // ---- 4 依赖 / 发布

    @Test fun commonsCompress128() {
        assertTrue(root("gradle/libs.versions.toml").contains("commonsCompress = \"1.28.0\""))
    }

    @Test fun release() {
        val r = UpdateNotes.RELEASES.first { it.version == "3.1.2" }
        assertTrue(r.items.size in 2..5)
        assertTrue(r.items.all { it.res != 0 })
        assertTrue(root("CHANGELOG.md").contains("## 3.1.2"))
        val vc = Regex("versionCode = (\\d+)").find(root("app/build.gradle.kts"))!!.groupValues[1].toInt()
        assertTrue(vc >= 316)
    }
}
