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
        // 3.5.4 第 2 包：附件改成输入框背后的抽屉，顺序仍是 拍照 · 相册 · 文件
        val c = src("ui/chat/ComposerAttachTray.kt")
        val cam = c.indexOf("TrayItem(ComposerText.TAKE_PHOTO, IrisIcons.Camera")
        val img = c.indexOf("TrayItem(ComposerText.ATTACH_PHOTOS, IrisIcons.Image")
        val file = c.indexOf("TrayItem(ComposerText.ATTACH_FILES, IrisIcons.Folder")
        assertTrue(cam in 0 until img && img < file)
        assertFalse(c.contains("AttachTile"))
        assertFalse(c.contains("onTranslateDraft(target)"))
    }

    @Test fun aboutSectionOrderAndFooterRemoved() {
        val s = src("ui/settings/SettingsScreens.kt")
        val a = s.indexOf("NavItem(I18n.s(R.string.settings_699379)")
        val t = s.indexOf("NavItem(I18n.s(R.string.tour253_replay)")
        val d = s.indexOf("NavItem(I18n.s(R.string.v339_diag)")
        assertTrue(d in 0 until t && t < a)
        // 3.7.3：更新历史搬进「关于 IRIDIS」页
        assertTrue(s.indexOf("SettingsRow(I18n.s(R.string.v255_notes_history)") > s.indexOf("fun AboutPage("))
        assertFalse(s.contains("VersionFooter(SettingsText.versionLine"))
    }

    @Test fun openSourceListFoldedByDefault() {
        val s = src("ui/settings/SettingsScreens.kt")
        assertTrue(s.contains("var ossOpen by rememberSaveable { mutableStateOf(false) }"))
        assertTrue(s.contains("AnimatedVisibility(ossOpen)"))
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es"))
            assertTrue(dir, root("app/src/main/res/$dir/strings.xml").contains("name=\"v345_oss_count\""))
    }

    // I-018：测速结果框等恢复完再弹；应用等测速 job 结束再写入。
    @Test fun speedTuneDoneAfterRestore() {
        val s = src("ui/models/SpeedTune.kt")
        val restore = s.indexOf("SpeedTuneMath.restoreStep(")
        val done = s.indexOf("_state.value = result")
        assertTrue(restore in 0 until done)
        assertFalse(s.contains("_state.value = State.Done(model.id"))
        val apply = s.substring(s.indexOf("fun apply(container"))
        assertTrue(apply.indexOf("pending?.join()") in 0 until apply.indexOf("modelConfigs.update"))
    }

    // I-019：一键清理先确认；保护在用缓存；模型目录不完整时不判孤儿缓存。
    @Test fun cleanAllConfirmsAndKeepsLiveCaches() {
        val p = src("ui/settings/StoragePage.kt")
        assertTrue(p.contains("onClick = { pending = StoragePending.CleanAll }"))
        assertFalse(p.contains("onClick = { storage.cleanAll() }"))
        for (d in listOf("kvprefix", "les", "imagegen-out", "api-images", "camera", "gui"))
            assertTrue(d, com.iris.localai.util.io.StorageUsage.CACHE_KEEP.contains(d))
        val u = com.iris.localai.util.io.StorageUsage
        assertTrue(u.orphanScanSafe(loading = false, requestedShared = false, allFilesAccess = false))
        assertTrue(u.orphanScanSafe(loading = false, requestedShared = true, allFilesAccess = true))
        assertFalse(u.orphanScanSafe(loading = false, requestedShared = true, allFilesAccess = false))
        assertFalse(u.orphanScanSafe(loading = true, requestedShared = false, allFilesAccess = true))
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")) {
            val x = root("app/src/main/res/$dir/strings.xml")
            assertTrue(dir, x.contains("name=\"v345_clean_all_confirm\"") && x.contains("name=\"v345_tune_restoring\""))
        }
    }

    // I-021：「直接使用」路径备份到 下载/IRIDIS，重装后读回；已有记录不覆盖。
    @Test fun linkedModelsRestoredAfterReinstall() {
        val L = com.iris.localai.data.ModelLinks
        assertTrue(L.restore(null, "/storage/emulated/0/Download/a.gguf\n/x/b.gguf") == "/storage/emulated/0/Download/a.gguf\n/x/b.gguf")
        assertTrue(L.restore("", "/x/b.gguf") == "")
        assertTrue(L.restore("/x/c.gguf", "/x/b.gguf") == "/x/c.gguf")
        assertTrue(L.restore(null, null) == null)
        val r = src("data/ModelRepository.kt")
        assertTrue(r.contains("ModelLinks.BACKUP_NAME") && r.contains("ModelLinks.restore(null,"))
    }

    @Test fun edge0ContextNeverBelowPrefillChunk() {
        val E = com.iris.localai.engine.edge0.Edge0Support
        org.junit.Assert.assertEquals(4096, E.loadContext(2048))
        org.junit.Assert.assertEquals(4096, E.loadContext(1))
        org.junit.Assert.assertEquals(8192, E.loadContext(8192))
        org.junit.Assert.assertEquals(0, E.loadContext(0))
        assertTrue(src("engine/edge0/Edge0Engine.kt").contains("Edge0Support.loadContext(config.contextLength)"))
    }

    @Test fun memoryCheckCountsWeightsOnceAndSkipsEdge0() {
        val P = com.iris.localai.engine.load.MemoryPreflight
        val gb = 1024L * 1024 * 1024
        val qwen = 678L * gb / 100   // Qwen3.5 9B MNN 6.78 GB
        org.junit.Assert.assertEquals(P.need(qwen, 8192, true), P.need(qwen, 8192, false))
        assertTrue(P.need(qwen, 8192, true) < 10 * gb)
        val em = src("engine/EngineManager.kt")
        assertTrue(em.contains("if (model.format == ModelFormat.EDGE0) return MemoryPreflight.Verdict(MemoryPreflight.Level.OK"))
        assertTrue(em.contains("EngineCtx.warnOnLoad(v.level == MemoryPreflight.Level.SHORT, settings.current.warnPopups, memConfirmed)")) // 3.4.5 C-06 起经 EngineCtx
    }
}
