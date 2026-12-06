package com.iris.localai.v32

import com.iris.localai.server.acceptBackoffMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** vc345：启动迁移按顺序跑；GPU 日志走 UTF-8 转码；本地服务 accept 失败逐步放慢。 */
class V345HardenTest {
    private fun src(p: String): String {
        val f = listOf(File(p), File("app/$p"), File("../app/$p")).first { it.exists() }
        return f.readText()
    }

    @Test fun acceptBackoffGrows() {
        assertEquals(100L, acceptBackoffMs(1))
        assertEquals(200L, acceptBackoffMs(2))
        assertEquals(3_200L, acceptBackoffMs(6))
        assertEquals(5_000L, acceptBackoffMs(7))
        assertEquals(5_000L, acceptBackoffMs(1000))
        assertEquals(100L, acceptBackoffMs(0))
    }

    @Test fun migrationsShareOneCoroutine() {
        val s = src("src/main/java/com/iris/localai/IrisApp.kt")
        val a = s.indexOf("migrateIfNeeded()")
        val b = s.indexOf("migrateLegacyFolder()")
        val c = s.indexOf("migrateLayout()")
        assertTrue(a in 0 until b && b < c)
        assertFalse(s.substring(a, c).contains("scope.launch"))
    }

    @Test fun gpuLogUsesUtf8() {
        val s = src("src/main/cpp/jni_bridge.cpp")
        val i = s.indexOf("nativeGpuLastLog")
        assertTrue(i > 0)
        val body = s.substring(i, s.indexOf('}', i))
        assertTrue(body.contains("utf8_to_jstring"))
        assertFalse(body.contains("NewStringUTF"))
    }
}
