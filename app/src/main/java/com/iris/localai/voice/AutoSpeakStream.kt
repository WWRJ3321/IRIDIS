package com.iris.localai.voice

import com.iris.localai.util.streaming.SentenceSplitter

/**
 * 3.6.6：普通聊天自动朗读的流式分句闸门 — answer deltas in, speakable sentences out.
 * Pure and unit-tested.
 *
 * While disabled, deltas are dropped without reaching the splitter, so turning
 * auto-read on mid-reply only speaks what is generated afterwards. Turning it
 * off discards the buffered fragment instead of speaking it later. [finish] is
 * the normal end of a reply (the tail fragment is spoken once); [discard] is a
 * cancelled/failed reply (complete sentences already released stay released,
 * the tail fragment goes away).
 *
 * [push] is called from the generation coroutine, [setEnabled] from the UI
 * thread; the splitter is not thread-safe, so every entry point is synchronized.
 */
class AutoSpeakStream(enabledInitially: Boolean = true) {
    private val splitter = SentenceSplitter()
    private var enabled = enabledInitially
    private var done = false

    @Synchronized
    fun isEnabled(): Boolean = enabled && !done

    /** Feed one answer delta; returns the sentences completed by it. */
    @Synchronized
    fun push(delta: String): List<String> {
        if (!enabled || done || delta.isEmpty()) return emptyList()
        return splitter.push(delta)
    }

    /** Mid-reply switch. Turning off also throws away the buffered fragment. */
    @Synchronized
    fun setEnabled(on: Boolean) {
        if (done || enabled == on) return
        enabled = on
        if (!on) splitter.flush()
    }

    /** Normal end of the reply: release the tail fragment exactly once. */
    @Synchronized
    fun finish(): List<String> {
        if (done) return emptyList()
        done = true
        val tail = splitter.flush()
        return if (enabled) tail else emptyList()
    }

    /** Cancelled/failed reply: drop the tail fragment, release nothing more. */
    @Synchronized
    fun discard() {
        if (done) return
        done = true
        splitter.flush()
    }
}
