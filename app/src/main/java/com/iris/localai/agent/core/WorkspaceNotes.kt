package com.iris.localai.agent.core

import com.iris.localai.agent.workspace.WorkspaceSandbox
import com.iris.localai.engine.PromptMessage
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 3.7.1：每次智能体任务开头，把工作区的文件名清单（只名字，最多 [MAX_LINES] 行，超出写「还有 N 个」）
 * 挂在最新一条用户消息上；同一段接着跑的对话之后只报变化（新增 / 删除），没变化就不报。
 * 放在用户消息里而不是系统提示，系统提示保持逐字不变（KV 缓存前缀）。不建索引：每次现场扫，最多 [SCAN] 个。
 * 纯 JVM（V3070101Test）。
 */
object WorkspaceNotes {
    const val MAX_LINES = 40
    const val SCAN = 2000
    const val HEAD = "〔工作区文件〕"
    const val CHANGED = "〔工作区变化〕"
    private const val DIFF_NAMES = 20

    /** 工作区里的文件（相对路径），跳过 . 开头的；浅的在前、同层按名字。 */
    fun snapshot(sandbox: WorkspaceSandbox, max: Int = SCAN): List<String> {
        val root = sandbox.root
        val out = ArrayList<String>()
        root.walkTopDown().onEnter { it == root || (!it.name.startsWith(".") && sandbox.inside(it.canonicalFile)) }.forEach { f ->
            if (out.size >= max) return@forEach
            if (f.isFile && !f.name.startsWith(".")) out += sandbox.relative(f)
        }
        return sort(out)
    }

    fun sort(names: Collection<String>): List<String> = names.distinct().sortedWith(compareBy({ it.count { c -> c == '/' } }, { it.lowercase() }))

    /** 完整清单。 */
    fun full(names: List<String>): String {
        if (names.isEmpty()) return "$HEAD（空）"
        val shown = names.take(MAX_LINES)
        val more = names.size - shown.size
        return buildString {
            append(HEAD).append("（只有名字；要内容先 read）\n")
            shown.forEach { append(it).append('\n') }
            if (more > 0) append("…还有 ").append(more).append(" 个\n")
        }.trimEnd()
    }

    /** 与上次相比的变化；没变 = null。 */
    fun diff(before: List<String>, now: List<String>): String? {
        val b = before.toSet(); val n = now.toSet()
        val added = now.filter { it !in b }
        val removed = before.filter { it !in n }
        if (added.isEmpty() && removed.isEmpty()) return null
        fun names(l: List<String>) = l.take(DIFF_NAMES).joinToString("、") + if (l.size > DIFF_NAMES) " 等 ${l.size} 个" else ""
        return buildString {
            append(CHANGED)
            if (added.isNotEmpty()) append("新增：").append(names(added))
            if (removed.isNotEmpty()) { if (added.isNotEmpty()) append("；"); append("删除：").append(names(removed)) }
        }
    }

    private val last = ConcurrentHashMap<String, List<String>>()

    /**
     * 这次任务要挂的说明：[continued] = 接着上一轮的完整提示（模型已看过清单）→ 只报变化；
     * 否则（新对话、重建提示）给完整清单。记下这次的清单供下一轮比较。
     */
    fun noteFor(convId: String, now: List<String>, continued: Boolean): String? {
        val prev = last.put(convId, now)
        return if (!continued || prev == null) full(now) else diff(prev, now)
    }

    fun forget(convId: String) { last.remove(convId) }

    /** [note] 加到最后一条用户消息末尾（只进提示，不存进聊天记录）。 */
    fun append(messages: List<PromptMessage>, note: String): List<PromptMessage> {
        val i = messages.indexOfLast { it.role == PromptMessage.USER }
        if (i < 0) return messages
        return messages.mapIndexed { idx, m -> if (idx == i) m.copy(content = m.content.trimEnd() + "\n\n" + note) else m }
    }
}

/** 3.7.1：把 read 交来的图片缩成识图尺寸、只留最新一张（llama.cpp 只认一条带图消息）。纯函数，[scale] 由调用方给。 */
object ToolImages {
    fun prepare(messages: List<PromptMessage>, vision: Boolean, scale: (String) -> String): List<PromptMessage> {
        val tool = { m: PromptMessage -> m.role == PromptMessage.USER && m.content.startsWith("<tool_response>") }
        val newest = messages.indexOfLast { tool(it) && it.images.isNotEmpty() }
        if (newest < 0) return messages
        return messages.mapIndexed { i, m ->
            when {
                !tool(m) || m.images.isEmpty() -> m
                vision && i == newest -> m.copy(images = m.images.filter { File(it).isFile }.map(scale))
                else -> m.copy(images = emptyList())
            }
        }
    }
}
