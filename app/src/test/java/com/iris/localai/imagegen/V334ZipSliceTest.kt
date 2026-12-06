package com.iris.localai.imagegen

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 3.3.4：ZipSlice 改为用完 end() Inflater 后，deflate 条目照常解出且校验 CRC。 */
class V334ZipSliceTest {
    @Test fun deflatedEntryExtracts() = runBlocking<Unit> {
        val dir = kotlin.io.path.createTempDirectory("v334zip").toFile()
        val data = ByteArray(300_000) { (it % 97).toByte() }
        val zip = File(dir, "a.zip")
        ZipOutputStream(zip.outputStream()).use { z -> z.putNextEntry(ZipEntry("x.bin")); z.write(data); z.closeEntry() }
        val crc = CRC32().apply { update(data) }.value
        val out = File(dir, "x.bin")
        ZipSlice.extract(zip, out, data.size.toLong(), crc)
        assertArrayEquals(data, out.readBytes())
        dir.deleteRecursively()
    }
}
