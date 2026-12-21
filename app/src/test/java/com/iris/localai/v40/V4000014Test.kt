package com.iris.localai.v40

import com.iris.localai.components.MissingRules
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.v4.V4YearEgg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** 4.0.0 Beta3 第 1 包（4000014）：语音输入整理成句（润色）、缺组件弹窗一键下载、2027 V4 彩蛋。 */
class V4000014Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @Test fun release() {
        assertEquals("4.0.0 Beta3", UpdateNotes.RELEASES.first().version)
        assertTrue(src("app/build.gradle.kts").contains("versionName = \"4.0.0 Beta3\""))
        LANGS.forEach { l ->
            val s = src("app/src/main/res/$l/strings.xml")
            listOf("b403_n1", "b403_n2", "b403_n3", "b403_cmp_need_msg", "b403_egg_title", "v4i_h6").forEach { k -> assertTrue("$l $k", s.contains("name=\"$k\"")) }
        }
    }

    // ---- 语音输入改同音错字（WordFix，不用模型） ----
    private val PY = mapOf(
        '我' to "wo", '以' to "yi", '已' to "yi", '经' to "jing", '到' to "dao", '家' to "jia", '了' to "le",
        '门' to "men", '们' to "men", '一' to "yi", '起' to "qi", '去' to "qu", '吧' to "ba",
        '骁' to "xiao", '小' to "xiao", '龙' to "long", '在' to "zai", '再' to "zai", '见' to "jian",
        '鸡' to "ji", '缸' to "gang", '蛋' to "dan", '艾' to "ai", '瑞' to "rui", '爱' to "ai", '睿' to "rui",
    )
    private val py = com.iris.localai.voice.Hotwords.Pinyin { PY[it] }
    private val dict by lazy {
        val rows = listOf("我" to 300000, "以" to 136106, "已" to 80000, "经" to 21042, "到" to 400000, "家" to 100000, "了" to 900000,
            "门" to 30000, "们" to 20000, "一" to 900000, "起" to 60000, "去" to 200000, "吧" to 30000, "骁" to 200, "小" to 300000, "龙" to 30000,
            "在" to 727915, "再" to 55507, "见" to 80000, "鸡" to 5000, "缸" to 800, "蛋" to 6000, "艾" to 4000, "瑞" to 4000, "爱" to 50000, "睿" to 3500,
            "已经" to 51289, "我们" to 200000, "一起" to 40000, "再见" to 9000, "在家" to 5000, "小龙" to 900, "鸡蛋" to 1355, "到家" to 2000, "爱睿" to 400)
            .sortedWith(compareBy({ it.first.length }, { it.first }))
        com.iris.localai.voice.WordFix.parse(sequenceOf("#total 59828823") + rows.map { "${it.first} ${it.second}" }.asSequence(), py)
    }
    private fun fix(s: String, keep: List<String> = emptyList()) = com.iris.localai.voice.WordFix.fix(s, dict, py, keep)

    @Test fun wordFix() {
        assertEquals("我已经到家了", fix("我以经到家了"))
        assertEquals("我们一起去吧", fix("我门一起去吧"))
        assertEquals("我们一起去吧。", fix("我们一起去吧。"))   // 本来就对的不动
        assertEquals("骁龙", fix("骁龙"))                        // 生僻字（多半是专有名词）不换
        assertEquals("买鸡缸", fix("买鸡缸"))                    // 读音差得远的改不了
        assertEquals("艾瑞", fix("艾瑞", keep = listOf("艾瑞")))   // 用户热词不会被改
        assertEquals("OK 我已经到家了!", fix("OK 我以经到家了!"))
    }

    @Test fun wordFixWiring() {
        val gz = File(root, "app/src/main/assets/wordfix/words.txt.gz")
        assertTrue(gz.isFile && gz.length() in 500_000L..2_000_000L)
        val first = java.util.zip.GZIPInputStream(gz.inputStream()).bufferedReader().use { r -> r.readLine() }
        assertTrue(first.startsWith("#total "))
        assertTrue(File(root, "app/src/main/assets/licenses/mit-jieba.txt").isFile)
        assertTrue(src("app/src/main/assets/licenses/index.json").contains("mit-jieba.txt"))
        val cs = src("app/src/main/java/com/iris/localai/ui/chat/ChatScreen.kt")
        assertTrue(cs.contains("WordFix.fixIfReady(raw,") && cs.contains("WordFix.preload(context)"))
        assertFalse(cs.contains("polishDictation"))
        assertFalse(File(root, "app/src/main/java/com/iris/localai/ui/chat/TextPolish.kt").exists())
        // 整句只有嗯 / 呃：保留
        assertEquals("嗯。", com.iris.localai.voice.DictationPolish.polish("嗯。"))
        assertEquals("嗯嗯", com.iris.localai.voice.DictationPolish.polish("嗯嗯"))
        assertEquals("呃", com.iris.localai.voice.DictationPolish.polish("呃"))
    }

    @Test fun missingComponentPrompt() {
        assertTrue(MissingRules.shouldAsk(dismissedThisRun = false, downloading = false))
        assertFalse(MissingRules.shouldAsk(dismissedThisRun = true, downloading = false))
        assertFalse(MissingRules.shouldAsk(dismissedThisRun = false, downloading = true))
        val c = src("app/src/main/java/com/iris/localai/components/Components.kt")
        assertTrue(c.contains("{ askMissing(Id.LITERT); return MISSING_LITERT }") && c.contains("{ askMissing(Id.VOICE); return MISSING_VOICE }"))
        assertTrue(src("app/src/main/java/com/iris/localai/engine/llama/LlamaHtp.kt").contains("askMissing(com.iris.localai.components.Components.Id.NPU)"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/MainActivity.kt").contains("ComponentMissingPrompt()"))
    }

    @Test fun yearEgg() {
        assertFalse(V4YearEgg.shouldShow(LocalDate.of(2026, 12, 31), "4.0.0 Beta3-full", false))
        assertTrue(V4YearEgg.shouldShow(LocalDate.of(2027, 1, 1), "4.0.0-full", false))
        assertFalse(V4YearEgg.shouldShow(LocalDate.of(2027, 3, 1), "4.0.2-full", true))
        assertFalse(V4YearEgg.shouldShow(LocalDate.of(2027, 3, 1), "5.0.0-full", false))
    }

    @Test fun componentDownloadSurvivesLeavingPage() {
        // Beta3 第5包：组件下载放 App 级后台作用域，离开主页 / 组件页不取消
        val c = java.io.File("src/main/java/com/iris/localai/components/Components.kt").readText()
        val p = java.io.File("src/main/java/com/iris/localai/ui/settings/ComponentsPage.kt").readText()
        org.junit.Assert.assertTrue(c.contains("fun installAsync(") && c.contains("SupervisorJob()"))
        org.junit.Assert.assertFalse(p.contains("Components.install(app") || p.contains("Components.install(context"))
        org.junit.Assert.assertTrue(p.contains("b404_cmp_started"))
    }
}
