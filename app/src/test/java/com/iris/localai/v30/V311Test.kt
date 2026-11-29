package com.iris.localai.v30

import com.iris.localai.agent.core.Citations
import com.iris.localai.data.GgufSearch
import com.iris.localai.data.UpdateNotes
import com.iris.localai.imagegen.ImageGenFiles
import com.iris.localai.knowledge.KbPrompt
import com.iris.localai.ui.chat.ActionIcons
import com.iris.localai.ui.chat.ThinkMotion
import com.iris.localai.ui.chat.VoiceLayout
import com.iris.localai.ui.markdown.CiteBadge
import com.iris.localai.ui.settings.AppIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.1.1：引用角标、应用图标切换、MNN 搜索下载、生图私有保存、思考/语音页参数。 */
class V311Test {
    private fun src(p: String) = File("src/main/$p").let { if (it.exists()) it else File("app/" + it.path) }.readText()
    private val sources = listOf(Citations.Source(1, "A", "https://a.com/x"), Citations.Source(2, "B", "https://b.org/y"))

    // ---- A 引用角标

    @Test fun citationJoinsPreviousText() {
        val out = Citations.linkify("据报道 [1]。另见[1][2]，以及【2】", sources)
        assertTrue(out.contains("据报道\u2060[¹](https://a.com/x)。"))
        assertTrue(out.contains("另见\u2060[¹](https://a.com/x)\u2060[²](https://b.org/y)，"))
        assertTrue(out.endsWith("以及\u2060[²](https://b.org/y)"))
        // unknown number and code stay as written (with their space)
        assertEquals("x [3] `a[1]`", Citations.linkify("x [3] `a[1]`", sources))
    }

    @Test fun citationMarkNumber() {
        assertEquals(1, Citations.markNumber("¹"))
        assertEquals(12, Citations.markNumber("¹²"))
        assertNull(Citations.markNumber("1"))
        assertNull(Citations.markNumber("链接"))
        assertNull(Citations.markNumber(""))
        assertNull(Citations.markNumber("⁰"))
        assertTrue(CiteBadge.widthSp(12) > CiteBadge.widthSp(1))
        assertTrue(CiteBadge.HEIGHT_SP in 12f..18f)
    }

    @Test fun kbMarksUnchanged() {
        // 3.0.1 r3 behaviour: one mark per line, as plain superscript (no link)
        val t = KbPrompt.tidyMarks("苹果是水果[1]。也很甜[1]。", 1)
        assertEquals(1, t.count { it == '¹' })
        assertFalse(t.contains("[1]"))
        assertFalse(t.contains("]("))
        assertTrue(src("java/com/iris/localai/ui/chat/MessageItem.kt").contains("KbSourceChips(citedKb, message.kbSources)"))
    }

    @Test fun citationRenderedAsBadge() {
        val md = src("java/com/iris/localai/ui/markdown/MarkdownView.kt")
        assertTrue(md.contains("appendInlineContent(id"))
        assertTrue(md.contains("Citations.markNumber(n.text)"))
    }

    // ---- C 应用图标

    @Test fun appIconPlanEnablesTargetFirst() {
        for (v in AppIcons.Variant.entries) {
            val p = AppIcons.plan(v)
            assertEquals(v to true, p.first())
            assertEquals(1, p.count { it.second })
            assertEquals(AppIcons.Variant.entries.toSet(), p.map { it.first }.toSet())
        }
    }

    @Test fun appIconResolve() {
        assertEquals(AppIcons.Variant.DEFAULT, AppIcons.resolve(emptyMap()))
        assertEquals(AppIcons.Variant.NIGHT, AppIcons.resolve(mapOf(AppIcons.Variant.DEFAULT to 2, AppIcons.Variant.NIGHT to 1)))
        assertEquals(AppIcons.Variant.AURORA, AppIcons.resolve(mapOf(AppIcons.Variant.AURORA to 1)))
        // nothing on → treated as default (never lose the launcher entry in the picker)
        assertEquals(AppIcons.Variant.DEFAULT, AppIcons.resolve(AppIcons.Variant.entries.associateWith { 2 }))
        val manifest = src("AndroidManifest.xml")
        assertTrue(manifest.contains("android:name=\".ui.LauncherDefault\"") && manifest.contains(".ui.LauncherNight") && manifest.contains(".ui.LauncherAurora"))
        assertEquals(3, Regex("android.intent.category.LAUNCHER\" />").findAll(manifest.substringAfter("<application")).count())
    }

