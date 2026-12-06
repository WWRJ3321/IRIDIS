package com.iris.localai.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** 3.3.4：memory.json 解码失败时原文件改名保留，不被下次保存覆盖。 */
class V334MemoryStoreTest {
    @Test fun corruptFileIsKeptAsBad() {
        val dir = Files.createTempDirectory("v334mem").toFile()
        java.io.File(dir, MemoryStore.FILE).writeText("{not json")
        assertTrue(MemoryStore(dir).items().isEmpty())
        assertFalse(java.io.File(dir, MemoryStore.FILE).exists())
        val bad = dir.listFiles().orEmpty().single { it.name.startsWith("${MemoryStore.FILE}.bad-") }
        assertEquals("{not json", bad.readText())
        dir.deleteRecursively()
    }
}
