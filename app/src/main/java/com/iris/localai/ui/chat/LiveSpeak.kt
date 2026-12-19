package com.iris.localai.ui.chat

import com.iris.localai.util.streaming.SentenceSplitter
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel

/**
 * 3.7.5（GitHub #29）：边生成边朗读。生成线程把回答增量 [push] 进来，整句一出来就交给朗读协程
 * （[sentences]）；生成正常结束 [finish] 把剩下的半句也读掉，被停止 / 出错则 [cancel]。
 * 只是分句 + 排队，不碰引擎和播放器，方便单测。
 */
class LiveSpeak(private val splitter: SentenceSplitter = SentenceSplitter()) {
    private val ch = Channel<String>(Channel.UNLIMITED)
    val sentences: ReceiveChannel<String> get() = ch
    @Volatile var closed = false
        private set

    @Synchronized fun push(delta: String) {
        if (closed || delta.isEmpty()) return
        splitter.push(delta).forEach { ch.trySend(it) }
    }

    /** 生成正常结束：读完剩下的部分。 */
    @Synchronized fun finish() {
        if (closed) return
        splitter.flush().forEach { ch.trySend(it) }
        closed = true
        ch.close(null) // 显式传 null：不走 close$default（单测类路径的协程库较旧）
    }

    /** 停止 / 出错：不再接新句子（已经排队的由调用方决定要不要停）。 */
    @Synchronized fun cancel() {
        if (closed) return
        closed = true
        ch.close(null) // 显式传 null：不走 close$default（单测类路径的协程库较旧）
    }
}
