package com.iris.localai.v40

import com.iris.localai.knowledge.KbGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4.0.2 第3包（4000203）：带附件来问时不插知识库。 */
class V4000203Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }

    @Test fun gate() {
        assertTrue(KbGate.skip("给这篇文章写一个两百字的读后感，并且适当地启发我思考", true))
        assertFalse(KbGate.skip("给这篇文章写一个两百字的读后感", false))
        assertFalse(KbGate.skip("结合我的知识库，对比一下这张图", true))
        assertFalse(KbGate.skip("compare this with my notes", true))
    }

    @Test fun wiring() {
        val s = File(root, "app/src/main/java/com/iris/localai/ui/chat/ChatViewModelMemory.kt").readText()
        assertTrue(s.contains("KbGate.skip(user.content, user.attachments.isNotEmpty())"))
        listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es").forEach { l ->
            assertTrue(l, File(root, "app/src/main/res/$l/strings.xml").readText().contains("name=\"r402_n5\""))
        }
    }
}
