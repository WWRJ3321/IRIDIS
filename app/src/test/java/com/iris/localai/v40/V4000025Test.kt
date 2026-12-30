package com.iris.localai.v40

import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 4.0.0 Beta4 第 7 包（4000025）：全 App 换成 RJ 选定的 v3「A 圆润线条」图标。
 * IrisIcons 线宽 2、116 个、路径都能被解析；app/src/main 不再用 Material Icons；小组件 / 悬浮窗 8 个 drawable 线宽 2。
 * （单测环境没有 Compose，所以「可构建」用一个按 Compose PathParser 语法写的严格解析器逐条校验路径字符串。）
 */
class V4000025Test {
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, p).readText()
    private fun ui(p: String) = src("app/src/main/java/com/iris/localai/$p")
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")
    private fun value(l: String, key: String): String? =
        Regex("<string name=\"$key\">(.*?)</string>").find(src("app/src/main/res/$l/strings.xml"))?.groupValues?.get(1)

    private val icons by lazy { ui("ui/icons/IrisIcons.kt") }
    /** name → 路径字符串列表（按声明顺序）。 */
    private val decls: List<Pair<String, List<String>>> by lazy {
        Regex("val (\\w+): ImageVector by lazy \\{ icon\\(\"(\\w+)\", (.*?)\\) \\}\\n").findAll(icons).map { m ->
            assertEquals("变量名与 icon 名一致", m.groupValues[1], m.groupValues[2])
            m.groupValues[1] to Regex("\"([^\"]*)\"").findAll(m.groupValues[3]).map { it.groupValues[1] }.toList()
        }.toList()
    }

    @Test fun release() {
        assertTrue(UpdateNotes.RELEASES.any { it.version == "4.0.0 Beta4" }) // Beta5 起不再是首位
        assertTrue(Regex("versionCode = (\\d+)").find(src("app/build.gradle.kts"))!!.groupValues[1].toInt() >= 4000025)
        assertTrue(Regex("versionName = \"4\\.0\\.0( Beta[4-9])?\"").containsMatchIn(src("app/build.gradle.kts")))
        LANGS.forEach { l -> assertFalse(l, value(l, "b409_n1").isNullOrBlank()) }
        assertEquals("全新圆润图标", value("values", "b409_n1"))
        assertEquals("全新圆润图标", UpdateNotes.RELEASES.first { it.version == "4.0.0 Beta4" }.items.first().text)
    }

    // ---- 1 IrisIcons：A 方案全集、线宽 2、无 B 浅色块
    @Test fun irisIconsStrokeAndSet() {
        assertTrue(icons.contains("const val STROKE_WIDTH = 2f"))
        assertTrue(icons.contains("strokeLineWidth = STROKE_WIDTH"))
        assertFalse(icons.contains("1.75f"))
        assertTrue(icons.contains("strokeLineCap = StrokeCap.Round") && icons.contains("strokeLineJoin = StrokeJoin.Round"))
        assertFalse("A 不用 S: 浅色块", icons.contains("\"S:") || icons.contains("fillAlpha"))
        assertTrue(decls.size >= 116) // Beta5 加了 Gear、Game
        val names = decls.map { it.first }
        assertEquals(names.size, names.toSet().size)
        // NAMES 列表与声明一致
        val listed = Regex("\"(\\w+)\",\\n").findAll(icons.substringAfter("val NAMES: List<String> = listOf(")).map { it.groupValues[1] }.toList()
        assertEquals(names, listed)
        // 相机、视频、闪光灯三档、播放、新增
        for (n in listOf("Close", "FlashOn", "FlashOff", "FlashAuto", "CameraFlip", "Gallery", "Reload", "Check", "Camera", "Video", "Play", "PlayCircle",
            "FileText", "File", "StopCircle", "Speaker", "Think", "ThinkLow", "ThinkMid", "ThinkHigh", "ArrowLeft", "Undo", "Help")) assertTrue(n, n in names)
        // 旧名已统一改调用处，不再保留
        for (gone in listOf("Retry", "StopSpeak", "Sound", "Reason", "Minus")) assertFalse(gone, gone in names)
    }

    @Test fun everyPathParses() {
        var n = 0
        for ((name, paths) in decls) {
            assertTrue(name, paths.isNotEmpty())
            for (p in paths) { V4000025PathCheck.check(name, p.removePrefix("F:")); n++ }
        }
        assertTrue(n >= 116)
    }

    @Test fun parserRejectsBadPaths() {
        for (bad in listOf("M1 2L3", "M1 2 X3 4", "M1 1a2 2 0 01 3 3", "M1 1a2 2 0 2 0 3 3", "1 2")) {
            assertTrue(bad, runCatching { V4000025PathCheck.check("t", bad) }.isFailure)
        }
        V4000025PathCheck.check("t", "M 12,6.1 a 5.25,5.25 0 0,0 -3.1,9.5 c 0.6,0.45 0.95,1.1 0.95,1.85 l 0,0.4z M10 20.35h4")
    }

    @Test fun thinkBulbAndDots() {
        val m = decls.toMap()
        val dots = { n: String -> m.getValue(n).count { it.startsWith("F:") } }
        assertEquals(0, dots("Think")); assertEquals(1, dots("ThinkLow")); assertEquals(3, dots("ThinkMid")); assertEquals(5, dots("ThinkHigh"))
        // 四档同一颗灯泡
        val bulb = m.getValue("Think").first()
        for (n in listOf("ThinkLow", "ThinkMid", "ThinkHigh")) assertEquals(n, bulb, m.getValue(n).first())
        assertTrue(icons.contains("fun think(on: Boolean, level: Int): ImageVector = if (!on) Think else when (level) { 1 -> ThinkLow; 3 -> ThinkHigh; else -> ThinkMid }"))
    }

    @Test fun directionalIconsMirror() {
        assertTrue(icons.contains("autoMirror = mirror,"))
        for (n in listOf("ArrowLeft", "ChevronLeft", "ChevronRight", "Undo", "Help")) {
            val line = icons.lines().first { it.contains("val $n: ImageVector") }
            assertTrue(n, line.endsWith(", mirror = true) }"))
        }
        for (n in listOf("Close", "Send", "Reload", "Share")) assertFalse(n, icons.lines().first { it.contains("val $n: ImageVector") }.contains("mirror = true"))
    }

    // ---- 2 不再用 Material Icons
    @Test fun noMaterialIconsInMain() {
        val bad = Regex("(?<![A-Za-z])Icons\\.(Outlined|Rounded|Filled|Default|Sharp|TwoTone|AutoMirrored)\\.")
        val offenders = File(root, "app/src/main").walkTopDown().filter { it.isFile && it.extension == "kt" }.filter { f ->
            val t = f.readText(); t.contains("androidx.compose.material.icons") || bad.containsMatchIn(t)
        }.map { it.name }.toList()
        assertEquals(emptyList<String>(), offenders)
        assertFalse(src("app/build.gradle.kts").contains("compose.material.icons"))
        assertFalse(src("gradle/libs.versions.toml").contains("material-icons-extended"))
        // 改名的调用处已统一
        val all = File(root, "app/src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertFalse(Regex("IrisIcons\\.(Retry|StopSpeak|Sound|Reason|Minus)\\b").containsMatchIn(all))
    }

    @Test fun cameraAndVideoUseIrisIcons() {
        val cam = ui("ui/chat/InAppCamera.kt")
        for (s in listOf("FlatGlyph(IrisIcons.Close", "IrisIcons.FlashAuto to", "IrisIcons.FlashOn to", "else -> IrisIcons.FlashOff to",
            "RoundGlyph(IrisIcons.CameraFlip", "PillButton(IrisIcons.Reload", "PillButton(IrisIcons.Check", "RoundGlyph(IrisIcons.Gallery")) assertTrue(s, cam.contains(s))
        val att = ui("ui/chat/AttachmentViews.kt")
        assertTrue(att.contains("IrisIcons.Video"))
    }

    // ---- 3 小组件 / 悬浮窗 drawable
    @Test fun widgetDrawablesStroke2() {
        val files = listOf("w30_ic_chat", "w30_ic_image", "w30_ic_mic", "w30_ic_tool", "w31_ic_open", "w31_ic_screen", "w31_ic_spark", "w31_ic_translate")
        for (f in files) {
            val x = src("app/src/main/res/drawable/$f.xml")
            val stroked = Regex("<path [^>]*strokeColor[^>]*/>").findAll(x).map { it.value }.toList()
            assertTrue(f, stroked.isNotEmpty())
            for (p in stroked) {
                assertTrue(f, p.contains("android:strokeWidth=\"2\""))
                assertTrue(f, p.contains("android:strokeLineCap=\"round\"") && p.contains("android:strokeLineJoin=\"round\""))
            }
            assertEquals(f, stroked.size, Regex("strokeWidth=").findAll(x).count())
            assertFalse(f, x.contains("Material Icons"))
            Regex("pathData=\"([^\"]*)\"").findAll(x).forEach { V4000025PathCheck.check(f, it.groupValues[1]) }
            assertTrue(f, x.contains(if (f.startsWith("w30")) "#FF5660F0" else "#FFFFFFFF"))
        }
    }

    // ---- 4 不动的
    @Test fun brandUntouched() {
        for (f in listOf("ic_stat_iris.xml")) assertTrue(f, File(root, "app/src/main/res/drawable/$f").exists())
        assertTrue(File(root, "app/src/main/res/mipmap-anydpi-v26").isDirectory || File(root, "app/src/main/res/mipmap-anydpi").isDirectory)
    }
}

