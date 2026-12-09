package com.iris.localai.v34

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.4.5（3040501）：「+」附件菜单改为竖排小菜单（拍照 / 照片 / 文件），去掉翻译草稿入口。 */
class V3040501Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @Test fun attachMenuIsVerticalListWithoutTranslate() {
        val c = src("ui/chat/Composer.kt")
        val cam = c.indexOf("IrisMenuItem(ComposerText.TAKE_PHOTO, IrisIcons.Camera)")
        val img = c.indexOf("IrisMenuItem(ComposerText.ATTACH_PHOTOS, IrisIcons.Image)")
        val file = c.indexOf("IrisMenuItem(ComposerText.ATTACH_FILES, IrisIcons.Folder)")
        assertTrue(cam in 0 until img && img < file)
        assertFalse(c.contains("AttachTile"))
        assertFalse(c.contains("onTranslateDraft(target)"))
    }

    @Test fun aboutSectionOrderAndFooterRemoved() {
        val s = src("ui/settings/SettingsScreens.kt")
        val a = s.indexOf("NavItem(I18n.s(R.string.settings_699379)")
        val h = s.indexOf("NavItem(I18n.s(R.string.v255_notes_history)")
        val t = s.indexOf("NavItem(I18n.s(R.string.tour253_replay)")
        val d = s.indexOf("NavItem(I18n.s(R.string.v339_diag)")
        assertTrue(d in 0 until t && t < h && h < a)
        assertFalse(s.contains("VersionFooter(SettingsText.versionLine"))
    }

    @Test fun openSourceListFoldedByDefault() {
        val s = src("ui/settings/SettingsScreens.kt")
        assertTrue(s.contains("var ossOpen by rememberSaveable { mutableStateOf(false) }"))
        assertTrue(s.contains("AnimatedVisibility(ossOpen)"))
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi"))
            assertTrue(dir, root("app/src/main/res/$dir/strings.xml").contains("name=\"v345_oss_count\""))
    }
}
