package com.iris.localai.v34

import com.iris.localai.data.DeviceRecommend
import com.iris.localai.data.DeviceRecommend.Chip
import com.iris.localai.data.ModelLinks
import com.iris.localai.imagegen.ImageCatalog
import com.iris.localai.imagegen.ImportParts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.4.2 第 1 包（3040201）：适合你的手机、关闭思考 / 朗读入口、SD1.5 GGUF 与导入自动配齐、一键清理、文件夹直接使用、天玑说明。 */
class V3040201Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private fun res(dir: String) = root("app/src/main/res/$dir/strings.xml")
    private val GIB = 1024L * 1024 * 1024

    // ---- 1 适合你的手机

    @Test fun suits() {
        val t16 = 15 * GIB; val t12 = 11 * GIB
        assertTrue(DeviceRecommend.suits(5_500_000_000L, t16, Chip.FLAGSHIP))   // 9B
        assertFalse(DeviceRecommend.suits(5_500_000_000L, t12, Chip.MID))       // 12 GB 中端：9B 太慢
        assertTrue(DeviceRecommend.suits(2_700_000_000L, t12, Chip.MID))        // 4B
        assertFalse(DeviceRecommend.suits(300_000_000L, t16, Chip.FLAGSHIP))    // 太小不标
        assertFalse(DeviceRecommend.suits(1L, 0L, Chip.MID))
        assertTrue(DeviceRecommend.budgetBytes(t16, Chip.FLAGSHIP) > DeviceRecommend.budgetBytes(t16, Chip.ENTRY))
        val d = src("ui/models/DownloadModelsScreen.kt")
        assertTrue(d.contains("suits = suits(item)") && d.contains("R.string.v342_suits"))
        assertTrue(d.contains("R.string.v342_mtk_note"))
    }

    // ---- 2 入口

    @Test fun entries() {
        val m = src("ui/chat/MessageItem.kt")
        assertTrue(m.contains("val LocalThinkOff") && m.contains("R.string.v342_think_off"))
        val s = src("ui/chat/ChatScreen.kt")
        assertTrue(s.contains("LocalThinkOff provides thinkOff"))
        assertTrue(s.contains("onOpenVoiceSettings()") && s.contains("R.string.v342_tts_title"))
        assertTrue(src("ui/chat/ChatViewModel.kt").contains("ttsSetup.value = true"))
    }

    // ---- 3 生图

    @Test fun sd15Gguf() {
        val m = ImageCatalog.SD15_GGUF
        assertTrue(m in ImageCatalog.builtIn)
        assertEquals(ImageCatalog.SD15_QNN, ImageCatalog.builtIn.first())
        assertTrue(m.files.first().url.contains("second-state/stable-diffusion-v1-5-GGUF/resolve/031b5f5df991f511b3f5fa8fed6d99048ababb69/"))
        assertEquals(1_763_578_176L, m.files.first().size)
        assertTrue(ImageCatalog.SD_LIB in m.files)
        assertEquals(m.files.first().path, m.sdFiles!!.model)
        assertTrue(m.sdFiles!!.extended)
        assertTrue(root("THIRD_PARTY_NOTICES.md").contains("second-state/stable-diffusion-v1-5-GGUF"))
    }

    @Test fun importParts() {
        val z = ImageCatalog.Z_IMAGE_TURBO
        val vae = z.files.last().path
        val llm = z.sdFiles!!.llm
        val parts = ImportParts.forPaths(listOf(llm, vae, "", "imp-1/own.safetensors"))
        assertEquals(listOf(llm, vae), parts.map { it.path })
        assertTrue(ImportParts.fetchable(vae))
        assertFalse(ImportParts.fetchable("imp-1/own.safetensors"))
        assertTrue(src("imagegen/ImportedImages.kt").contains("ImportParts.forPaths(listOf(llm, vae))"))
        assertTrue(src("ui/imagegen/ImageGenViewModel.kt").contains("ImportParts.fetchable(rv)"))
    }

    // ---- 4 存储

    @Test fun storage() {
        val s = src("ui/settings/StoragePage.kt")
        assertTrue(s.contains("fun cleanAll()") && s.contains("storage.cleanAll()"))
    }

    @Test fun folderLink() {
        val d = kotlin.io.path.createTempDirectory("v342").toFile()
        val sub = File(d, "a").apply { mkdirs() }
        File(sub, "Qwen3-4B-Q4_K_M.gguf").writeBytes("GGUF".toByteArray() + ByteArray(16))
        File(sub, "mmproj-F16.gguf").writeBytes("GGUF".toByteArray() + ByteArray(16))
        File(d, "readme.txt").writeText("x")
        File(d, "b-00002-of-00002.gguf").writeBytes(ByteArray(8))
        val modelsDir = File(d, "models").apply { mkdirs() }
        File(modelsDir, "in-app.gguf").writeBytes(ByteArray(8))
        val found = ModelLinks.folderGgufs(d, listOf(modelsDir))
        assertEquals(listOf("Qwen3-4B-Q4_K_M.gguf"), found.map { it.name })
        assertTrue(ModelLinks.folderGgufs(File(d, "missing"), emptyList()).isEmpty())
        d.deleteRecursively()
        assertTrue(src("ui/models/ModelsScreen.kt").contains("c.models.linkFolderCandidates(uri)"))
    }

    // ---- 文案 / 版本

    @Test fun strings() {
        val keys = listOf("v342_suits", "v342_mtk_note", "v342_think_off", "v342_tts_title", "v342_tts_go", "v342_clean_all", "v342_dir_body", "b342_n1", "b342_n6")
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")) {
            val x = res(d)
            for (k in keys) assertTrue("$d/$k", x.contains("name=\"$k\""))
        }
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3040201)
        val r = com.iris.localai.data.UpdateNotes.RELEASES.first { it.version == "3.4.2" }
        assertEquals(6, r.items.size)
        assertTrue(r.items.none { it.text.contains("未测试") || it.text.contains("GGUF") || it.text.contains("VAE") || it.text.contains("NPU") })
        val ch = root("CHANGELOG.md")
        assertTrue(ch.contains("## 3.4.2")); assertTrue(ch.contains("3040201"))
    }
}