/** 按 Compose PathParser 的语法严格校验一条 SVG 路径：命令、参数个数、弧的两个标志必须是单独的 0/1。 */
internal object V4000025PathCheck {
    private val NUM = Regex("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")
    private val ARGS = mapOf('M' to 2, 'L' to 2, 'H' to 1, 'V' to 1, 'C' to 6, 'S' to 4, 'Q' to 4, 'T' to 2, 'A' to 7, 'Z' to 0)
    fun check(name: String, p: String) {
        val s = p.trim()
        require(s.isNotEmpty() && (s[0] == 'M' || s[0] == 'm')) { "$name: 必须以 M 开头: $p" }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            val n = ARGS[c.uppercaseChar()] ?: error("$name: 非法命令 '$c' in $p")
            var j = i + 1
            while (j < s.length && ARGS[s[j].uppercaseChar()] == null) j++
            val arg = s.substring(i + 1, j)
            require(NUM.replace(arg, " ").replace(',', ' ').isBlank()) { "$name: 多余字符 $c$arg" }
            val nums = NUM.findAll(arg).map { it.value }.toList()
            if (n == 0) require(nums.isEmpty()) { "$name: Z 带参数" }
            else {
                require(nums.isNotEmpty() && nums.size % n == 0) { "$name: $c 参数个数 ${nums.size}" }
                nums.forEach { require(it.toFloat().isFinite()) }
                if (n == 7) nums.chunked(7).forEach { a -> require(a[3] in setOf("0", "1") && a[4] in setOf("0", "1")) { "$name: 弧标志 $a" } }
            }
            i = j
        }
    }
}
