package com.iris.localai.ui

import com.iris.localai.ui.settings.AboutLinks
import com.iris.localai.ui.tour.TourId
import com.iris.localai.ui.tour.TourSteps
import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.1.6：关于页「作者与社区」、新手引导「主页布局」一步。 */
class V316Test {
    private val res = "app/src/main/res"
    private val dirs = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")

    @Test fun aboutLinksPointAtTheOfficialRepo() {
        assertEquals("https://github.com/WWRJ3321/IRIDIS", AboutLinks.REPO)
        assertEquals("https://github.com/WWRJ3321/IRIDIS/releases", AboutLinks.RELEASES)
        assertTrue(AboutLinks.CONTRIBUTING.endsWith("/CONTRIBUTING.md"))
        assertEquals("1106294553", AboutLinks.QQ_GROUP)
        assertTrue(File("$res/drawable-nodpi/qq_group_qr.webp").length() > 10_000)
    }

    @Test fun communityStringsExistInEveryLanguage() {
        val keys = listOf("community", "author", "github", "github_sub", "qq", "qq_sub", "qq_copy", "qq_hint",
            "contribute", "contribute_sub", "official", "official_sub", "tour_layout_t", "tour_layout_b")
        for (d in dirs) {
            val x = File("$res/$d/strings.xml").readText()
            for (k in keys) assertTrue("$d/v316_$k", x.contains("name=\"v316_$k\""))
            assertTrue(d, Regex("name=\"v316_qq_sub\">[^<]*%1\\\$s").containsMatchIn(x))
        }
    }

    @Test fun officialNoticeDoesNotPromiseFreeForever() {
        val zh = File("$res/values/strings.xml").readText()
        val line = Regex("name=\"v316_official_sub\">([^<]*)<").find(zh)!!.groupValues[1]
        assertTrue(line.contains("GitHub Releases") && line.contains("QQ"))
        assertTrue(!line.contains("永久"))
    }

    @Test fun tourShowsHomeLayoutRightBeforeReplay() {
        val ids = TourSteps.ALL.map { it.id }
        assertEquals(ids.indexOf(TourId.REPLAY) - 1, ids.indexOf(TourId.LAYOUT))
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun release() {
        val r = UpdateNotes.RELEASES.first()
        assertEquals("3.1.6", r.version)
        assertTrue(r.items.isNotEmpty() && r.items.all { it.res != 0 })
        val cl = File("CHANGELOG.md").readText()
        assertTrue(cl.indexOf("## 3.1.6") in 0 until cl.indexOf("## 3.1.5"))
        assertTrue(!cl.substringBefore("## 3.1.5").contains("未真机测试"))
        val gradle = File("app/build.gradle.kts").readText()
        assertTrue(gradle.contains("versionCode = 320") && gradle.contains("versionName = \"3.1.6\""))
    }
}
