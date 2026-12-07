package com.iris.localai.v32

import com.iris.localai.R
import com.iris.localai.data.GgufSearch
import com.iris.localai.data.ModelOverrides
import com.iris.localai.data.RecommendedCatalog
import com.iris.localai.data.ReloadHint
import com.iris.localai.data.UpdateNotes
import com.iris.localai.data.VisionProjector
import com.iris.localai.engine.geniex.QairtBundle
import com.iris.localai.engine.llama.MmprojPairing
import com.iris.localai.ui.chat.VoiceTapStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.2.5 vc339：设置「诊断」页、关于卡片变矮、只在加载相关参数变化时提示重载、视觉投影默认勾选（优先 Q8）
 * 与「下载视觉投影」、语音按钮单击对话条 / 双击全屏、崩溃弹窗导出日志、旧版 Genie 包（无 metadata.json）拒绝导入。
 */
class V339Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/$p")

    // ---- 3: reload hint ----
    @Test fun samplingChangesNeedNoReload() {
        val loaded = ModelOverrides(contextLength = 4096).loadSignature()
        for (o in listOf(
            ModelOverrides(contextLength = 4096, temperature = 1.2f),
            ModelOverrides(contextLength = 4096, topP = 0.5f, topK = 20, minP = 0.1f),
            ModelOverrides(contextLength = 4096, repeatPenalty = 1.3f, repeatLastN = 128, presencePenalty = 0.5f, frequencyPenalty = 0.2f),
            ModelOverrides(contextLength = 4096, seed = 42, maxNewTokens = 512),
        )) assertFalse(o.toString(), ReloadHint.needed(loaded, o))
        assertFalse(ReloadHint.needed(ModelOverrides().loadSignature(), ModelOverrides()))
    }

    @Test fun loadChangesNeedReload() {
        val base = ModelOverrides(contextLength = 4096)
        val loaded = base.loadSignature()
        for (o in listOf(
            base.copy(contextLength = 8192), base.copy(backend = "GPU"), base.copy(batchSize = 256), base.copy(kvCacheType = 1),
            base.copy(flashAttention = true), base.copy(useMmap = false), base.copy(threads = 4), base.copy(mmproj = "x-mmproj.gguf"),
            base.copy(mtp = true), base.copy(moeCpu = true), base.copy(expertUsed = 4), base.copy(les = true),
        )) assertTrue(o.toString(), ReloadHint.needed(loaded, o))
        // unknown signature (nothing recorded) → still offered
        assertTrue(ReloadHint.needed(null, base))
        val sheet = src("java/com/iris/localai/ui/models/ModelConfigSheet.kt")
        assertTrue(sheet.contains("ReloadHint.needed(engine.loadedSignature, o)"))
        val em = src("java/com/iris/localai/engine/EngineManager.kt")
        assertTrue(em.contains("loadedSignature = sigAtLoad"))
    }

    // ---- 4: projector defaults ----
    private fun f(n: String, size: Long) = GgufSearch.GgufFile("sub/$n", size)

    @Test fun projectorPrefersQ8() {
        val ps = listOf(f("mmproj-model-f16.gguf", 900), f("mmproj-model-Q8_0.gguf", 500), f("mmproj-model-bf16.gguf", 900), f("mmproj-model-f32.gguf", 1800))
        assertEquals("mmproj-model-Q8_0.gguf", VisionProjector.preferred(ps)!!.name)
        assertEquals("mmproj-model-f16.gguf", VisionProjector.preferred(ps.filterNot { "Q8" in it.name })!!.name)
        assertEquals("mmproj-model-bf16.gguf", VisionProjector.preferred(listOf(f("mmproj-model-bf16.gguf", 900), f("mmproj-model-f32.gguf", 1800)))!!.name)
        assertEquals("mmproj-a.gguf", VisionProjector.preferred(listOf(f("mmproj-b.gguf", 300), f("mmproj-a.gguf", 200)))!!.name)
        assertNull(VisionProjector.preferred(emptyList()))
        assertEquals(0, VisionProjector.rank("gemma-4-19b-a4b-it-REAP.mmproj-Q8_0.gguf"))
        assertEquals(1, VisionProjector.rank("mmproj-F16.gguf"))
        assertEquals(2, VisionProjector.rank("mmproj-BF16.gguf"))
    }

    @Test fun visionCheckedByDefault() {
        assertTrue(VisionProjector.defaultChecked(true))
        assertFalse(VisionProjector.defaultChecked(false))
        val withProj = RecommendedCatalog.ITEMS.first { (it.kind as? RecommendedCatalog.Kind.Gguf)?.mmproj != null }
        assertTrue(VisionProjector.catalogDefault(withProj))
        val noProj = RecommendedCatalog.ITEMS.first { it.kind is RecommendedCatalog.Kind.Gguf && (it.kind as RecommendedCatalog.Kind.Gguf).mmproj == null }
        assertFalse(VisionProjector.catalogDefault(noProj))
        assertFalse(src("java/com/iris/localai/ui/models/GgufRepoSheet.kt").contains("var withVision by remember(repo.id) { mutableStateOf(false) }"))
        assertFalse(src("java/com/iris/localai/ui/models/DownloadModelsScreen.kt").contains("var withVision by rememberSaveable(item.id) { mutableStateOf(false) }"))
    }

    @Test fun downloadProjectorForLocalGguf() {
        val kinds = listOf(
            RecommendedCatalog.Kind.Gguf("org/Qwen3.5-4B-GGUF", "Qwen3.5-4B-Q4_K_M.gguf", 1, "mmproj-Qwen3.5-4B-BF16.gguf", 675),
            RecommendedCatalog.Kind.Gguf("org/Text-GGUF", "Text-Q4_K_M.gguf", 1),
            RecommendedCatalog.Kind.Gguf("org/i1-GGUF", "m.i1-Q4_K_M.gguf", 1, "m.mmproj-Q8_0.gguf", 80, mmprojRepo = "org/plain-GGUF"),
        )
        val s = VisionProjector.catalogSource("Qwen3.5-4B-Q4_K_M.gguf", kinds)!!
        assertEquals("org/Qwen3.5-4B-GGUF", s.repoId); assertEquals("mmproj-Qwen3.5-4B-BF16.gguf", s.path); assertEquals(675L, s.size)
        assertEquals("mmproj-Qwen3.5-4B-BF16.gguf", s.name)
        val cross = VisionProjector.catalogSource("m.i1-Q4_K_M.gguf", kinds)!!
        assertEquals(GgufSearch.crossRepoPath("org/plain-GGUF", "m.mmproj-Q8_0.gguf"), cross.path)
        assertEquals("m.mmproj-Q8_0.gguf", cross.name)
        assertNull(VisionProjector.catalogSource("Text-Q4_K_M.gguf", kinds))
        assertNull(VisionProjector.catalogSource("other.gguf", kinds))

        assertTrue(VisionProjector.offerDownload(true, "a-Q4_K_M.gguf", null, null))
        assertFalse(VisionProjector.offerDownload(true, "a-Q4_K_M.gguf", "a-mmproj.gguf", null))
        assertFalse(VisionProjector.offerDownload(true, "a-Q4_K_M.gguf", null, MmprojPairing.OFF))
        assertFalse(VisionProjector.offerDownload(false, "a", null, null))
        assertFalse(VisionProjector.offerDownload(true, "mmproj-a-f16.gguf", null, null))

        assertEquals("Qwen3.5-4B", VisionProjector.searchQuery("Qwen3.5-4B-Q4_K_M.gguf"))
        assertEquals("gemma-3-4b-it", VisionProjector.searchQuery("gemma-3-4b-it-Q8_0.gguf"))
        assertEquals("Model", VisionProjector.searchQuery("Model.IQ4_XS.gguf"))
        assertEquals("Big", VisionProjector.searchQuery("Big-Q4_K_M-00001-of-00003.gguf"))

        val files = GgufSearch.group(listOf("Qwen3.5-4B-Q4_K_M.gguf" to 10L, "Qwen3.5-4B-Q8_0.gguf" to 20L, "mmproj-F16.gguf" to 5L, "mmproj-Q8_0.gguf" to 3L))
        assertTrue(VisionProjector.matches(files, "Qwen3.5-4B-Q4_K_M.gguf"))
        assertFalse(VisionProjector.matches(files, "Qwen3.5-4B-Q5_K_M.gguf"))
        assertFalse(VisionProjector.matches(GgufSearch.group(listOf("Qwen3.5-4B-Q4_K_M.gguf" to 10L)), "Qwen3.5-4B-Q4_K_M.gguf"))
        assertEquals("Qwen3.5-4B-Q4_K_M-mmproj-Q8_0.gguf", GgufSearch.projectorLocalName("Qwen3.5-4B-Q4_K_M.gguf", VisionProjector.preferred(files.projectors)!!.name))
    }

    // ---- 5: voice tap ----
    @Test fun voiceTapStyle() {
        assertFalse(VoiceTapStyle.bar(VoiceTapStyle.Entry.CAPSULE_TAP)) // 3.3.5：单击直接全屏
        assertFalse(VoiceTapStyle.bar(VoiceTapStyle.Entry.CAPSULE_DOUBLE_TAP))
        assertFalse(VoiceTapStyle.bar(VoiceTapStyle.Entry.SHORTCUT))
        assertEquals(300L, VoiceTapStyle.DOUBLE_TAP_MS)
        assertTrue(VoiceTapStyle.isSecondTap(1000, 1000))
        assertTrue(VoiceTapStyle.isSecondTap(1000, 1180))
        assertTrue(VoiceTapStyle.isSecondTap(1000, 1300))
        assertFalse(VoiceTapStyle.isSecondTap(1000, 1301))
        assertFalse(VoiceTapStyle.isSecondTap(1000, 999))
        assertFalse(VoiceTapStyle.isSecondTap(0, 100)) // never opened
        assertTrue(VoiceTapStyle.armed(1000, 1100)); assertFalse(VoiceTapStyle.armed(1000, 1400))
        val chat = src("java/com/iris/localai/ui/chat/ChatScreen.kt")
        assertFalse(chat.contains("settings.voiceCallBar"))
        assertTrue(chat.contains("VoiceSecondTapCatcher("))
        // single tap enters at once: the capsule still calls onCall on the first lift, no wait for a second tap
        assertFalse(src("java/com/iris/localai/ui/chat/ComposerVoiceSkills.kt").contains("doubleTapTimeoutMillis"))
        assertFalse(src("java/com/iris/localai/ui/settings/VoiceAndApiPages.kt").contains("voiceCallBar"))
    }

    // ---- 7: legacy Genie package ----
    @Test fun legacyGeniePackageRefused() {
        val old = setOf("genie_config.json", "tokenizer.json", "htp_backend_ext_config.json", "tool-versions.yaml", "sample_prompt.txt") +
            (1..5).map { "minicpm5_2b_part_${it}_of_5.bin" }
        assertTrue(QairtBundle.isFileSet(old))
        assertTrue(QairtBundle.isLegacyGenie(old))
        assertFalse(QairtBundle.isLegacyGenie(old + "metadata.json"))
        assertFalse(QairtBundle.isLegacyGenie(setOf("genie_config.json", "tokenizer.json")))
        assertEquals("2.45", QairtBundle.toolVersionsQairt("tool_versions:\n  aihub: 0.62.1\nqairt: 2.45.0.260326154327\n"))
        assertEquals("2.45", QairtBundle.toolVersionsQairt("  qairt: \"v2.45.0\""))
        assertNull(QairtBundle.toolVersionsQairt("aihub: 0.62.1"))
        assertNull(QairtBundle.toolVersionsQairt(null))
        val msg = QairtBundle.legacyMessage("2.45")
        assertTrue(msg, msg.startsWith("这是旧版 Genie 模型包，缺少 metadata.json，请换新版导出的包或改用 GGUF"))
        assertTrue(msg.contains("2.45"))
        assertEquals("这是旧版 Genie 模型包，缺少 metadata.json，请换新版导出的包或改用 GGUF", QairtBundle.legacyMessage(null))
        assertTrue(src("java/com/iris/localai/data/ModelRepository.kt").contains("QairtBundle.isLegacyGenie(topNames)"))
        assertTrue(root("app/src/full/java/com/iris/localai/engine/geniex/GenieXEngine.kt").contains("QairtBundle.isLegacyGenie(names)"))
    }

    // ---- 1 / 2 / 6 + release ----
    @Test fun diagnosticsHubAndSmallChanges() {
        val home = src("java/com/iris/localai/ui/settings/SettingsScreens.kt")
        assertTrue(home.contains("NavItem(I18n.s(R.string.v339_diag), I18n.s(R.string.v339_diag_sub), IrisIcons.Pulse) { onOpen(SettingsPage.DIAGNOSTICS) }"))
        assertTrue(home.contains(".aspectRatio(1.475f)")); assertFalse(home.contains(".aspectRatio(1.18f)"))
        val diag = src("java/com/iris/localai/ui/settings/ResourceDiagnosticsPage.kt")
        for (s in listOf("LogExportRows()", "CrashDumpRow()", "NpuLogRow()", "SdLogRow()")) assertTrue(s, diag.contains(s))
        // moved, not duplicated: 存储空间 keeps only backup / restore
        val extras = src("java/com/iris/localai/ui/agent/AgentExtras.kt")
        val backup = extras.substring(extras.indexOf("fun BackupSection()"), extras.indexOf("fun LogExportRows()"))
        assertFalse(backup.contains("R.string.agent_609e15")); assertFalse(backup.contains("R.string.v250_fulllog_title"))
        assertTrue(backup.contains("R.string.agent_9344b8"))
        assertTrue(src("java/com/iris/localai/ui/MainActivity.kt").contains("CrashExportButton()"))
        assertTrue(src("java/com/iris/localai/engine/NpuIds.kt").contains("设置 › 诊断 ›「导出 NPU 日志」"))
        assertTrue(com.iris.localai.engine.NpuLog.keep("12-05 E/QnnDsp: failed"))
        assertTrue(com.iris.localai.engine.NpuLog.keep("D IrisLoad: x"))
        assertFalse(com.iris.localai.engine.NpuLog.keep("I ActivityManager: start proc"))
        // grey subtitles 6–15 characters
        val zh = root("app/src/main/res/values/strings.xml")
        for (k in listOf("v339_diag_sub", "v339_npu_log_sub", "v339_sd_log_sub", "v339_vision_dl_sub", "v339_dev_sub")) {
            val t = Regex("name=\"$k\">(.*?)</string>").find(zh)!!.groupValues[1]
            assertTrue("$k=$t", t.length in 6..15)
        }
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 339)
        assertTrue(Regex("versionName = \"3\\.[34]\\.\\d+\"").containsMatchIn(g)) // 3.3.x
        val r = UpdateNotes.RELEASES.first { it.version == "3.3.0" }
        assertTrue(r.items.any { it.res == R.string.b330_n4 })
        assertTrue(root("CHANGELOG.md").contains("vc339"))
    }
}
