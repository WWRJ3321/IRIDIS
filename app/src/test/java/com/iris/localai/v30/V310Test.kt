package com.iris.localai.v30

import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.BenchExtra
import com.iris.localai.engine.BenchResult
import com.iris.localai.engine.BenchText
import com.iris.localai.engine.KvPrefixCache
import com.iris.localai.engine.resources.AutoThreads
import com.iris.localai.knowledge.DocText
import com.iris.localai.knowledge.KbFormats
import com.iris.localai.util.io.Attachments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 3.1.0：多格式识别、系统提示 KV 落盘、自动线程数、测速升级。 */
class V310Test {
    private fun src(p: String) = File("src/main/$p").let { if (it.exists()) it else File("app/" + it.path) }.readText()

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z -> for ((n, s) in files) { z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()); z.closeEntry() } }
        return bo.toByteArray()
    }

    @Test fun notes() {
        assertEquals("4.0.0 Beta1", UpdateNotes.RELEASES.first().version) // 4.0.0 Beta1
        assertEquals("3.0.1", UpdateNotes.find("3.0.1-full")?.version)
    }

    @Test fun docx() {
        val xml = """<w:document><w:body><w:p><w:pPr><w:tabs><w:tab w:val="left"/></w:tabs></w:pPr><w:r><w:t>你好</w:t></w:r><w:r><w:tab/><w:t xml:space="preserve"> A &amp; B</w:t></w:r></w:p>
            <w:tbl><w:tr><w:tc><w:p><w:r><w:t>c1</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>c2</w:t></w:r></w:p></w:tc></w:tr></w:tbl></w:body></w:document>"""
        val t = DocText.toText("a.docx", zip("word/document.xml" to xml))!!
        assertTrue(t, t.startsWith("你好\t A & B"))
        assertTrue(t, t.contains("c1") && t.contains("c2"))
    }

    @Test fun xlsx() {
        val wb = """<workbook><sheets><sheet name="表1" sheetId="1" r:id="rId1"/></sheets></workbook>"""
        val rels = """<Relationships><Relationship Id="rId1" Type="x" Target="worksheets/sheet1.xml"/></Relationships>"""
        val ss = """<sst><si><t>名字</t></si><si><r><t>A</t></r><r><t>B</t></r></si></sst>"""
        val sh = """<worksheet><sheetData><row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1"><v>3.5</v></c></row><row r="2"><c r="B2" t="s"><v>1</v></c><c r="C2" t="inlineStr"><is><t>x</t></is></c></row></sheetData></worksheet>"""
        val t = DocText.toText("b.xlsx", zip("xl/workbook.xml" to wb, "xl/_rels/workbook.xml.rels" to rels, "xl/sharedStrings.xml" to ss, "xl/worksheets/sheet1.xml" to sh))!!
        assertEquals("# 表1\n名字\t\t3.5\n\tAB\tx", t)
        assertEquals(27, DocText.col("AB12"))
    }

    @Test fun pptxAndOdf() {
        val s2 = """<p:sld><a:p><a:r><a:t>第二页</a:t></a:r></a:p></p:sld>"""
        val s10 = """<p:sld><a:p><a:r><a:t>十</a:t></a:r></a:p></p:sld>"""
        val p = DocText.toText("c.pptx", zip("ppt/slides/slide10.xml" to s10, "ppt/slides/slide2.xml" to s2))!!
        assertTrue(p, p.indexOf("第二页") < p.indexOf("十"))
        val odt = """<office:document-content><office:body><office:text><text:h>标题</text:h><text:p>a<text:s text:c="2"/>b</text:p></office:text></office:body></office:document-content>"""
        assertEquals("标题\na  b", DocText.toText("d.odt", zip("content.xml" to odt)))
        assertNull(DocText.toText("e.docx", "not a zip".toByteArray()))
    }

    @Test fun formats() {
        for (n in listOf("a.pdf", "a.docx", "a.XLSX", "a.pptx", "a.odt", "a.ods", "a.odp", "a.epub", "a.txt")) assertTrue(n, KbFormats.supported(n))
        assertFalse(KbFormats.supported("~\$temp.docx"))
        assertFalse(KbFormats.supported("a.doc"))
        assertTrue(Attachments.isDocument("x.pdf") && Attachments.isDocument("x.pptx"))
        assertEquals("pdf text", Attachments.documentText("x.pdf", ByteArray(4)) { "pdf text" })
        // GBK 中文 txt
        val gbk = "这是一段用 GBK 编码保存的中文文本，用来测试自动识别。".repeat(4).toByteArray(charset("GBK"))
        assertTrue(Attachments.fullTextOf(gbk)!!.startsWith("这是一段"))
        assertEquals("abc", Attachments.textOf("abc".toByteArray()))
    }

    @Test fun autoThreads() {
        assertEquals(listOf(4, 6, 8), AutoThreads.candidates(6, 8))
        assertEquals(listOf(2, 4), AutoThreads.candidates(4, 4))
        var e: AutoThreads.Entry? = null
        assertEquals(6, AutoThreads.pick(e, 6, 8))
        val speed = mapOf(4 to 8f, 6 to 10f, 8 to 12f)
        repeat(6) {
            val t = AutoThreads.pick(e, 6, 8)
            e = AutoThreads.record(e, 6, 8, t, speed.getValue(t))
        }
        assertEquals(8, e!!.locked)
        assertEquals(8, AutoThreads.pick(e, 6, 8))
        // 快不到 5% 仍用默认
        var f: AutoThreads.Entry? = null
        val flat = mapOf(4 to 9.9f, 6 to 10f, 8 to 10.3f)
        repeat(6) { val t = AutoThreads.pick(f, 6, 8); f = AutoThreads.record(f, 6, 8, t, flat.getValue(t)) }
        assertEquals(6, f!!.locked)
        // 档位默认变了就重新试
        assertEquals(4, AutoThreads.pick(e, 4, 8).let { if (it in listOf(2, 4, 6)) 4 else it })
    }

    @Test fun kvPrefixCache() {
        assertEquals(listOf("a", "b"), KvPrefixCache.victims(listOf(Triple("a", 1L, 400L), Triple("c", 3L, 400L), Triple("b", 2L, 400L)), 500L))
        assertTrue(KvPrefixCache.victims(listOf(Triple("a", 1L, 400L)), 500L).isEmpty())
        val t1 = KvPrefixCache.tag("/m.gguf", 1L to 2L, 1, true, false, 0)
        assertFalse(t1 == KvPrefixCache.tag("/m.gguf", 1L to 2L, 0, true, false, 0))
        val cpp = src("cpp/iris_engine.cpp")
        assertTrue(cpp.contains("llama_state_seq_save_file(ctx_, t.c_str(), 0, pre.data(), P)"))
        assertTrue(cpp.contains("llama_state_seq_load_file(ctx_, path.c_str(), 0, got.data(), got.size(), &n_out)"))
        assertTrue(src("cpp/jni_bridge.cpp").contains("nativeSetPrefixCache"))
        // NPU、安全模式不开
        assertTrue(src("java/com/iris/localai/engine/EngineManager.kt").contains("backend == Backend.NPU || !settings.current.kvDiskCache"))
    }

    @Test fun benchText() {
        val s = BenchText.format("Xiaomi K90", "Qwen3 4B", "CPU · llama.cpp", listOf(BenchResult(6, 300, 120.5f, 18.25f, 2500)),
            BenchExtra(1500, 100f, 15000, 38f, 41.5f), version = "3.1.0")
        assertTrue(s, s.contains("6 | 120.5 | 18.3 | 2500 ms"))
        assertTrue(s, s.contains("long prompt 1500 tok: 100.0 t/s, 15000 ms"))
        assertTrue(s, s.contains("temp 38.0 → 41.5 °C"))
    }
}
