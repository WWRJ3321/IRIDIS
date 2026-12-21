package com.iris.localai.data

import com.iris.localai.data.ModelAliases
import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V255Test {
    private fun src(rel: String) = listOf(rel, "../$rel").map { File(it) }.first { it.exists() }.readText()

    @Test fun notesShowOnceAfterUpgrade() {
        assertTrue(UpdateNotes.shouldShow(true, true, "2.5.4", "2.5.5"))
        assertTrue(UpdateNotes.shouldShow(true, true, "", "2.5.5"))
        assertFalse(UpdateNotes.shouldShow(true, true, "2.5.5", "2.5.5-full"))
        assertFalse(UpdateNotes.shouldShow(false, true, "", "2.5.5"))
        assertFalse(UpdateNotes.shouldShow(true, false, "", "2.5.5"))
        assertFalse(UpdateNotes.shouldShow(true, true, "2.5.4", "9.9.9"))
    }


    @Test fun aliasNormalize() {
        assertNull(ModelAliases.normalize("   "))
        assertNull(ModelAliases.normalize(null))
        assertEquals("a b", ModelAliases.normalize(" a\n b "))
        assertEquals(ModelAliases.MAX_LEN, ModelAliases.normalize("x".repeat(99))!!.length)
    }

    @Test fun localModelAlias() {
        val m = com.iris.localai.data.LocalModel("Foo-Q4_K_M.gguf", "/x", 1, com.iris.localai.data.ModelFormat.GGUF)
        assertEquals(m.fileDisplayName, m.displayName)
        assertEquals("我的模型", m.copy(alias = "我的模型").displayName)
    }

    @Test fun nanbeigeRecommended() {
        // 4.0.0 Beta4（RJ 12-22）：推荐只留南北阁 4.3，去掉 4.2
        val items = com.iris.localai.data.RecommendedCatalog.ITEMS
        assertTrue(items.none { it.id.startsWith(com.iris.localai.data.RecommendedCatalog.NANBEIGE_REPO) })
        assertTrue(items.any { it.id.startsWith(com.iris.localai.data.RecommendedCatalog.NANBEIGE43_REPO) })
        assertTrue(items.none { it.name.startsWith("Qwen3 ") })
    }


    @Test fun dimensity9500TabletAlias() {
        val n = com.iris.localai.engine.NpuIds
        assertEquals("mt6993", n.baseSocId("MT8910"))
        assertEquals("mt6993", n.aliasOf("MT8910"))
        assertEquals("mt6993", n.baseSocId("MT6993"))
        assertTrue(n.socMatches("mt6993", "MT8910"))
        assertEquals(com.iris.localai.data.DeviceRecommend.Chip.FLAGSHIP, com.iris.localai.data.DeviceRecommend.chip("Mediatek", "MT8910"))
        assertNull(n.aliasOf("MT8183"))
    }
}
