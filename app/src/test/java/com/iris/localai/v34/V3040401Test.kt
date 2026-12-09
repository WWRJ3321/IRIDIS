package com.iris.localai.v34

import com.iris.localai.data.Conversation
import com.iris.localai.data.ConversationRepository
import com.iris.localai.data.LostModelsHint
import com.iris.localai.data.ModelConfigRepository
import com.iris.localai.data.ModelOverrides
import com.iris.localai.data.TuneMarker
import com.iris.localai.engine.SpeedTuneMath
import com.iris.localai.imagegen.ImageCatalog
import com.iris.localai.imagegen.SdFiles
import com.iris.localai.imagegen.SdRules
import com.iris.localai.ui.components.EdgeFade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** 3.4.4（3040401）：聊天上下边缘的模糊由硬切改为从 0 渐变。 */
class V3040401Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    // ---- 1 边缘模糊渐变，无分界线

    @Test fun edgeBlurRampsWithoutSeam() {
        val s = EdgeFade.stops(1000f, 100f, 200f)
        // 内容区不糊，屏幕边缘最糊
        assertEquals(0f, EdgeFade.blurWeightAt(0.5f, s), 0f)
        assertEquals(1f, EdgeFade.blurWeightAt(0f, s), 1e-5f)
        assertEquals(1f, EdgeFade.blurWeightAt(1f, s), 1e-5f)
        // 每一小步的变化都很小 = 没有硬切的跳变
        var prev = EdgeFade.blurWeightAt(0f, s)
        for (i in 1..1000) {
            val w = EdgeFade.blurWeightAt(i / 1000f, s)
            assertTrue("jump at $i", kotlin.math.abs(w - prev) < 0.03f)
            assertTrue(w in 0f..1f)
            prev = w
        }
        // 顶部单调：越靠边越糊
        for (i in 1..100) assertTrue(EdgeFade.blurWeightAt((i - 1) / 1000f, s) >= EdgeFade.blurWeightAt(i / 1000f, s))
        // 遮罩色标递增、首尾覆盖
        val bs = EdgeFade.blurStops(s)
        for (i in 1 until bs.size) assertTrue(bs[i].first > bs[i - 1].first)
        assertEquals(0f, bs.first().first, 0f); assertEquals(1f, bs.last().first, 1e-6f)
        // 只有顶部、没有底部渐隐区时也不出错
        val t = EdgeFade.stops(1000f, 100f, 0f)
        assertEquals(0f, EdgeFade.blurWeightAt(0.99f, t), 0f)
        assertTrue(EdgeFade.blurStops(t).isNotEmpty())
        // 代码：不再用 clipRect 硬切，改为两层交叉淡化
        val code = src("ui/components/EdgeFade.kt")
        assertFalse(code.contains("clipRect("))
        assertTrue(code.contains("sharpMask") && code.contains("blurMask"))
    }

    // ---- I-017（B-03）单文件生图模型内存预检要算权重

    @Test fun sdSingleFileWeightsCounted() {
        val sizes = mapOf("m.gguf" to 1_763_578_176L, "d.gguf" to 2_000L * 1024 * 1024, "v.st" to 160L * 1024 * 1024, "llm.gguf" to 2_500L * 1024 * 1024)
        val asked = mutableListOf<String>()
        val size: (String) -> Long = { asked += it; sizes[it] ?: 4096L }
        // SD1.5 单文件：权重在 model 字段，diffusion/vae 为空
        val sd15 = SdFiles("", "", "", model = "m.gguf")
        assertEquals(1_763_578_176L, SdRules.gpuWeightBytes(sd15, false, size))
        assertFalse("空路径不应去量文件", asked.contains(""))
        val need = SdRules.neededMb(true, SdRules.gpuWeightBytes(sd15, false, size), 0L, 512, 512)
        assertTrue("512² 至少要 1.7 GB 权重 + 计算余量，实际 $need", need > 2_000)
        // 分体模型：diffusion + vae，文本编码器（te=cpu）不计；lowMem 不计 VAE
        val split = SdFiles("d.gguf", "llm.gguf", "v.st")
        assertEquals((2_000L + 160) * 1024 * 1024, SdRules.gpuWeightBytes(split, false, size))
        assertEquals(2_000L * 1024 * 1024, SdRules.gpuWeightBytes(split, true, size))
        // 目录里的 SD1.5 条目确实是单文件
        assertTrue(ImageCatalog.SD15_GGUF.sdFiles!!.model.isNotEmpty())
        // 空路径给 0，不去建 File(root, "")
        assertEquals(0L, SdRules.sizeUnder(File("."))(""))
        val code = src("imagegen/SdCppEngine.kt")
        assertFalse(code.contains("File(root, files.diffusion).length()"))
        assertFalse(code.contains("File(root, files.vae).length()"))
    }

    // ---- I-016（B-02）测最快配置被打断后恢复原模型与原设置

    @Test fun speedTuneRestoresModel() {
        // 原来没加载 → 卸载
        assertEquals(SpeedTuneMath.Restore.UNLOAD, SpeedTuneMath.restoreStep(null, "/m/a.gguf", "/m/a.gguf"))
        // 测的就是当前模型，最后一个组合还加载着 → reload 换回原设置
        assertEquals(SpeedTuneMath.Restore.RELOAD, SpeedTuneMath.restoreStep("/m/a.gguf", "/m/a.gguf", "/m/a.gguf"))
        // 被取消 / 最后一个组合加载失败（readyModel 为空）→ 不能 reload（会直接 return），要 load(prev)
        assertEquals(SpeedTuneMath.Restore.LOAD_PREV, SpeedTuneMath.restoreStep("/m/a.gguf", "/m/a.gguf", null))
        // 原来是别的模型 → load(prev)
        assertEquals(SpeedTuneMath.Restore.LOAD_PREV, SpeedTuneMath.restoreStep("/m/b.gguf", "/m/a.gguf", "/m/a.gguf"))
        val code = src("ui/models/SpeedTune.kt")
        assertTrue(code.contains("restoreStep(") && code.contains("beginTune(") && code.contains("endTune("))
        assertFalse(code.contains("prev.path == model.path -> engine.reload()"))
    }

    @Test fun speedTuneMarkerRestoredOnStartup() {
        val dir = kotlin.io.path.createTempDirectory("tune").toFile()
        try {
            val orig = ModelOverrides(backend = "CPU", contextLength = 4096)
            val a = ModelConfigRepository(dir)
            a.update("m1") { orig }
            a.beginTune("m1")
            a.update("m1") { it.copy(backend = "GPU", batchSize = 128) } // 测试组合写进了设置
            // 进程被杀：没有 endTune。下次启动 → 原设置写回、标记删除
            val b = ModelConfigRepository(dir)
            assertEquals(orig, b.get("m1"))
            assertFalse(File(dir, "model_configs.tuning.json").exists())
            assertEquals(orig, ModelConfigRepository(dir).get("m1"))
            // 正常结束：endTune 写回并删标记
            b.beginTune("m1")
            b.update("m1") { it.copy(backend = "NPU") }
            b.endTune("m1", orig)
            assertEquals(orig, b.get("m1"))
            assertFalse(File(dir, "model_configs.tuning.json").exists())
            // 原来没有任何设置 → 写回后条目删除
            val m = ModelConfigRepository.restoreTune(mapOf("m2" to ModelOverrides(backend = "GPU")), TuneMarker("m2"))
            assertFalse(m.containsKey("m2"))
            assertEquals(mapOf("x" to orig), ModelConfigRepository.restoreTune(mapOf("x" to orig), null))
        } finally { dir.deleteRecursively() }
    }

    // ---- I-015（B-01）删除全部对话后开着的对话不复活；回收站恢复不覆盖新内容

    @Test fun restoreDoesNotOverwriteNewerChat() = runBlocking<Unit> {
        val root = kotlin.io.path.createTempDirectory("v344r").toFile(); val dir = File(root, "chats")
        try {
            val repo = ConversationRepository(dir, Dispatchers.Unconfined)
            repo.init()
            repo.save(Conversation(id = "a", title = "旧"))
            repo.deleteAll(permanent = false)
            assertTrue(repo.summaries.value.isEmpty())
            // 删除后同 id 又写了新内容
            repo.save(Conversation(id = "a", title = "新"))
            val restored = repo.restore("a")!!
            assertTrue("恢复的那份应换新 id", restored.id != "a")
            assertEquals("旧", restored.title)
            assertEquals("新", repo.load("a")!!.title)
            assertEquals(2, repo.summaries.value.size)
            assertTrue(repo.trash.value.none { it.id == "a" })
            // 没有冲突时保持原 id
            repo.save(Conversation(id = "b", title = "B"))
            repo.delete("b")
            assertEquals("b", repo.restore("b")!!.id)
        } finally { root.deleteRecursively() }
    }

    @Test fun deleteAllGoesThroughChatViewModel() {
        val vm = src("ui/chat/ChatViewModel.kt")
        val body = vm.substringAfter("fun deleteAllChats(").substringBefore("fun rename(")
        // 先停生成、等它结束，再记下所有 id、清空当前对话，最后才移进回收站
        val iStop = body.indexOf("stop()"); val iJoin = body.indexOf("j.join()")
        val iIds = body.indexOf("deletedIds += ids"); val iClear = body.indexOf("conversation.value = Conversation()")
        val iDel = body.indexOf("conversations.deleteAll(")
        assertTrue(iStop in 0 until iJoin && iJoin < iIds && iIds < iClear && iClear < iDel)
        assertTrue(body.contains("summaries.value.map { it.id }"))
        assertTrue(src("ui/MainActivity.kt").contains("chat.deleteAllChats("))
        assertTrue(src("ui/settings/StoragePage.kt").contains("onDeleteAllHistory"))
        assertTrue(src("data/ConversationRepository.kt").contains("idTaken(it.id)"))
    }

    // ---- I-007 重装后旧模型不显示 → 模型页提示授权全部文件访问

    @Test fun lostModelsHint() {
        // 重装后：目录在、没授权、一个都列不出来 → 提示
        assertTrue(LostModelsHint.show(sdk = 34, allFilesAccess = false, sharedDirExists = true, modelsFromShared = 0))
        // 已授权 / 目录不在 / 能列出来 / Android 10 及以下 → 不提示
        assertFalse(LostModelsHint.show(34, true, true, 0))
        assertFalse(LostModelsHint.show(34, false, false, 0))
        assertFalse(LostModelsHint.show(34, false, true, 2))
        assertFalse(LostModelsHint.show(29, false, true, 0))
        val shared = File("/storage/emulated/0/Download/IRIDIS/models")
        assertEquals(1, LostModelsHint.countUnder(shared, listOf(
            "/storage/emulated/0/Download/IRIDIS/models/q/a.gguf",
            "/storage/emulated/0/Android/data/x/files/models/b.gguf",
            "/storage/emulated/0/Download/IRIDIS/models2/c.gguf",
        )))
        assertEquals(0, LostModelsHint.countUnder(null, listOf("/a")))
        // 页面：卡片 + 授权按钮跳系统全部文件访问；回到 App（ON_RESUME）刷新并重算提示
        val ui = src("ui/models/ModelsScreen.kt")
        assertTrue(ui.contains("if (lostHint) item(key = \"lost-models\""))
        assertTrue(ui.contains("R.string.v344_lost_grant), { openAllFilesAccess(context) }"))
        assertTrue(ui.contains("refreshLostHint()") && ui.contains("Lifecycle.Event.ON_RESUME"))
        assertTrue(ui.contains("ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION"))
        assertTrue(root("app/src/main/AndroidManifest.xml").contains("android.permission.MANAGE_EXTERNAL_STORAGE"))
        // 7 种语言都有文案，且不提「未测试」
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (k in listOf("v344_lost_title", "v344_lost_body", "v344_lost_grant")) assertTrue("$d/$k", x.contains("name=\"$k\""))
        }
        assertTrue(root("app/src/main/res/values/strings.xml").contains("检测到之前下载的模型，授权后即可继续使用"))
        assertFalse(root("app/src/main/res/values/strings.xml").substringAfter("v344_lost_title").substringBefore("</resources>").contains("未测试"))
    }
}
