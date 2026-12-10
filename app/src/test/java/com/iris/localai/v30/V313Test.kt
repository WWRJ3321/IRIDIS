package com.iris.localai.v30

import com.iris.localai.data.DeviceRecommend
import com.iris.localai.data.RecommendedCatalog
import com.iris.localai.data.UpdateNotes
import com.iris.localai.engine.NpuIds
import com.iris.localai.engine.geniex.GenieXLibs
import com.iris.localai.imagegen.DeviceProbe
import com.iris.localai.translate.HyMt
import com.iris.localai.ui.chat.VoiceThrow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.1.3：语音按钮「抛出」进入语音页、平板 / 变体芯片编号映射、Hy-MT3 1.8B 翻译模型。 */
class V313Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    // ---- 1 语音按钮抛出

    @Test fun throwArcGoesUpAndLands() {
        val sx = 900f; val sy = 2200f; val ex = 540f; val ey = 900f
        val a = VoiceThrow.point(0f, sx, sy, ex, ey)
        val z = VoiceThrow.point(1f, sx, sy, ex, ey)
        assertEquals(sx, a[0], 0.01f); assertEquals(sy, a[1], 0.01f)
        assertEquals(ex, z[0], 0.01f); assertEquals(ey, z[1], 0.01f)
        // 弧线：中途比直线高（y 更小），且最高点高过终点
        val mid = VoiceThrow.point(0.5f, sx, sy, ex, ey)
        assertTrue(mid[1] < (sy + ey) / 2f)
        val top = (0..100).minOf { VoiceThrow.point(it / 100f, sx, sy, ex, ey)[1] }
        assertTrue(top < ey)
        // 出界的 t 夹住
        assertEquals(ex, VoiceThrow.point(1.5f, sx, sy, ex, ey)[0], 0.01f)
    }

    @Test fun throwGrowsAndRespectsReduceMotion() {
        assertEquals(0f, VoiceThrow.grow(0f), 0f)
        assertEquals(1f, VoiceThrow.grow(0.9f), 0f)
        assertEquals(1f, VoiceThrow.grow(1f), 0f)
        assertEquals(132f, VoiceThrow.lerp(48f, 132f, 1f), 0.01f)
        assertTrue(VoiceThrow.DURATION_MS in 400..500)
        assertTrue(VoiceThrow.FADE_MS < VoiceThrow.DURATION_MS)
        assertFalse(VoiceThrow.shouldFly(reduce = true, hasButton = true))
        assertFalse(VoiceThrow.shouldFly(reduce = false, hasButton = false))
        assertTrue(VoiceThrow.shouldFly(reduce = false, hasButton = true))
    }

    @Test fun throwWiredAsOverlayNotDialog() {
        val chat = src("ui/chat/ChatScreen.kt")
        // 3.3.5：单击语音按钮直接全屏；3.4.6 对话条样式删除
        assertTrue(chat.contains("voiceThrow.pending = true"))
        assertTrue(chat.contains("VoiceThrowLayer(voiceThrow"))
        assertTrue(chat.contains("derivedStateOf { voiceThrow.flying"))
        assertTrue(chat.contains("onOrbBounds = { voiceThrow.orb = it }"))
        val composer = src("ui/chat/Composer.kt")
        assertTrue(composer.contains("onVoiceBounds(it.boundsInRoot())"))
        val overlay = src("ui/chat/VoiceOverlay.kt")
        assertTrue(overlay.contains("onOrbBounds(it.boundsInRoot())"))
        assertFalse(overlay.contains("Dialog("))
        assertFalse(src("ui/chat/VoiceThrow.kt").contains("LocalDecorativeMotion"))
        assertEquals(0.60f, VoiceThrow.ORB_DISC_FRACTION, 0f) // VoiceOrb r0 = 0.30 × minDimension
        assertTrue(overlay.contains("size.minDimension * 0.30f"))
    }

    // ---- 2 平板 / 变体芯片编号

    @Test fun mediatekTabletAliases() {
        val cases = mapOf(
            "MT8798" to "mt6983", "MT8798Z/CNZA" to "mt6983", // 天玑 9000 / 9000+
            "MT8796" to "mt6989", "MT8796W/TNZA" to "mt6989", // 9300 / 9300+
            "MT8799" to "mt6991", "MT8799Z/TNZB" to "mt6991", // 9400+ / 9500s
            "MT8910" to "mt6993", // 9500
            "MT8795Z/TNZA" to "mt6895", "MT8792Z/NB" to "mt6897", // 8100 / 8300·8350
        )
        for ((raw, phone) in cases) {
            assertEquals(raw, phone, NpuIds.baseSocId(raw))
            assertEquals(raw, phone, NpuIds.aliasOf(raw))
        }
        // 手机自身编号不变、不算别名
        assertEquals("mt6991", NpuIds.baseSocId("MT6991"))
        assertNull(NpuIds.aliasOf("MT6991"))
        // 没核实的不加：天玑 9200 / 8400 没有平板编号，MT8797（Kompanio 1300T）不映射
        assertNull(NpuIds.aliasOf("MT8797"))
        assertFalse(NpuIds.SOC_ALIAS.containsValue("mt6985"))
        assertFalse(NpuIds.SOC_ALIAS.containsValue("mt6899"))
    }

    @Test fun mediatekTabletFeatures() {
        assertEquals("mt6991", NpuIds.baseSocId("MT8799"))
        assertEquals("mt6989", NpuIds.baseSocId("MT8796W/CNZA"))
        assertTrue(NpuIds.socMatches("mt6991", "MT8799"))
        assertFalse(NpuIds.socMatches("mt6993", "MT8799"))
        assertEquals(DeviceRecommend.Chip.FLAGSHIP, DeviceRecommend.chip("Mediatek", "MT8799"))
        assertEquals(DeviceRecommend.Chip.FLAGSHIP, DeviceRecommend.chip("Mediatek", "MT8799Z/TNZB"))
        assertEquals(DeviceRecommend.Chip.FLAGSHIP, DeviceRecommend.chip("Mediatek", "MT8796"))
        assertEquals(DeviceRecommend.Chip.MID, DeviceRecommend.chip("Mediatek", "MT8792"))
        assertEquals(DeviceRecommend.Vendor.MEDIATEK, DeviceRecommend.vendor("", "MT8799"))
    }

    @Test fun qualcommVariantsAndCodenames() {
        for (raw in listOf("SM8650-AC", "SM8650Q-AB", "sm8650", "pineapple", "lanai")) {
            assertEquals(raw, 75, NpuIds.hexagonArch("QTI", raw))
            assertEquals(raw, 75, GenieXLibs.hexagonArch("QTI", raw))
            assertEquals(raw, 75, DeviceProbe.htpArch(raw))
        }
        assertEquals(79, GenieXLibs.hexagonArch("QTI", "SM8750-3-AB"))
        assertEquals(79, GenieXLibs.hexagonArch("QTI", "sun"))
        assertEquals(81, NpuIds.hexagonArch("QTI", "canoe"))
        assertEquals(73, DeviceProbe.htpArch("kalama"))
        assertEquals("sm8850", NpuIds.baseSocId("SM8850-AC"))
        assertNull(GenieXLibs.hexagonArch("Mediatek", "sun"))
        assertNull(NpuIds.aliasOf("waipio")) // 8 Gen 1 / 8+ Gen 1 / 7+ Gen 2 共用，不映射
        assertNull(NpuIds.hexagonArch("QTI", "SM8635")) // 8s Gen 3 是另一颗芯片
        assertEquals(DeviceRecommend.Chip.FLAGSHIP, DeviceRecommend.chip("QTI", "pineapple"))
    }

    @Test fun displayName() {
        assertEquals("MT8799（≈ MT6991）", NpuIds.displaySoc("MT8799"))
        assertEquals("SM8750", NpuIds.displaySoc("SM8750"))
        assertEquals("", NpuIds.displaySoc(null))
        assertTrue(root("app/src/full/java/com/iris/localai/engine/litert/QualcommNpuRuntime.kt").contains("NpuIds.displaySoc(soc)"))
        assertTrue(root("app/src/full/java/com/iris/localai/engine/geniex/GenieXRuntime.kt").contains("NpuIds.displaySoc(soc)"))
    }

    // ---- 3 Hy-MT3 1.8B

    @Test fun hyMt3TemplateStaysForImportedFiles() {
        // 3.4.6：Hy-MT3 推荐卡已删（D-05），用户自己导入的 Hy-MT3 仍按文件名走官方模板与采样。
        assertTrue(RecommendedCatalog.ITEMS.none { it.name.startsWith("Hy-MT3") })
        assertTrue(HyMt.matches("Hy-MT3-1.8B-Q4_0.gguf"))
        assertEquals(HyMt.OFFICIAL, HyMt.sampling("Hy-MT3-1.8B-Q4_0.gguf"))
    }

    // ---- 发布

    @Test fun release() {
        val r = UpdateNotes.find("3.1.3")!!
        assertEquals("3.1.3", r.version)
        assertEquals(3, r.items.size)
        assertTrue(r.items.all { it.res != 0 })
        val cl = root("CHANGELOG.md")
        assertTrue(cl.indexOf("## 3.1.3") in 0 until cl.indexOf("## 3.1.2"))
        assertFalse(cl.substringBefore("## 3.1.2").contains("未真机测试"))
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (k in listOf("b313_n1", "b313_n2", "b313_n3")) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
    }
}
