package com.iris.localai.ui

import com.iris.localai.ui.settings.SettingsText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.14.5: product renamed IRIDIS; D9 wordmark on the About page and the system splash. */
class V1145BrandTest {
    private fun res(p: String) = listOf(File("src/main/res/$p"), File("app/src/main/res/$p")).first { it.exists() }.readText()

    @Test fun appNameIsIridis() = assertTrue(res("values/strings.xml").contains("<string name=\"app_name\" translatable=\"false\">IRIDIS</string>")) // 2.3.1 (b18f430) marked untranslatable

    @Test fun versionLineUsesNewName() = assertEquals("IRIDIS 1.14.5-full", SettingsText.versionLine("1.14.5-full"))

    @Test fun splashIsPlainWhiteInBothThemes() { // 3.5.0：系统开屏只给白底，不带字标
        for (d in listOf("values", "values-night")) {
            assertFalse(res("$d/themes.xml").contains("iridis_splash_branding"))
            assertTrue(res("$d/themes.xml").contains("@color/splash_background"))
        }
        assertTrue(res("values/themes.xml").contains("<color name=\"splash_background\">#FFFFFFFF</color>"))
    }
}
