package com.iris.localai.knowledge

/**
 * 3.1：Office / OpenDocument → 纯文本（docx、xlsx、pptx、odt、ods、odp）。都是 zip + XML，
 * 不加库，按标签扫一遍。永不抛异常；读不出东西返回 null。纯函数。
 */
object DocText {
    val EXT = setOf("docx", "xlsx", "pptx", "odt", "ods", "odp")
    const val MAX_FILE_BYTES = 32_000_000L
    const val MAX_UNZIPPED = 64_000_000L
    const val MAX_CHARS = 3_000_000

    fun supported(name: String) = name.substringAfterLast('.', "").lowercase() in EXT

    fun toText(name: String, bytes: ByteArray): String? = extract(name, bytes).text

    /** 4.0.0 Beta7 第9包（A12）：同 [toText]，并标出是否超过 [maxChars] 字只留了前一部分。 */
    fun extract(name: String, bytes: ByteArray, maxChars: Int = MAX_CHARS): KbFormats.Extracted = runCatching {
        val files = unzip(bytes)
        if (files.isEmpty()) return KbFormats.Extracted(null)
        val out = when (name.substringAfterLast('.', "").lowercase()) {
            "docx" -> files["word/document.xml"]?.let { docx(str(it)) }
            "pptx" -> pptx(files)
            "xlsx" -> xlsx(files)
            "odt", "ods", "odp" -> files["content.xml"]?.let { odf(str(it)) }
            else -> null
        }
        val all = tidy(out.orEmpty())
        KbFormats.Extracted(KbChunker.prefix(all, maxChars).ifBlank { null }, all.length > maxChars)
    }.getOrElse { KbFormats.Extracted(null) }

    private fun str(b: ByteArray) = b.toString(Charsets.UTF_8).removePrefix("\uFEFF")

    fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        var total = 0L
        runCatching {
            java.util.zip.ZipInputStream(bytes.inputStream()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    val n = e.name.trimStart('/')
                    if (e.isDirectory || !(n.endsWith(".xml") || n.endsWith(".rels"))) continue
                    val buf = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    while (true) {
                        val k = z.read(chunk)
                        if (k < 0) break
                        total += k
                        if (total > MAX_UNZIPPED) return out
                        buf.write(chunk, 0, k)
                    }
                    out[n] = buf.toByteArray()
                }
            }
        }
        return out
    }

    private val TOKEN = Regex("<[^>]*>|[^<]+")

    fun unescape(s: String): String {
        if ('&' !in s) return s
        return Regex("&(#x[0-9a-fA-F]+|#[0-9]+|lt|gt|amp|quot|apos);").replace(s) { m ->
            val v = m.groupValues[1]
            when {
                v == "lt" -> "<"; v == "gt" -> ">"; v == "amp" -> "&"; v == "quot" -> "\""; v == "apos" -> "'"
                v.startsWith("#x") -> v.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: ""
                else -> v.substring(1).toIntOrNull()?.let { String(Character.toChars(it)) } ?: ""
            }
        }
    }

    /** 标签名（去命名空间前缀前的完整名，如 w:t）与是否结束 / 自闭合。 */
    private fun tagName(t: String): String = t.trimStart('<', '/').takeWhile { !it.isWhitespace() && it != '>' && it != '/' }

    private fun attr(tag: String, name: String): String? =
        Regex("(?s)[\\s<]" + Regex.escape(name) + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").find(tag)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }

    /** Word：w:t 收字，w:tab → 制表，w:br / w:cr → 换行，段落结束换行，表格单元格结束 → 制表。 */
    fun docx(xml: String): String {
        val sb = StringBuilder()
        var inText = false
        var inTabs = false
        for (m in TOKEN.findAll(xml)) {
            val t = m.value
            if (t[0] != '<') { if (inText) sb.append(unescape(t)); continue }
            val close = t.startsWith("</")
            when (tagName(t)) {
                "w:t" -> inText = !close && !t.endsWith("/>")
                "w:tabs" -> inTabs = !close && !t.endsWith("/>")
                "w:tab" -> if (!close && !inTabs) sb.append('\t')
                "w:br", "w:cr" -> if (!close) sb.append('\n')
                "w:p" -> if (close) sb.append('\n')
                "w:tc" -> if (close) sb.append('\t')
                "w:tr" -> if (close) sb.append('\n')
            }
        }
        return sb.toString()
    }

    /** PowerPoint：按 slideN 编号顺序，a:t 收字，a:p 结束换行。 */
    fun pptx(files: Map<String, ByteArray>): String {
        val slides = files.keys.mapNotNull { k -> Regex("^ppt/slides/slide(\\d+)\\.xml$").find(k)?.let { it.groupValues[1].toInt() to k } }.sortedBy { it.first }
        return slides.joinToString("\n") { (n, k) -> "[$n]\n" + drawingText(str(files.getValue(k))) }
    }

    private fun drawingText(xml: String): String {
        val sb = StringBuilder()
        var inText = false
        for (m in TOKEN.findAll(xml)) {
            val t = m.value
            if (t[0] != '<') { if (inText) sb.append(unescape(t)); continue }
            val close = t.startsWith("</")
            when (tagName(t)) {
                "a:t" -> inText = !close && !t.endsWith("/>")
                "a:br" -> if (!close) sb.append('\n')
                "a:p" -> if (close) sb.append('\n')
            }
        }
        return sb.toString()
    }

    /** Excel：共享字符串 + 每张表（工作簿里的顺序与名字），一行一行，单元格用制表符分开（按列号补空）。 */
    fun xlsx(files: Map<String, ByteArray>): String {
        val shared = files["xl/sharedStrings.xml"]?.let { sharedStrings(str(it)) } ?: emptyList()
        val wb = files["xl/workbook.xml"]?.let { str(it) }.orEmpty()
        val rels = files["xl/_rels/workbook.xml.rels"]?.let { str(it) }.orEmpty()
        val relTarget = Regex("(?s)<Relationship\\b[^>]*>").findAll(rels).mapNotNull { m ->
            val id = attr(m.value, "Id") ?: return@mapNotNull null
            val target = attr(m.value, "Target") ?: return@mapNotNull null
            id to (if (target.startsWith("/")) target.trimStart('/') else "xl/" + target.removePrefix("./"))
        }.toMap()
        val sheets = Regex("(?s)<(?:\\w+:)?sheet\\b[^>]*>").findAll(wb).mapNotNull { m ->
            val name = attr(m.value, "name") ?: return@mapNotNull null
            val rid = attr(m.value, "r:id") ?: return@mapNotNull null
            relTarget[rid]?.let { name to it }
        }.toList().ifEmpty {
            files.keys.filter { it.matches(Regex("^xl/worksheets/sheet\\d+\\.xml$")) }.sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 }.map { it.substringAfterLast('/').removeSuffix(".xml") to it }
        }
        return sheets.joinToString("\n") { (name, path) -> "# " + unescape(name) + "\n" + (files[path]?.let { sheet(str(it), shared) } ?: "") }
    }

    fun sharedStrings(xml: String): List<String> {
        val out = ArrayList<String>()
        var cur: StringBuilder? = null
        var inText = false
        var inPhonetic = false
        for (m in TOKEN.findAll(xml)) {
            val t = m.value
            if (t[0] != '<') { if (inText && !inPhonetic) cur?.append(unescape(t)); continue }
            val close = t.startsWith("</")
            when (tagName(t)) {
                "si" -> if (close) { out += cur?.toString().orEmpty(); cur = null } else cur = StringBuilder()
                "t" -> inText = !close && !t.endsWith("/>")
                "rPh" -> inPhonetic = !close
            }
        }
        return out
    }

    /** "AB12" → 列号 27（从 0 起：A=0）。 */
    fun col(ref: String): Int {
        var n = 0
        for (ch in ref) { if (ch !in 'A'..'Z') break; n = n * 26 + (ch - 'A' + 1) }
        return n - 1
    }

    fun sheet(xml: String, shared: List<String>): String {
        val sb = StringBuilder()
        var row = ArrayList<String>()
        var cellCol = -1; var cellType = ""; var value = StringBuilder(); var inV = false; var inIs = false
        for (m in TOKEN.findAll(xml)) {
            val t = m.value
            if (t[0] != '<') { if (inV) value.append(unescape(t)); continue }
            val close = t.startsWith("</")
            val self = t.endsWith("/>")
            when (tagName(t)) {
                "row" -> if (close) { sb.append(row.joinToString("\t").trimEnd('\t')).append('\n'); row = ArrayList() } else if (self) sb.append('\n') else row = ArrayList()
                "c" -> if (!close) {
                    cellCol = attr(t, "r")?.let { col(it) } ?: row.size
                    cellType = attr(t, "t").orEmpty(); value = StringBuilder()
                    if (self) cellCol = -1
                } else {
                    val raw = value.toString()
                    val v = if (cellType == "s") raw.trim().toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty() else raw
                    if (cellCol >= 0) { while (row.size < cellCol) row += ""; if (row.size == cellCol) row += v.replace('\n', ' ') else row[cellCol] = v }
                    cellCol = -1
                }
                "v" -> inV = !close && !self
                "is" -> inIs = !close && !self
                "t" -> if (inIs) inV = !close && !self
            }
        }
        return sb.toString()
    }

    /** OpenDocument content.xml：段落 / 标题换行，表格单元格制表，幻灯片加 [n]。 */
    fun odf(xml: String): String {
        val sb = StringBuilder()
        var inBody = false
        var cellDepth = 0
        var page = 0
        for (m in TOKEN.findAll(xml)) {
            val t = m.value
            if (t[0] != '<') { if (inBody) sb.append(unescape(t)); continue }
            val close = t.startsWith("</")
            val self = t.endsWith("/>")
            when (tagName(t)) {
                "office:body" -> inBody = !close
                "text:p", "text:h" -> if (close || self) sb.append(if (cellDepth > 0) " " else "\n")
                "text:tab" -> if (!close) sb.append('\t')
                "text:line-break" -> if (!close) sb.append('\n')
                "text:s" -> if (!close) sb.append(" ".repeat((attr(t, "text:c")?.toIntOrNull() ?: 1).coerceIn(1, 64)))
                "table:table-cell", "table:covered-table-cell" -> if (close) { cellDepth--; sb.append('\t') } else if (self) sb.append('\t') else cellDepth++
                "table:table-row" -> if (close) sb.append('\n')
                "table:table" -> if (!close && !self) attr(t, "table:name")?.let { sb.append("# ").append(unescape(it)).append('\n') }
                "draw:page" -> if (!close && !self) { page++; sb.append("[").append(page).append("]\n") }
                "office:annotation" -> {}
            }
        }
        return sb.toString()
    }

    /** 每行去尾部空白和制表，连续空行压成一个。 */
    fun tidy(s: String): String =
        s.lineSequence().map { it.trimEnd(' ', '\t') }.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
}
