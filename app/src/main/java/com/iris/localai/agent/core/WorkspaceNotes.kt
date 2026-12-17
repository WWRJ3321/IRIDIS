package com.iris.localai.agent.core

import com.iris.localai.agent.workspace.WorkspaceSandbox
import com.iris.localai.engine.PromptMessage
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 3.7.1：智能体任务开头给模型一份工作区文件名清单（只名字，最多 [MAX_LINES] 行（3070102 起 20），超出写「还有 N 个」）；
 * 同一段接着跑的对话之后只报变化（新增 / 删除），没变化就不报。不建索引：每次现场扫，最多 [SCAN] 个。
 *
 * 3.7.1 第二包（3070102，RJ 12-17 22:24 录屏：只说「你好」，Spark X2.6 把挂在用户消息上的清单当成任务，
 * 连读 ATRI.txt 8 步）：完整清单不再挂在用户消息上，改放系统提示末尾单独一段（[withSystem]），标题写明
 * 「仅供参考，用户没提到就不要读」；接着上一轮时（KV 前缀要保持）只把变化作为单独标注的一段放在新用户消息
 * 前面（[withDiff]），同样标明不是用户的话。系统提示里的清单在比较「能否接着上一轮」时去掉（[baseSystem]）。
 * 纯 JVM（V3070101Test / V3070102Test）。
 */
object WorkspaceNotes {
    const val MAX_LINES = 20  // 3070102：40 → 20（8k 小模型）
    const val SCAN = 2000
    const val HEAD = "〔工作区现有文件（仅供参考，用户没提到就不要读）〕"
    const val CHANGED = "〔工作区变化（仅供参考，不是用户的话；用户没提到就不要读）〕"
    /** 系统提示里清单段的开头（[baseSystem] 按它切掉）。 */
    private const val SYS_SEP = "\n\n"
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
            append(HEAD).append('\n')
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

    /** 系统提示去掉末尾的清单段（没有就原样）。 */
    fun baseSystem(text: String?): String? = text?.let { t ->
        val i = t.indexOf(SYS_SEP + HEAD)
        if (i < 0) t else t.substring(0, i)
    }

    /** 完整清单 [note] 放到第一条系统消息末尾（先去掉旧的清单段）；没有系统消息就原样（只进提示，不存聊天记录）。 */
    fun withSystem(messages: List<PromptMessage>, note: String): List<PromptMessage> {
        val i = messages.indexOfFirst { it.role == PromptMessage.SYSTEM }
        if (i < 0) return messages
        return messages.mapIndexed { idx, m -> if (idx == i) m.copy(content = baseSystem(m.content)!!.trimEnd() + SYS_SEP + note) else m }
    }

    /** 接着上一轮时的变化说明：单独一段放在最新用户消息前面，用户自己的话在最后。 */
    fun withDiff(messages: List<PromptMessage>, note: String): List<PromptMessage> {
        val i = messages.indexOfLast { it.role == PromptMessage.USER }
        if (i < 0) return messages
        return messages.mapIndexed { idx, m -> if (idx == i) m.copy(content = note + SYS_SEP + "用户：" + m.content.trimStart()) else m }
    }

    /** 这次任务的提示：完整清单进系统提示，变化单独一段。 */
    fun apply(messages: List<PromptMessage>, note: String?): List<PromptMessage> = when {
        note == null -> messages
        note.startsWith(CHANGED) -> withDiff(messages, note)
        else -> withSystem(messages, note)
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
