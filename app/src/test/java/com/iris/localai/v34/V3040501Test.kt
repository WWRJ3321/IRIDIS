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
}
