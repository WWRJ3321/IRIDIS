package com.iris.localai.engine

/** 3.3.1：重载时卸载 → 加载之间等内存回收（纯函数，单测）。 */
object ReloadSettle {
    const val STEP_MS = 250L
    const val MAX_POLLS = 12
    /** 两次读数之间可用内存涨幅小于这个值，就算回收完了。 */
    const val STABLE_BYTES = 64L * 1024 * 1024

    fun settled(prev: Long, cur: Long): Boolean = prev >= 0 && cur - prev < STABLE_BYTES
}
