package com.iris.localai.v32

import com.iris.localai.data.MnnHub
import com.iris.localai.data.RecStatus
import com.iris.localai.data.RecommendedCatalog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.3.4：审计修复——在线下载不认领推荐卡、暂停中的下载也占着 MnnHub、各处最小修复（源码检查）。 */
class V3030401Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")

    @After fun reset() { RecommendedCatalog.lastStarted = null }

    private val hubItems get() = RecommendedCatalog.ITEMS.filter { it.repoId != null }

    @Test fun onlineDownloadOwnership() {
        val byRepo = hubItems.groupBy { it.repoId }
        val multi = byRepo.values.first { it.size >= 2 }
        val single = byRepo.values.firstOrNull { it.size == 1 }?.single()
        RecommendedCatalog.lastStarted = "online:" + multi[0].repoId
        // 同仓库多张卡：在线下载谁都不认领（交给「其他下载」卡）
        for (i in multi) assertFalse(i.id, RecommendedCatalog.ownsHub(i))
        // 仓库只有一张卡：照常认领
        if (single != null) {
            RecommendedCatalog.lastStarted = "online:" + single.repoId
            assertTrue(RecommendedCatalog.ownsHub(single))
        }
    }

    @Test fun catalogOwnershipUnchanged() {
        val byRepo = hubItems.groupBy { it.repoId }
        val (a, b) = byRepo.values.first { it.size >= 2 }
        val other = hubItems.first { it.repoId != a.repoId }
        RecommendedCatalog.lastStarted = b.id
        assertFalse(RecommendedCatalog.ownsHub(a)); assertTrue(RecommendedCatalog.ownsHub(b))
        assertTrue(RecommendedCatalog.ownsHub(other)) // 别的仓库的卡开始的下载不影响这张
        RecommendedCatalog.lastStarted = null
        assertTrue(RecommendedCatalog.ownsHub(a))
    }

    @Test fun pausedElsewhereBlocks() {
        val paused = MnnHub.State(repoId = "x/other", paused = true, doneBytes = 1, totalBytes = 2)
        assertEquals(RecStatus.Blocked, RecStatus.forHub("y/mine", paused, installed = false, loaded = false))
        assertTrue(RecStatus.forHub("x/other", paused, false, false) is RecStatus.Paused)
        // 已下载的卡仍显示已安装，不因别的暂停而变灰
        assertTrue(RecStatus.forHub("y/mine", paused, installed = true, loaded = false) is RecStatus.Installed)
        assertEquals(RecStatus.Idle, RecStatus.forHub("y/mine", MnnHub.State(), false, false))
    }

    @Test fun sourceFixes() {
        val models = src("ui/models/ModelsScreen.kt")
        assertFalse(models.contains("translateJobs") || models.contains("voiceJobs"))
        assertTrue(models.contains("(engine.value as? EngineState.Loading)?.model?.path == m.path) return@launch"))
        assertTrue(models.contains("\"online:\" + hit.id"))
        val dl = src("ui/models/DownloadModelsScreen.kt")
        assertTrue(dl.contains("GgufRepoSheet(vm, hub.active || hub.paused)"))
        assertTrue(src("ui/settings/StoragePage.kt").contains("if (it is kotlinx.coroutines.CancellationException) throw it"))
        assertTrue(src("ui/character/CharactersPage.kt").contains("enabled = name.isNotBlank() && !saving"))
        val vm = src("ui/settings/SettingsViewModel.kt")
        assertTrue(vm.contains("if (previewJob == null || previewJob === self)"))
        assertFalse(vm.contains("trDownloads") || vm.contains("HashMap<VoicePack, Job>"))
        assertTrue(src("voice/VoiceModelStore.kt").contains("fun start(scope: kotlinx.coroutines.CoroutineScope, p: VoicePack"))
        assertTrue(src("translate/TranslatePacks.kt").contains("fun start(scope: kotlinx.coroutines.CoroutineScope, p: TranslatePack"))
    }
}
