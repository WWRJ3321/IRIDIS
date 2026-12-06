package androidx.core.util

import java.io.File
import java.io.FileOutputStream

/** 单测用：runtests 的 classpath 没有 androidx.core，这里给一个最小可用的 AtomicFile。 */
class AtomicFile(private val base: File) {
    private val tmp = File(base.path + ".new")
    fun startWrite(): FileOutputStream { base.parentFile?.mkdirs(); return FileOutputStream(tmp) }
    fun finishWrite(out: FileOutputStream) { out.flush(); out.close(); if (!tmp.renameTo(base)) { base.delete(); tmp.renameTo(base) } }
    fun failWrite(out: FileOutputStream) { runCatching { out.close() }; tmp.delete() }
    fun readFully(): ByteArray { if (tmp.exists() && !base.exists()) tmp.renameTo(base); return base.readBytes() }
    fun delete() { base.delete(); tmp.delete() }
    val baseFile: File get() = base
}
