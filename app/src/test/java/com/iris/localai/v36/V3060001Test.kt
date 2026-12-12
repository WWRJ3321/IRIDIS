package com.iris.localai.v36

import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.chat.InAppPhotos
import com.iris.localai.voice.Hotwords
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.6.0 第 1 包（3060001）：自带相机 / 相册 + 语音热词。 */
class V3060001Test {
    private fun file(p: String) = File(p).let { if (it.exists()) it else File("../$p") }
    private fun root(p: String) = file(p).readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun version() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3060001)
        val r = UpdateNotes.RELEASES.first { it.version == "3.6.0" }
        assertEquals(3, r.items.size)
        assertTrue(r.items.all { it.res != 0 })
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val x = root("app/src/main/res/$d/strings.xml")
            for (k in listOf("b360_n1", "b360_n2", "b360_n3", "b360_hot_title", "b360_pick_n", "b360_use_system")) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
        val ch = root("CHANGELOG.md")
        assertTrue(ch.indexOf("## 3.6.0\n") in 0 until ch.indexOf("## 3.5.8\n"))
    }

    // 假拼音表（单测里没有 ICU）
    private val py = Hotwords.Pinyin { c ->
        mapOf('鸢' to "yuan", '尾' to "wei", '原' to "yuan", '味' to "wei", '为' to "wei", '千' to "qian", '问' to "wen",
            '前' to "qian", '文' to "wen", '张' to "zhang", '三' to "san", '丰' to "feng", '章' to "zhang", '山' to "shan",
            '峰' to "feng", '赞' to "zan", '我' to "wo", '的' to "de", '喜' to "xi", '欢' to "huan")[c]
    }

    @Test fun hotwordsParse() {
        assertEquals(listOf("鸢尾", "IRIDIS", "千问"), Hotwords.parse("鸢尾\n IRIDIS ，千问、千问\n一\n"))
        assertEquals(0, Hotwords.count("  \n"))
    }

    @Test fun hotwordsReplaceSameSound() {
        assertEquals("我喜欢鸢尾", Hotwords.apply("我喜欢原味", listOf("鸢尾"), py))
        assertEquals("千问的", Hotwords.apply("前文的", listOf("千问"), py))
        // 原文本来就是热词：不变
        assertEquals("鸢尾", Hotwords.apply("鸢尾", listOf("鸢尾"), py))
        // 读音不一样：不换
        assertEquals("我喜欢", Hotwords.apply("我喜欢", listOf("鸢尾"), py))
    }

    @Test fun hotwordsFuzzyOnlyForLongWords() {
        // 三字：zhang≈zan、shan≈san、feng≈fen 近音可换
        assertEquals("张三丰", Hotwords.apply("赞山峰", listOf("张三丰"), py))
        // 两字只认同音（为≠尾的字但同音 → 换；近音不换）
        assertEquals("鸢尾", Hotwords.apply("原为", listOf("鸢尾"), py))
        assertEquals("zan", Hotwords.fuzzy("zhang"))
        assertEquals("lin", Hotwords.fuzzy("ning"))
    }

    @Test fun hotwordsLatin() {
        assertEquals("打开 IRIDIS 吧", Hotwords.apply("打开 iridis 吧", listOf("IRIDIS"), py))
        assertEquals("iridisx", Hotwords.apply("iridisx", listOf("IRIDIS"), py)) // 词边界
    }

    @Test fun hotwordsWired() {
        assertTrue(src("voice/SpeechEngines.kt").contains("Hotwords.apply(t, words, IcuPinyin)"))
        assertTrue(src("data/Models.kt").contains("val asrHotwords: String = \"\""))
        assertTrue(src("ui/settings/VoiceAndApiPages.kt").contains("HotwordsDialog("))
    }

    @Test fun galleryLogic() {
        assertEquals(listOf(1L, 2L), InAppPhotos.toggle(listOf(1L), 2L, 3))
        assertEquals(listOf(2L), InAppPhotos.toggle(listOf(1L, 2L), 1L, 3))
        assertEquals(listOf(1L, 2L), InAppPhotos.toggle(listOf(1L, 2L), 3L, 2)) // 满了
        assertArrayEquals(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), InAppPhotos.permissions(32))
        assertEquals(1, InAppPhotos.permissions(33).size)
        assertEquals(2, InAppPhotos.permissions(34).size)
        assertTrue(InAppPhotos.granted(mapOf("a" to false, "b" to true)))
        assertFalse(InAppPhotos.granted(mapOf("a" to false)))
    }

    @Test fun cameraAndGalleryWired() {
        val cs = src("ui/chat/ChatScreen.kt")
        assertTrue(cs.contains("openInAppCamera()") && cs.contains("openInAppGallery()"))
        assertTrue(cs.contains("onTakePhotoSystem = {") && cs.contains("onPickPhotosSystem = { systemPhotos() }"))
        assertTrue(cs.contains("onFallback = { inAppShot = null; f.delete(); launchCamera() }"))
        val m = root("app/src/main/AndroidManifest.xml")
        assertTrue(m.contains("android.permission.CAMERA") && m.contains("READ_MEDIA_IMAGES") && m.contains("android:maxSdkVersion=\"32\""))
        assertTrue(m.contains("android.hardware.camera.any\" android:required=\"false\""))
        assertTrue(root("THIRD_PARTY_NOTICES.md").contains("CameraX 1.4.1"))
    }
}
