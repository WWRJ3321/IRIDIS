package com.iris.localai.agent.web

import java.io.File

/** 4.0.1 第2包：试运行一个网页的结果。[errors] 已去重、截断。 */
data class PreviewReport(val loaded: Boolean, val errors: List<String>, val title: String = "")

/** 在看不见的网页窗口里离线跑一下工作区里的网页，收集报错；注入进 [com.iris.localai.agent.tools.ToolEnv]，JVM 上可替换。 */
fun interface PagePreview {
    /** 阻塞调用线程（不能在主线程调）。[entry] 在 [root] 里。 */
    fun check(entry: File, root: File): PreviewReport
}

/**
 * 4.0.1 第2包「干完要验收」：智能体写过网页文件、准备交付时，自动试运行入口页；有报错就把报错交回模型修，
 * 最多 [MAX_FIXES] 轮。纯函数，单测 V4000102Test。
 */
object WebVerify {
    const val MAX_FIXES = 3
    /** 步骤卡的工具名（不是给模型的工具）。 */
    const val STEP_TOOL = "preview"
    /** 试运行时页面的地址（只在预览窗口里拦截，不出网）。 */
    const val HOST = "preview.iridis.local"
    const val MAX_ERRORS = 5
    private const val MAX_ERROR_CHARS = 200

    private val WEB_EXT = setOf("html", "htm", "js", "mjs", "css")
    private val HTML_EXT = setOf("html", "htm")
    /** 写文件的工具（新名 + 旧名）。 */
    val WRITE_NAMES = setOf("write", "edit", "write_file", "edit_file")

    fun isWebFile(path: String): Boolean = path.substringAfterLast('/').substringAfterLast('.', "").lowercase() in WEB_EXT
    private fun isHtml(path: String): Boolean = path.substringAfterLast('/').substringAfterLast('.', "").lowercase() in HTML_EXT

    /**
     * 要试运行的页面：最后写的 .html；只改了 js/css 时，从它所在文件夹往上找 index.html。都没有 = null（不试运行）。
     * [written] 是工作区相对路径（用 /）。
     */
    fun entryFor(written: List<String>, exists: (String) -> Boolean): String? {
        written.lastOrNull { isHtml(it) && exists(it) }?.let { return it }
        for (p in written.asReversed()) {
            var dir = p.substringBeforeLast('/', "")
            while (true) {
                val cand = if (dir.isEmpty()) "index.html" else "$dir/index.html"
                if (exists(cand)) return cand
                if (dir.isEmpty()) break
                dir = dir.substringBeforeLast('/', "")
            }
        }
        return null
    }

    /** 一条控制台报错 → 一行：`app.js:42 Uncaught ReferenceError: x is not defined`。 */
    fun errorLine(message: String, line: Int, source: String?): String {
        val file = source.orEmpty().substringAfter("://").substringAfter('/', "").substringBefore('?').ifBlank { null }
        val where = when {
            file != null && line > 0 -> "$file:$line "
            line > 0 -> "第 $line 行 "
            else -> ""
        }
        return (where + message.trim()).take(MAX_ERROR_CHARS)
    }

    /** 去重、去空，最多 [MAX_ERRORS] 条（多出的记成一条「另有 N 条」）。 */
    fun clean(errors: List<String>): List<String> {
        val u = errors.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (u.size <= MAX_ERRORS) return u
        return u.take(MAX_ERRORS) + "另有 ${u.size - MAX_ERRORS} 条报错"
    }

    /** 步骤卡上的一句话。 */
    fun summary(r: PreviewReport, fixing: Boolean): String = when {
        r.errors.isEmpty() -> "没报错"
        fixing -> "${r.errors.size} 个报错，修复中"
        else -> "还有 ${r.errors.size} 个报错"
    }

    /** 交回模型的报错（走工具结果的格式，模型认得）。 */
    fun fixPrompt(entry: String, r: PreviewReport): String =
        "<tool_response>\n{\"tool\": \"$STEP_TOOL\", \"ok\": false}\n" +
            "系统自动试运行 $entry（离线）发现 ${r.errors.size} 个报错：\n" +
            r.errors.mapIndexed { i, e -> "${i + 1}. $e" }.joinToString("\n") +
            "\n请用 edit 修好，然后一句话说明改了什么；确实修不了就如实说明。\n</tool_response>"

    /** 修了 [MAX_FIXES] 轮还有错：接在最终回答后面如实告诉用户。 */
    fun leftNote(entry: String, r: PreviewReport): String =
        "\n\n（自动试运行 $entry 还有 ${r.errors.size} 个报错没修好，第一条：${r.errors.first()}）"

    /** 步骤卡展开后的内容。 */
    fun detail(entry: String, r: PreviewReport): String =
        if (r.errors.isEmpty()) "试运行 $entry：没报错" + (r.title.takeIf { it.isNotBlank() }?.let { "（标题：$it）" } ?: "")
        else "试运行 $entry：\n" + r.errors.joinToString("\n")
}

/**
 * 4.0.1 第2包：流式输出时，写文件的调用被藏起来（看着像卡住）。从被藏起来的那段里认出「正在写哪个文件、写到第几行」。
 * [hidden] 是原文里被 [com.iris.localai.agent.core.ToolCallParser.visibleText] 藏掉的尾巴。纯函数。
 */
object WriteProgress {
    private val TOOL = Regex("(?:\"(?:tool|name)\"\\s*:\\s*\"|<function=|\\bname=\")(write|edit|write_file|edit_file)\\b")
    private val PATH = Regex("(?:\"(?:path|file|file_path|filename)\"\\s*:\\s*\"|<parameter=(?:path|file)>\\s*)([^\"<\\n]{1,120})")
    private val CONTENT = Regex("\"(?:content|new|text)\"\\s*:\\s*\"|<parameter=(?:content|new)>")

    fun of(hidden: String): String? {
        val t = TOOL.findAll(hidden).lastOrNull() ?: return null
        val tail = hidden.substring(t.range.first)
        val path = PATH.find(tail)?.groupValues?.get(1)?.trim()?.substringAfterLast('/') ?: return null
        val c = CONTENT.find(tail)
        val body = if (c == null) "" else tail.substring(c.range.last + 1).removePrefix("\n")
        val lines = if (body.isEmpty()) 0 else 1 + body.count { it == '\n' } + Regex("\\\\n").findAll(body).count()
        val verb = if (t.groupValues[1].startsWith("edit")) "正在改" else "正在写"
        return if (lines > 0) "$verb $path · 第 $lines 行…" else "$verb $path…"
    }
}