    // ---- D MNN 搜索

    @Test fun mnnRepoRecognised() {
        assertTrue(GgufSearch.looksMnn("taobao-mnn/Qwen3-4B-MNN"))
        assertTrue(GgufSearch.looksMnn("taobao-mnn/gemma-3-1b-it-mnn"))
        assertFalse(GgufSearch.looksMnn("Qwen/Qwen3-4B-GGUF"))
        assertFalse(GgufSearch.looksMnn("Qwen3-4B-MNN"))
        assertFalse(GgufSearch.looksGguf("taobao-mnn/Qwen3-4B-MNN"))
        assertTrue(GgufSearch.hfMnnSearchPath("qwen").contains("author=taobao-mnn"))
        val hits = GgufSearch.parseHfMnnSearch(
            """[{"id":"taobao-mnn/Qwen3-4B-MNN","downloads":10,"likes":2,"lastModified":"2026-05-01T00:00:00.000Z"},
               {"id":"taobao-mnn/stable-diffusion-v1-5-mnn-general","downloads":5}]""",
        )
        assertEquals(1, hits.size)
        assertTrue(hits[0].mnn)
        assertEquals(4_000_000_000L, hits[0].params)
    }

    @Test fun mnnFileSet() {
        val files = listOf("config.json" to 1_000L, "llm.mnn" to 2_000L, "llm.mnn.weight" to 3_000_000L, "tokenizer.txt" to 500L, "README.md" to 900L)
        assertEquals(3_003_500L, GgufSearch.mnnBytes(files))
        assertEquals(0L, GgufSearch.mnnBytes(listOf("model-q4.gguf" to 10L)))
        assertEquals(0L, GgufSearch.mnnBytes(listOf("sub/config.json" to 1L, "sub/llm.mnn" to 1L)))
    }

    // ---- G 生图保存位置

    @Test fun imageResultRoot() {
        val priv = File("/data/files/workspace"); val ws = File("/sdcard/Download/IRIDIS/workspace")
        assertEquals(priv, ImageGenFiles.resultRoot(priv, ws, forAgent = false))
        assertEquals(ws, ImageGenFiles.resultRoot(priv, ws, forAgent = true))
        assertTrue(ImageGenFiles.isHistoryFile(ImageGenFiles.outputFile(priv, java.time.LocalDateTime.of(2026, 11, 28, 12, 0))))
    }

    // ---- E / F

    @Test fun motionAndLayout() {
        assertTrue(ThinkMotion.ICON_SCALE_MIN in 0.8f..0.95f)
        assertTrue(ThinkMotion.SHIMMER_MS >= 1800)
        assertEquals(18, ActionIcons.SIZE_DP)
        assertTrue(VoiceLayout.LABEL_DP >= VoiceLayout.BUTTON_DP)
    }

    @Test fun release() {
        val r = UpdateNotes.RELEASES.first()
        assertEquals("3.1.1", r.version)
        assertTrue(r.items.size in 3..5)
        assertTrue(r.items.all { it.res != 0 })
    }

    @Test fun thinkOrbit() {
        val a = ThinkMotion.planets(0f); val b = ThinkMotion.planets(0.25f)
        assertEquals(2, a.size)
        assertEquals(1f, a[0].x, 1e-4f); assertEquals(1f, b[0].z, 1e-4f) // quarter turn: outer planet in front
        assertEquals(-1f, a[1].x, 1e-4f) // inner planet starts opposite
        assertTrue(a[0].tilt == -a[1].tilt && a[0].tilt != 0f) // crossing orbits form an X
    }

    @Test fun thinkOrbitFollowsSpeed() {
        assertEquals(ThinkMotion.SLOW_MS, ThinkMotion.periodMs(0f), 1e-3f)
        assertEquals(ThinkMotion.FAST_MS, ThinkMotion.periodMs(80f), 1e-3f)
        assertTrue(ThinkMotion.periodMs(20f) < ThinkMotion.periodMs(10f))
        assertEquals(3f, ThinkMotion.tokens("ab用户说", 2), 1e-4f)
        assertEquals(2f, ThinkMotion.tokens("hello world!", 4), 1e-4f)
    }
}
