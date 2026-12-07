package com.iris.localai.util.io

/**
 * 3.4.0 导出日志「以文本分享」：ACTION_SEND text/plain，可发到任意 App。
 * 系统传 Intent 有大小上限（约 1 MB），过长时保留开头的设备信息行 + 最近的部分，并注明已截取。纯函数，单测覆盖。
 */
object LogShare {
    /** 分享文本的最大字符数（UTF-16 约 200 KB，远低于 Binder 上限；聊天 App 也能收下）。 */
    const val MAX_CHARS = 100_000

    /**
     * [note] 是截取说明（含 %1$d 时填入保留的字数）。不超长原样返回。
     * 超长：第一行（版本 · 机型）+ 说明 + 最近的部分（从完整的一行开始）。
     */
    fun trim(text: String, note: String, max: Int = MAX_CHARS): String {
        if (text.length <= max) return text
        val head = text.substringBefore('\n')
        val budget = (max - head.length - note.length - 8).coerceAtLeast(max / 2)
        var tail = text.takeLast(budget)
        val nl = tail.indexOf('\n')
        if (nl in 0 until tail.length - 1) tail = tail.substring(nl + 1)
        return head + "\n" + note.replace("%1\$d", tail.length.toString()) + "\n\n" + tail
    }

    fun intent(text: String, subject: String): android.content.Intent {
        val send = android.content.Intent(android.content.Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(android.content.Intent.EXTRA_TEXT, text)
            .putExtra(android.content.Intent.EXTRA_SUBJECT, subject)
        return android.content.Intent.createChooser(send, subject)
    }
}
