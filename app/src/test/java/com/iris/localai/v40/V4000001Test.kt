package com.iris.localai.v40

import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.v4.ChristmasSnow
import com.iris.localai.ui.v4.V4Intro
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** 4.0.0 Beta1（4000001，RJ 12-20）：V4 更新开屏、圣诞雪、文件页去卡片视图。 */
class V4000001Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    @Test fun releaseNotes() {
        val r = UpdateNotes.find("4.0.0 Beta1-full")!!
        assertEquals("4.0.0 Beta1", r.version)
        assertTrue(UpdateNotes.RELEASES.any { it.version == "4.0.0 Beta1" })
        val g = src("app/build.gradle.kts")
        assertTrue(Regex("versionCode = 40000\\d\\d").containsMatchIn(g))
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta\\d+)?\"").containsMatchIn(g))
        LANGS.forEach { l ->
            val s = src("app/src/main/res/$l/strings.xml")
            listOf("v4i_start", "v4i_h1", "v4i_h2", "v4i_h3", "b400_n1", "b400_n2", "b400_n3", "b400_n4").forEach { k -> assertTrue("$l $k", s.contains("name=\"$k\"")) }
        }
    }

    @Test fun introOnlyForUpgradesFrom3() {
        assertTrue(V4Intro.shouldShow("3.7.8-full", "4.0.0 Beta1-full"))
        assertTrue(V4Intro.shouldShow("2.6.0", "4.0.0"))
        assertFalse(V4Intro.shouldShow("", "4.0.0 Beta1-full"))          // 全新安装
        assertFalse(V4Intro.shouldShow("4.0.0 Beta1-full", "4.0.0 Beta2-full"))
        assertFalse(V4Intro.shouldShow("3.7.8", "3.7.9"))
        assertEquals("3.7", V4Intro.shortVersion("3.7.8-full"))
        assertEquals("4.0", V4Intro.shortVersion("4.0.0 Beta1-full"))
        assertEquals("4.0", V4Intro.shortVersion("4"))
    }

    @Test fun fullNumberAndSuffix() {
        // 第5包：大字滚到完整 4.0.0，后面小一号 Beta1
        assertEquals("4.0.0", V4Intro.fullNumber("4.0.0 Beta1-full"))
        assertEquals("3.7.0", V4Intro.fullNumber("3.7"))
        assertEquals("3.7.8", V4Intro.fullNumber("3.7.8-full"))
        assertEquals("Beta1", V4Intro.suffix("4.0.0 Beta1-full"))
        assertEquals("Beta1", V4Intro.suffix("4.0.0 Beta1"))
        assertEquals("", V4Intro.suffix("4.0.0-full"))
        assertEquals(5, V4Intro.rollPlan(V4Intro.fullNumber("3.7.8"), V4Intro.fullNumber("4.0.0 Beta1")).size)
    }

    @Test fun rollPlanCountsForward() {
        val p = V4Intro.rollPlan("3.7", "4.0")
        assertEquals(listOf('3', '4'), p[0])
        assertEquals(listOf('.'), p[1])
        assertEquals(listOf('7', '8', '9', '0'), p[2])
        assertEquals(listOf('5', '6'), V4Intro.rollPlan("12.5", "3.6")[3])
        assertEquals(listOf('3'), V4Intro.rollPlan("12.5", "3.6")[1].takeLast(1)) // 位数不同：补位后照样落到目标
        assertEquals(' ', V4Intro.rollPlan("12.5", "3.6")[0].last())
    }

    @Test fun introWiredBeforeNotes() {
        val m = src("app/src/main/java/com/iris/localai/ui/MainActivity.kt")
        assertTrue(m.contains("V4Intro.shouldShow(settings.notesSeen, BuildConfig.VERSION_NAME)"))
        assertTrue(m.contains("if (notesUp && notesGate && !v4Up)"))
        val v = src("app/src/main/java/com/iris/localai/ui/v4/V4Intro.kt")
        assertTrue(v.contains("BackHandler"))
        assertTrue(v.contains("LocalReduceMotion"))
        assertTrue(v.contains("blur(radiusX = 0.dp"))  // 滚动动态模糊
        assertTrue(m.contains("Modifier.blur(v4Blur)"))  // RJ：主页在后面模糊
    }

    @Test fun christmasSnow() {
        assertTrue(ChristmasSnow.active(LocalDate.of(2026, 12, 24)))
        assertTrue(ChristmasSnow.active(LocalDate.of(2026, 12, 26)))
        assertFalse(ChristmasSnow.active(LocalDate.of(2026, 12, 22)))
        assertTrue(ChristmasSnow.active(LocalDate.of(2026, 12, 23)))
        assertFalse(ChristmasSnow.active(LocalDate.of(2026, 12, 27)))
        assertEquals(0f, ChristmasSnow.alphaAt(0), 0f)
        assertEquals(1f, ChristmasSnow.alphaAt(5_000), 0f)
        assertEquals(0f, ChristmasSnow.alphaAt(ChristmasSnow.DURATION_MS), 0f)
        assertTrue(ChristmasSnow.alphaAt(ChristmasSnow.DURATION_MS - 1_000) in 0.2f..0.5f)
        assertEquals(ChristmasSnow.FLAKES, ChristmasSnow.flakes().size)
        assertTrue(src("app/src/main/java/com/iris/localai/ui/MainActivity.kt").contains("ChristmasSnow.active(java.time.LocalDate.now())"))
    }

    @Test fun introSlowEnough() {
        // RJ 12-20「开屏没看清」：滚动够慢、点空白不关
        assertTrue(com.iris.localai.ui.v4.V4Intro.ROLL_MS >= 1600)
        assertTrue(com.iris.localai.ui.v4.V4Intro.START_DELAY_MS >= 400L)
        val v = src("app/src/main/java/com/iris/localai/ui/v4/V4Intro.kt")
        assertTrue(v.contains("indication = null) { }") && v.contains("enabled = text.value > 0.9f"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/settings/SettingsScreens.kt").contains("R.string.v4i_replay"))
        // 第3包：「重看 V4 开屏」不能在 tourTarget(REPLAY) 的 Box 里（会叠在一起）
        val st = src("app/src/main/java/com/iris/localai/ui/settings/SettingsScreens.kt")
        val box = st.substring(st.indexOf("tourTarget(TourId.REPLAY)")).substringBefore("\n                }")
        assertFalse(box.contains("v4i_replay"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/MainActivity.kt").contains("rememberSaveable(settings.notesSeen)"))
    }

    @Test fun introLayout4() {
        // 第4包：品牌字标（关于页同款）、4.0 右边蓝字完整版本号、三条带图标短句、更新记录精简
        val v = src("app/src/main/java/com/iris/localai/ui/v4/V4Intro.kt")
        assertTrue(v.contains("R.drawable.iridis_wordmark_ink") && v.contains("R.drawable.iridis_wordmark_accent"))
        assertTrue(v.contains("R.string.v4i_h1") && !v.contains("v4i_sub")) // 4.0.0 Beta4：v4i_h3（文件页）给小游戏让位
        val zh = src("app/src/main/res/values/strings.xml")
        listOf("b400_n1", "b400_n2", "b400_n3").forEach { k -> assertTrue(k, Regex("name=\"$k\">([^<]*)<").find(zh)!!.groupValues[1].length <= 24) }
    }

    @Test fun introCardPlainWhite() {
        // RJ 12-20：卡片纯白、无彩色光晕；滚动数字上下边缘渐隐；键盘慢半拍诊断日志
        val v = src("app/src/main/java/com/iris/localai/ui/v4/V4Intro.kt")
        assertFalse(v.contains("radialGradient"))
        assertTrue(v.contains("else Color.White\n") && v.contains("BlendMode.DstIn"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/chat/Composer.kt").contains("\"IrisIme\""))
        // 第8包：Beta1 按基线和 4.0.0 齐平；开始使用按钮先裁圆再 clickable
        assertTrue(v.contains("alignByBaseline()") && v.contains("alignBy { bigBaseline }"))
        assertTrue(v.indexOf(".clip(RoundedCornerShape(25.dp))") in 0 until v.indexOf(".clickable(enabled = text.value > 0.9f)"))
    }

    @Test fun componentsSlimApk() {
        // 第7包（RJ 12-20）：LiteRT-LM、语音、骁龙 NPU 改为组件下载；ML Kit 砍掉；dex 压缩
        val C = com.iris.localai.components.Components
        assertTrue(C.BRANCH.startsWith("components-4.0"))   // Beta2 起 components-4.0.1
        assertEquals(C.BASE + "litert/liblitertlm_jni.so.gz", C.LITERT.url(C.LITERT_FILE))
        assertEquals(setOf("libiris_lhtp.so", "libiris-hexagon.so", "libiris-htp-v79.so"), C.npuSpec(79)!!.files.map { it.name }.toSet())
        assertNull(C.npuSpec(69)); assertNull(C.npuSpec(null))
        assertTrue(C.NPU_FILES.all { it.sha.length == 64 && it.gzSha.length == 64 && it.gzSize < it.size })
        assertEquals("9.7 MB", com.iris.localai.ui.settings.ComponentsText.mb(9_686_086L))   // 只测换算
        val g = src("app/build.gradle.kts")
        assertTrue(g.contains("\"**/liblitertlm_jni.so\"") && g.contains("ignoreAssetsPatterns += \"<dir>htp\"") && g.contains("dex { useLegacyPackaging = true }"))
        assertFalse(g.contains("com.google.mlkit"))
        assertTrue(g.contains("implementation(files(sherpaNoJni))"))
        assertTrue(java.io.File(root, "app/src/main/jniLibs/arm64-v8a/libsherpa-onnx-jni.so").length() in 1L..65_536L)
        assertTrue(src("app/src/full/java/com/iris/localai/engine/litert/LiteRtEngine.kt").contains("Components.ensureLiteRt(context)"))
        assertTrue(src("app/src/main/java/com/iris/localai/voice/SpeechEngines.kt").split("voiceComponent(").size >= 5)
        assertTrue(src("app/src/main/java/com/iris/localai/engine/llama/LlamaHtp.kt").contains("Components.MISSING_NPU"))
        assertTrue(src("app/src/main/java/com/iris/localai/ui/settings/SettingsScreens.kt").contains("SettingsPage.COMPONENTS"))
        assertTrue(src("app/src/main/res/values/strings.xml").contains("name=\"b400_n5\""))
    }

    @Test fun mnnUpgraded() {
        assertEquals("3.6.2", com.iris.localai.engine.MnnCompat.BUNDLED)
        assertEquals("b0239771b07b317a258fbc384683bbd540741406", src("scripts/mnn-revision").trim())
        assertTrue(src("scripts/build-mnn-android.sh").contains("cat scripts/mnn-revision"))
        assertTrue(src("app/src/main/cpp/CMakeLists.txt").contains("scripts/mnn-revision"))
        assertTrue(src("scripts/mnn-port-patch.py").contains("OPTIONAL"))
    }

    @Test fun cardViewGone() {
        assertFalse(File(root, "app/src/main/java/com/iris/localai/ui/files/CardStackFileView.kt").exists())
        assertFalse(File(root, "app/src/main/java/com/iris/localai/files/ArchiveMath.kt").exists())
        assertFalse(src("app/src/main/assets/licenses/index.json").contains("RhineLab"))
        assertFalse(src("app/src/main/java/com/iris/localai/ui/settings/SettingsScreens.kt").contains("RhineLab"))
        assertFalse(src("app/src/main/java/com/iris/localai/ui/files/FilesScreen.kt").contains("CardStackFileView"))
    }
}
