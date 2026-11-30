package com.iris.localai.ui

import com.iris.localai.ui.settings.LicenseIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.14.7: accurate privacy text, complete open-source list, license page, NPU runtime consent, voice license tags. */
class V1147LicenseTest {
    private fun src(p: String) = File("src/main/java/com/iris/localai/$p").let { if (it.exists()) it else File("app/" + it.path) }.readText()

    private val screens = src("ui/settings/SettingsScreens.kt")
    private val openSource = screens.substringAfter("internal val OPEN_SOURCE = listOf(").substringBefore("\n)\n")

    @Test fun aboutPrivacyTextIsAccurate() {
        // 2.6.2 (CHANGELOG "隐私说明精简", b583948): shorter text in R.string.about262_privacy;
        // 2.3.1 (b18f430) moved UI strings to resources, so the resolved text is checked
        val about = com.iris.localai.ui.settings.ABOUT_PRIVACY
        assertTrue(about, about.contains("本机完成"))
        assertTrue(about.contains("智能体"))
        assertTrue(about.contains("下载模型"))
        assertFalse(screens.contains("对话内容不会离开你的手机"))
        assertTrue(screens.substringAfter("fun AboutPage(").contains("AboutHeroCard()")) // 3.0：关于页改为卡片，隐私说明不再列在页面上
    }




    @Test fun npuRuntimeAsksForConsent() {
        // 2.3.1 (b18f430): the texts are string resources; check the resolved values and the wiring
        assertEquals("高通 NPU 运行库许可", com.iris.localai.ui.settings.NPU_LICENSE_TITLE)
        assertTrue(com.iris.localai.ui.settings.NPU_LICENSE_BODY.contains("为高通专有软件，不属于本项目开源部分，将从 Maven Central 下载"))
        assertTrue(screens.contains("confirmText = I18n.s(R.string.settings_ad7951)")) // 同意并下载
        assertTrue(screens.contains("I18n.s(R.string.settings_81d193)")) // 查看条款
        val row = screens.substringAfter("private fun NpuRuntimeRow(").substringBefore("private fun NpuLicenseDialog(")
        assertTrue(row.contains("(I18n.s(R.string.settings_f26ef9) to install)")) // 下载
        assertTrue(row.contains("(I18n.s(R.string.settings_132c5c) to install)")) // 重试
        assertFalse(row.contains("to onInstall)"))
        assertTrue(row.contains("NpuConsent.accepted"))
        val dialog = screens.substringAfter("private fun NpuLicenseDialog(").substringBefore("private fun BenchmarkDialog(")
        assertTrue("uses the app dialog", dialog.contains("IrisDialog("))
    }

}
