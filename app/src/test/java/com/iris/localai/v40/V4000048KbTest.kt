package com.iris.localai.v40

import com.iris.localai.knowledge.DocText
import com.iris.localai.knowledge.EpubText
import com.iris.localai.knowledge.KbCap
import com.iris.localai.knowledge.KbChunk
import com.iris.localai.knowledge.KbCover
import com.iris.localai.knowledge.KbEmbedModels
import com.iris.localai.knowledge.KbFileEntry
import com.iris.localai.knowledge.KbFormats
import com.iris.localai.knowledge.KbHit
import com.iris.localai.knowledge.KbPrompt
import com.iris.localai.knowledge.KbSource
import com.iris.localai.knowledge.KbVecSave
import com.iris.localai.knowledge.KbVecStore
import com.iris.localai.knowledge.KbVectors
import com.iris.localai.ui.settings.ContextMemoryText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 4.0.0 Beta7 第9包（4000048）：知识库修复 A7–A12、文案、版本。 */
class V4000048KbTest {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun file(p: String) = File(root, p).readText()
    private fun src(p: String) = file("app/src/main/java/com/iris/localai/$p")
    private val dirs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z -> for ((n, s) in files) { z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()); z.closeEntry() } }
        return bo.toByteArray()
    }

    // ---- A7 补向量省写盘、出锁写、兜底、总段数上限 ----

    @Test fun a7SaveCadence() {
        assertFalse(KbVecSave.due(0, 999_999))
        assertFalse(KbVecSave.due(999, 29_999))
        assertTrue(KbVecSave.due(1000, 0))
        assertTrue(KbVecSave.due(1, 30_000))
        assertEquals(1000, KbVecSave.EVERY); assertEquals(30_000L, KbVecSave.EVERY_MS)
        val s = src("knowledge/KbSemantic.kt")
        assertFalse(s.contains("SAVE_EVERY"))
        assertTrue(s.contains("KbVecSave.due("))
        // 在 vLock 里只拷贝，写盘在锁外
        val save = s.substringAfter("private fun save(m: KbEmbedModels.Model)").substringBefore("\n    }\n")
        assertTrue(save, save.contains("synchronized(vLock) { store?.takeIf { it.modelId == m.id }?.copy() }"))
        assertTrue(save.contains("synchronized(fileLock) { snap.write(vectorFile) }"))
        // 补向量协程兜底（含内存不够）
        val fill = s.substringAfter("fun indexChanged()").substringBefore("\n    }\n")
        assertTrue(fill.contains("catch (t: Throwable)") && fill.contains("CancellationException"))
    }

    @Test fun a7CopyIsSnapshot() {
        val st = KbVecStore("m", 2)
        st.put(1L, floatArrayOf(1f, 0f))
        val c = st.copy()
        st.put(2L, floatArrayOf(0f, 1f))
        assertEquals(1, c.size); assertEquals(2, st.size)
        val dir = java.nio.file.Files.createTempDirectory("kb48").toFile()
        val f = File(dir, KbVecStore.FILE)
        c.write(f)
        assertEquals(1, KbVecStore.read(f, "m")!!.size)
        dir.deleteRecursively()
    }

    @Test fun a7TotalChunkCap() {
        fun e(p: String, n: Int) = KbFileEntry(p, 1, 1, List(n) { "$p$it" })
        val out = KbCap.fit(listOf(e("old", 90)), listOf(e("a", 5), e("b", 10), e("c", 3)), max = 100)
        assertEquals(listOf(5, 5, 0), out.map { it.chunks.size })
        assertEquals(listOf(false, true, true), out.map { it.truncated })
        assertEquals(listOf("b0", "b1", "b2", "b3", "b4"), out[1].chunks)
        // 放得下就原样
        val fit = KbCap.fit(emptyList(), listOf(e("a", 3)), max = 100)
        assertEquals(listOf(e("a", 3)), fit)
        assertEquals(20_000, KbCap.MAX_CHUNKS)
        assertTrue(src("knowledge/KnowledgeBase.kt").contains("KbCap.fit(plan.keep,"))
    }

    // ---- A8 删文件后立即清向量 ----

    @Test fun a8PruneOnDelete() {
        val kb = src("knowledge/KnowledgeBase.kt")
        val del = kb.substringAfter("fun delete(path: String)").substringBefore("\n    }\n")
        assertTrue(del.contains("semantic?.prune()"))
        val delFolder = kb.substringAfter("fun deleteFolder(path: String)").substringBefore("\n    }\n")
        assertTrue(delFolder.contains("semantic?.prune()"))
        val sem = src("knowledge/KbSemantic.kt").substringAfter("fun prune()").substringBefore("\n    fun cancel()")
        assertTrue(sem.contains("retain(") && sem.contains("vectorFile.delete()"))
        val st = KbVecStore("m", 1)
        st.put(1L, floatArrayOf(1f)); st.put(2L, floatArrayOf(1f))
        assertTrue(st.retain(setOf(2L)))
        assertEquals(1, st.size); assertFalse(1L in st)
    }

    // ---- A9 余弦很高的段关键词没命中也放行 ----

    @Test fun a9HighCosinePasses() {
        val chunks = (0 until 4).map { KbChunk("d$it.md", "t$it", 0) }
        val cover = KbCover(2, 2, 1.0, 0.5, false, false)
        val bm = listOf(KbHit("d0.md", "t0", 3.0, 0, cover = cover))
        val min = KbEmbedModels.QWEN3_MIN_COS
        // d3 只有向量命中，余弦 0.80（≥ 0.45 + 0.2）：原来 RRF 分数够不到相对门槛被砍
        val out = KbVectors.select(chunks, bm, doubleArrayOf(0.30, 0.20, 0.10, 0.80), min)
        assertEquals(listOf("d0.md", "d3.md"), out.map { it.file }) // 关键词命中仍排前面
        // 余弦一般（0.60 < 0.65）照旧不放行（保守）
        assertEquals(listOf("d0.md"), KbVectors.select(chunks, bm, doubleArrayOf(0.30, 0.20, 0.10, 0.60), min).map { it.file })
        assertEquals(0.2, KbVectors.HIGH_COS_MARGIN, 1e-9)
    }

    // ---- A10 写死中文改资源字符串 ----

    @Test fun a10Strings() {
        assertEquals("合同.md · 第 3 段", KbSource.display(KbSource.label(KbHit("合同.md", "x", 1.0, 2))))
        assertEquals("合同.md", KbSource.display("合同.md"))
        assertEquals("合同.md" to 2, KbSource.parse("合同.md · 第 3 段")) // 存着的标签格式不变
        assertEquals("引用 2 段知识库", KbPrompt.chip(2))
        val mi = src("ui/chat/MessageItem.kt")
        assertTrue(mi.contains("KbSource.display(label), null) { open = label }"))
        assertTrue(mi.contains("title = KbSource.display(label)"))
        assertFalse(src("knowledge/KnowledgeCore.kt").contains("\"引用 \$n 段知识库\""))
        val en = file("app/src/main/res/values-en/strings.xml")
        assertTrue(en.contains("<string name=\"b709_kb_part\">%1\$s · part %2\$d</string>"))
    }

    // ---- A11 公共目录时设置页说准确 ----

    @Test fun a11PrivacyText() {
        assertEquals(ContextMemoryText.PRIVACY, ContextMemoryText.privacy(false))
        val shared = ContextMemoryText.privacy(true)
        assertTrue(shared, shared.contains("其他应用可能读到") && shared.contains("不上传"))
        assertFalse(shared.contains("全部保存在这台手机里"))
        for (w in ContextMemoryText.FORBIDDEN) assertFalse(w, shared.contains(w))
        assertTrue(src("ui/settings/ContextMemoryPage.kt").contains("ContextMemoryText.privacy(shared)"))
    }

    // ---- A12 PDF / EPUB / Office 截断提示 ----

    @Test fun a12TruncationFlag() {
        val docx = zip("word/document.xml" to "<w:document><w:body><w:p><w:r><w:t>一二三四五六七八九十</w:t></w:r></w:p></w:body></w:document>")
        val cut = DocText.extract("a.docx", docx, maxChars = 4)
        assertEquals("一二三四", cut.text); assertTrue(cut.truncated)
        val whole = DocText.extract("a.docx", docx)
        assertEquals("一二三四五六七八九十", whole.text); assertFalse(whole.truncated)
        assertEquals(whole.text, DocText.toText("a.docx", docx))
        val opf = "<package><manifest><item id='a' href='a.xhtml'/><item id='b' href='b.xhtml'/></manifest><spine><itemref idref='a'/><itemref idref='b'/></spine></package>"
        val epub = zip("META-INF/container.xml" to "<container><rootfiles><rootfile full-path='c.opf'/></rootfiles></container>", "c.opf" to opf,
            "a.xhtml" to "<html><body><p>第一章内容</p></body></html>", "b.xhtml" to "<html><body><p>第二章内容</p></body></html>")
        val e1 = EpubText.extract(epub, maxChars = 5)
        assertTrue(e1.truncated); assertEquals("第一章内容", e1.text)
        val e2 = EpubText.extract(epub)
        assertFalse(e2.truncated); assertTrue(e2.text!!.contains("第二章内容"))
        assertFalse(KbFormats.extract("a.txt", "hello".toByteArray()).truncated)
        assertEquals("hello", KbFormats.text("a.txt", "hello".toByteArray()))
        // 收录时写进 truncated，界面用「只收录了前一部分」
        assertTrue(src("knowledge/KnowledgeBase.kt").contains("truncated = x.truncated"))
        assertTrue(src("util/io/PdfText.kt").contains("doc.numberOfPages > MAX_PAGES"))
        assertTrue(src("IrisApp.kt").contains("KbFormats.pdfCut = "))
        assertTrue(src("ui/agent/KnowledgePage.kt").contains("R.string.b709_kb_partial"))
    }

    // ---- 文案与版本 ----

    @Test fun stringsAndVersion() {
        val keys = listOf("b709_mem_saved_always", "b709_mem_saved_related", "b709_mem_add", "b709_mem_edit", "b709_mem_remove", "b709_mem_old",
            "b709_mem_content", "b709_mem_bad_target", "b709_mem_all", "b709_kb_part", "b709_kb_cited", "b709_kb_partial", "b709_privacy_shared",
            "b701_n21", "b701_n22", "b701_n23", "b701_n24")
        for (d in dirs) {
            val xml = file("app/src/main/res/$d/strings.xml")
            for (k in keys) assertTrue("$d $k", xml.contains("name=\"$k\""))
            assertFalse(d, xml.contains("\\\\\""))
        }
        val g = file("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 4000048)
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta[78])?\"").containsMatchIn(g)) // Beta8 起放宽
        assertTrue(file("CHANGELOG.md").contains("4000048（Beta7 第9包）"))
        val notes = src("data/UpdateNotes.kt")
        for (k in listOf("b701_n21", "b701_n22", "b701_n23", "b701_n24")) assertTrue(k, notes.contains("R.string.$k"))
    }
}
