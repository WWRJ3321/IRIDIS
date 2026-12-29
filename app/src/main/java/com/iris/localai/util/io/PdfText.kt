package com.iris.localai.util.io

import android.content.Context

/**
 * 3.1：PDF 文字层 → 纯文本（PdfBox-Android，Apache-2.0）。扫描件没有文字层，读出来是空的 → null。
 * 加密、损坏的文件也返回 null。只在后台线程调用。
 */
object PdfText {
    const val MAX_FILE_BYTES = 32_000_000L
    const val MAX_PAGES = 500
    const val MAX_CHARS = 3_000_000
    @Volatile private var ready = false

    fun init(context: Context) {
        if (ready) return
        runCatching { com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context.applicationContext); ready = true }
    }

    fun toText(context: Context, bytes: ByteArray): String? = read(context, bytes).text

    /** 4.0.0 Beta7 第9包（A12）：同 [toText]，并标出是否超过 [MAX_PAGES] 页或 [MAX_CHARS] 字只读了前一部分。 */
    fun read(context: Context, bytes: ByteArray): com.iris.localai.knowledge.KbFormats.Extracted = runCatching {
        val none = com.iris.localai.knowledge.KbFormats.Extracted(null)
        init(context)
        if (!ready) return none
        com.tom_roush.pdfbox.pdmodel.PDDocument.load(bytes).use { doc ->
            if (doc.isEncrypted) return none
            val s = com.tom_roush.pdfbox.text.PDFTextStripper().apply {
                sortByPosition = true
                startPage = 1
                endPage = minOf(doc.numberOfPages, MAX_PAGES)
            }.getText(doc)
            val all = com.iris.localai.knowledge.DocText.tidy(s)
            val text = com.iris.localai.knowledge.KbChunker.prefix(all, MAX_CHARS).takeIf { it.count { c -> !c.isWhitespace() } >= 16 }
            com.iris.localai.knowledge.KbFormats.Extracted(text, text != null && (doc.numberOfPages > MAX_PAGES || all.length > MAX_CHARS))
        }
    }.getOrElse { com.iris.localai.knowledge.KbFormats.Extracted(null) }
}
