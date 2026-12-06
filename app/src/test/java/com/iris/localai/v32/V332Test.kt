package com.iris.localai.v32

import com.iris.localai.agent.core.Args
import com.iris.localai.agent.core.ParsedReply
import com.iris.localai.agent.core.ToolCallParser
import com.iris.localai.data.DownloadSources
import com.iris.localai.data.RecommendedCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.2.5 vc332：llama.cpp b12939（MiniCPM5 MoE）、Hexagon 运行库同一提交、MiniCPM5 推荐与 XML 工具调用。 */
class V332Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun call(r: ParsedReply) = (r as ParsedReply.Call).call

    @Test fun llamaPinAndHexagonSameRelease() {
        val deps = root("scripts/fetch-deps.sh")
        assertTrue(deps.contains("LLAMA_COMMIT=\"0df40737cdbfc607aab2f21a5b75eec6d36be656\""))
        val htp = root("scripts/build-llama-htp.sh")
        assertTrue(htp.contains("REL=b12939"))
        // since b12939 the host builds the skel name from the "libggml-htp-v" prefix; the rename must cover it
        assertTrue(htp.contains("libiris-htp-v\\x00"))
        assertTrue(htp.contains("llvm-nm"))
        // prebuilt-assets/ is not in git; checked only where the CI output was unpacked
        File("prebuilt-assets/htp/VERSION").let { if (it.exists()) it else File("../prebuilt-assets/htp/VERSION") }
            .takeIf { it.exists() }?.let { assertEquals("b12939", it.readText().trim()) }
    }

    @Test fun minicpm5NativeCall() {
        val r = call(ToolCallParser.parse("<think>\n先搜一下\n</think>\n\n<function name=\"web_search\"><param name=\"query\">香港 天气</param></function>"))
        assertEquals("web_search", r.name)
        assertEquals("香港 天气", Args.str(r.args, "query"))
        val w = call(ToolCallParser.parse("好的。\n<function name=\"write_file\"><param name=\"path\">a.html</param><param name=\"content\"><![CDATA[<p>a & b</p>\n<p>c</p>]]></param></function>"))
        assertEquals("write_file", w.name)
        assertEquals("a.html", Args.str(w.args, "path"))
        assertEquals("<p>a & b</p>\n<p>c</p>", Args.str(w.args, "content"))
    }

    @Test fun minicpm5CallInsideThinkingIsOnlyAMention() {
        val r = ToolCallParser.parse("<think>\n也许 <function name=\"web_search\"><param name=\"query\">x</param></function>\n</think>\n\n今天晴。")
        assertTrue(r is ParsedReply.Final)
    }

    @Test fun minicpm5StreamStopsAndHides() {
        val s = "查一下。\n<function name=\"web_search\"><param name=\"query\">x</param></function>\n<tool_response>"
        val end = ToolCallParser.callEnd(s)
        assertNotNull(end)
        assertTrue(s.substring(0, end!!).endsWith("</function>"))
        assertNull(ToolCallParser.callEnd("查一下。\n<function name=\"web_search\"><param name=\"query\">x"))
        assertEquals("查一下。", ToolCallParser.visibleText("查一下。\n<function name=\"web_search\"><param name=\"query\">x"))
        assertFalse(ToolCallParser.stripCalls(s).contains("function"))
        // ordinary prose / code is untouched
        assertEquals("function name(x) {}", ToolCallParser.stripCalls("function name(x) {}"))
    }

    @Test fun minicpm5Catalog() {
        // vc340 换成 LCO 一项；vc341 普通版两项恢复（LCO 在后面，V341Test 细查）
        val q4 = RecommendedCatalog.byId(RecommendedCatalog.MINICPM5_REPO)!!
        val q3 = RecommendedCatalog.byId(RecommendedCatalog.MINICPM5_APEX_REPO)!! // vc344 Q3 → APEX
        assertEquals("openbmb/MiniCPM5-15B-A2.5B-GGUF", q4.repoId)
        assertEquals(9_115_883_936L, q4.sizeBytes)
        assertEquals(7_375_484_160L, q3.sizeBytes)
        assertEquals("MiniCPM5-15B-A2.5B-Q4_K_M.gguf", (q4.kind as RecommendedCatalog.Kind.Gguf).file)
        assertEquals("MiniCPM5-15B-A2.5B-APEX-I-Compact.gguf", (q3.kind as RecommendedCatalog.Kind.Gguf).file)
        assertEquals("Apache-2.0", q4.licence); assertEquals("Apache-2.0", q3.licence)
        assertEquals("OpenBMB/MiniCPM5-15B-A2.5B-GGUF", DownloadSources.modelScopeFor(RecommendedCatalog.MINICPM5_REPO)!!.id)
        assertEquals("mudler/MiniCPM5-15B-A2.5B-APEX-GGUF", DownloadSources.modelScopeFor(RecommendedCatalog.MINICPM5_APEX_REPO)!!.id)
        val chat = RecommendedCatalog.section(RecommendedCatalog.Section.CHAT)
        assertTrue(chat.indexOf(q3) + 1 == chat.indexOf(q4)) // same series, smaller first
    }

}
