package com.iris.localai.v34

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.AppSettings
import com.iris.localai.data.ModelFormat
import com.iris.localai.data.RecommendedCatalog
import com.iris.localai.data.UpdateNotes
import com.iris.localai.data.migrated
import com.iris.localai.engine.BackendCapabilities
import com.iris.localai.engine.BackendEnvironment
import com.iris.localai.engine.NpuIds
import com.iris.localai.imagegen.ImageCatalog
import com.iris.localai.ui.QuickNav
import com.iris.localai.ui.theme.IrisStyle
import com.iris.localai.util.io.StorageUsage
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.4.6（3040601）：死功能清理第二批（I-027）——各删除项，以及液态玻璃 → 柔光的设置迁移。 */
class V3040601Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private fun full(p: String) = root("app/src/full/java/com/iris/localai/$p")
    private val langs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")

    // ---- D-02 天玑 NPU

    @Test fun d02DimensityNpuRemoved() {
        assertFalse(file("app/src/full/java/com/iris/localai/engine/litert/MediaTekNpuRuntime.kt").exists())
        assertFalse(file("app/src/full/assets/npu/libLiteRtDispatch_MediaTek.so").exists())
        assertTrue(file("app/src/full/assets/npu/libLiteRtDispatch_Qualcomm.so").exists()) // 高通的不能误删
        assertFalse(root("app/src/full/AndroidManifest.xml").contains("neuron"))
        assertTrue(root("app/src/full/AndroidManifest.xml").contains("libcdsprpc.so"))
        assertFalse(full("engine/EngineFactory.kt").contains("MediaTek"))
        assertFalse(src("engine/NpuSupport.kt").contains("MEDIATEK"))
        assertFalse(src("ui/settings/SettingsScreens.kt").contains("mtk244"))
        assertFalse(src("ui/models/DownloadModelsScreen.kt").contains("v342_mtk_note"))
        assertFalse(src("data/RecommendedCatalog.kt").contains("onlySoc"))
        for (s in RecommendedCatalog.Section.entries) {
            assertTrue(RecommendedCatalog.section(s).none { it.name.contains("（NPU）") })
        }
    }

    @Test fun d02OldDimensityModelsAreMarkedNotCrash() {
        val gemma = "Gemma3-1B-IT_q4_ekv1280_mt6991.litertlm"
        val qwen = "Qwen3-0.6B.mediatek.mt6993.litertlm"
        for (f in listOf(gemma, qwen)) assertTrue(f, NpuIds.isRemovedMediatekModel(f))
        assertFalse(NpuIds.isRemovedMediatekModel("Gemma3-1B-IT_q4_ekv1280_sm8750.litertlm"))
        assertFalse(NpuIds.isRemovedMediatekModel("gemma-4-E2B-it.litertlm"))
        assertFalse(NpuIds.isRemovedMediatekModel("mt-something.gguf"))
        // 后端三项全灰，给同一句可删除的提示；不抛异常
        val env = BackendEnvironment(hasOpenCl = true, npuSoc = "mt6991", npuRuntimeInstalled = true, fullFlavor = true)
        val opts = BackendCapabilities.options(ModelFormat.LITERT, gemma, env)
        assertEquals(3, opts.size)
        assertTrue(opts.none { it.available })
        val gone = I18n.s(R.string.b346_mtk_gone)
        assertTrue(gone.contains("删除"))
        assertTrue(opts.all { it.reason == gone })
        // 高通 NPU 文件照旧
        val sm = BackendCapabilities.options(ModelFormat.LITERT, "Gemma3-1B-IT_q4_ekv1280_sm8750.litertlm", env.copy(npuSoc = "sm8750"))
        assertTrue(sm.first { it.backend == com.iris.localai.engine.Backend.NPU }.available)
        // 模型列表：标红提示、禁用加载，删除照常；加载时报同一句
        val ms = src("ui/models/ModelsScreen.kt")
        assertTrue(ms.contains("NpuIds.isRemovedMediatekModel(m.fileName)"))
        assertTrue(ms.contains("R.string.b346_mtk_gone"))
        assertTrue(ms.contains("enabled = !mtkGone &&"))
        assertTrue(full("engine/litert/LiteRtEngine.kt").contains("if (NpuIds.isMediatekTarget(target)) throw EngineException(I18n.s(R.string.b346_mtk_gone))"))
        // 旧运行库副本启动时清掉
        assertTrue(src("IrisApp.kt").contains("it.name.startsWith(\"mtk-\")"))
        for (d in langs) assertTrue(d, root("app/src/main/res/$d/strings.xml").contains("name=\"b346_mtk_gone\""))
    }

    // ---- D-04 液态玻璃 → 柔光

    @Test fun d04LiquidStyleRemovedAndMigratedToSoft() {
        assertEquals(listOf("soft", "classic"), IrisStyle.entries.map { it.id })
        assertFalse(IrisStyle.isValid("liquid"))
        assertEquals(IrisStyle.SOFT, IrisStyle.of("liquid"))
        assertEquals("soft", AppSettings(uiStyle = "liquid").migrated().uiStyle)
        assertEquals("classic", AppSettings(uiStyle = "classic").migrated().uiStyle)
        assertEquals("soft", AppSettings(uiStyle = "soft").migrated().uiStyle)
        // 旧设置文件（含已删字段）照常读出并迁移
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        val old = json.decodeFromString(AppSettings.serializer(), """{"uiStyle":"liquid","voicePushToTalk":true,"voiceCallBar":true,"liquidGlass":true}""")
        assertEquals("soft", old.migrated().uiStyle)
        // sanitized() 也兜底（认不出的风格回落默认柔光）；它会碰到 Compose 配色，单测里只查源码
        assertTrue(src("data/SettingsRepository.kt").contains("uiStyle = uiStyle.takeIf { IrisStyle.isValid(it) } ?: d.uiStyle"))
        assertFalse(src("ui/settings/SettingsScreens.kt").contains("v30_style_liquid"))
        assertFalse(src("ui/components/GlassSurface.kt").contains("liquidEdge"))
        assertFalse(src("ui/glass/Glass.kt").contains("IrisStyle.LIQUID"))
    }

    // ---- D-05 / D-11 推荐目录

    @Test fun d05FeaturedEntriesRemovedSectionKept() {
        assertTrue(RecommendedCatalog.Section.FEATURED in RecommendedCatalog.Section.entries)
        assertTrue(RecommendedCatalog.section(RecommendedCatalog.Section.FEATURED).isEmpty())
        assertTrue(RecommendedCatalog.ITEMS.none { it.name.startsWith("Hy-MT3") || it.name.contains("3D Coder") || it.id.contains("Bonsai") })
        val rc = src("data/RecommendedCatalog.kt")
        assertTrue(rc.contains("val demoPrompt: String? = null"))
        for (gone in listOf("CODER_DEMO", "HYMT3_DEMO", "REAP_REPO", "OPUS_GGUF", "LFM_REPO", "MINICPM5_LCO_NAME", "fun spark(", "fun lms35(", "fun reap(")) assertFalse(gone, rc.contains(gone))
        assertTrue(src("translate/TranslateCore.kt").contains("HyMt")) // 导入的 Hy-MT3 仍按官方模板
    }

    // ---- D-06 / D-07 / D-08 聊天页残留

    @Test fun d06d07d08ChatLeftoversRemoved() {
        assertFalse(file("app/src/main/java/com/iris/localai/ui/chat/VoiceTapStyle.kt").exists())
        val vo = src("ui/chat/VoiceOverlay.kt")
        for (gone in listOf("VoiceModeSwitch", "VoiceBar(", "VoiceBarLayout", "bar: Boolean", "setPushToTalk")) assertFalse(gone, vo.contains(gone))
        val vc = src("voice/VoiceController.kt")
        for (gone in listOf("pttPress", "pttRelease", "pushToTalk", "PttAudio")) assertFalse(gone, vc.contains(gone))
        val models = src("data/Models.kt")
        assertFalse(models.contains("voicePushToTalk")); assertFalse(models.contains("voiceCallBar"))
        val chat = src("ui/chat/ChatScreen.kt")
        for (gone in listOf("voiceBarNow", "VoiceSecondTapCatcher", "onTranslateDraft", "draftJob", "draftOriginal")) assertFalse(gone, chat.contains(gone))
        assertTrue(chat.contains("withMic { voiceMode = true }")) // 快捷方式仍进全屏语音
        val composer = src("ui/chat/Composer.kt")
        assertFalse(composer.contains("onTranslateDraft")); assertFalse(composer.contains("state.translating"))
        assertFalse(src("ui/chat/TranslationViews.kt").contains("DRAFT_"))
        assertTrue(src("ui/chat/TranslationViews.kt").contains("val TRANSLATE: String")) // 消息翻译保留
        assertFalse(src("ui/chat/VoiceThrow.kt").contains("VoiceSecondTapCatcher"))
    }

    // ---- D-09 生图

    @Test fun d09ImageModelsRemovedAndDirsCleanable() {
        assertEquals(listOf("QNN", "SDCPP"), com.iris.localai.imagegen.Backend.entries.map { it.name })
        assertNull(ImageCatalog.byId(ImageCatalog.SD15_MNN_ID))
        assertNull(ImageCatalog.byId(ImageCatalog.ANYTHING_V5_ID))
        assertTrue(ImageCatalog.all.none { it.id == ImageCatalog.SD15_MNN_ID || it.id == ImageCatalog.ANYTHING_V5_ID })
        // 存储页能清掉它们的旧目录
        assertEquals(setOf("sd15-mnn", "anima-turbo", "anything-v5-qnn"), StorageUsage.HIDDEN_IMAGE_DIRS)
        val tmp = kotlin.io.path.createTempDirectory("v346img").toFile()
        File(tmp, "anything-v5-qnn").mkdirs(); File(tmp, "sd15-mnn").mkdirs(); File(tmp, "sd15-qnn").mkdirs()
        assertEquals(setOf("anything-v5-qnn", "sd15-mnn"), StorageUsage.hiddenImageDirs(listOf(tmp)).map { it.name }.toSet())
        tmp.deleteRecursively()
        assertTrue(src("util/io/StorageUsage.kt").contains("R.string.b346_img_retired"))
        assertTrue(src("ui/settings/StoragePage.kt").contains("R.string.b346_img_retired_delete"))
        // 选过 Anything V5 的生图页回落 SD1.5（不崩）
        assertTrue(src("ui/imagegen/ImageGenViewModel.kt").contains("ImageCatalog.byId(modelId) ?: ImageCatalog.SD15_QNN"))
        // MNN 仓库仍给 QNN 分词器用
        assertTrue(ImageCatalog.SD15_QNN.files.filter { !it.isArchive }.all { it.url.contains(ImageCatalog.MNN_REPO) && it.url.contains(ImageCatalog.MNN_REV) })
        for (d in langs) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (k in listOf("b346_img_retired", "b346_img_retired_delete")) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
    }

    // ---- D-10 / D-12

    @Test fun d10GgufEngineOnlyForMigration() {
        assertFalse(src("data/ModelConfig.kt").contains("engine = GenieX.parseEngine(m.engine)"))
        assertFalse(src("ui/chat/ChatViewModel.kt").contains("effective(m).engine"))
        // 迁移保留：旧的 GenieX 默认引擎 → GGUF 默认后端 NPU，引擎改回 llama
        val m = AppSettings(ggufEngine = "geniex").migrated()
        assertEquals("NPU", m.defaultBackends["GGUF"]); assertEquals("llama", m.ggufEngine)
    }

    @Test fun d12UnreachableBranchesRemoved() {
        assertEquals(setOf("new_chat", "voice", "imagegen", "toolbox"), QuickNav.ALL)
        QuickNav.open("guide"); assertNull(QuickNav.pending.value) // 旧动作名被忽略
        assertEquals(listOf("TRANSLATE", "SCREEN", "ASK"), com.iris.localai.floating.FloatingLogic.Mode.entries.map { it.name })
        assertFalse(src("ui/toolbox/ToolboxPage.kt").contains("onOpenImageGen"))
    }

    // ---- D-14 资源

    @Test fun d14ResourcesConsistent() {
        val counts = langs.map { d -> Regex("<string name=\"").findAll(root("app/src/main/res/$d/strings.xml")).count() }
        assertEquals(counts[0] - 1, counts[1]) // 基础多一条不可翻译的 app_name
        assertTrue(counts.drop(1).all { it == counts[1] })
        for (d in langs) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (gone in listOf("v30_style_liquid", "v320_vc_bar", "v311_tr_auto", "mtk244_title", "v342_mtk_note", "b325_n1", "settings_2c1040")) assertFalse("$d $gone", x.contains("name=\"$gone\""))
            assertTrue(d, x.contains("name=\"mtk244_file_missing\"")) // MnnHub 仍在用
        }
        assertFalse(file("app/src/main/res/drawable/w31_ic_search.xml").exists())
    }

    // ---- 版本 / 记录

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(g.contains("versionCode = 3040601")); assertTrue(g.contains("versionName = \"3.4.6\""))
        val r = UpdateNotes.RELEASES.first()
        assertEquals("3.4.6", r.version)
        assertEquals(3, r.items.size)
        assertTrue(r.items.all { it.res != 0 })
        assertTrue(r.items.none { it.text.contains("未测试") || it.text.contains("未真机") })
        for (d in langs) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (k in listOf("b346_n1", "b346_n2", "b346_n3")) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
        val ch = root("CHANGELOG.md")
        assertTrue(ch.indexOf("## 3.4.6") in 0 until ch.indexOf("## 3.4.5"))
        assertTrue(ch.contains("3040601"))
    }
}
