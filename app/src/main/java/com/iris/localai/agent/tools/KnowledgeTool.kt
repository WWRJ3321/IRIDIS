package com.iris.localai.agent.tools

import com.iris.localai.knowledge.KbChat
import com.iris.localai.agent.core.*
import com.iris.localai.agent.web.*
import com.iris.localai.agent.workspace.*
import com.iris.localai.knowledge.KbHit
import com.iris.localai.knowledge.KbMerge
import com.iris.localai.knowledge.KbPrompt
import kotlinx.serialization.json.JsonObject

/** the user's knowledge folder for `kb_search` (the [com.iris.localai.knowledge.KnowledgeBase] in the app, fakes in tests). */
fun interface KnowledgeSearch {
    fun search(query: String, limit: Int): List<KbHit>
    /** Counts the files a reply actually used (设置 › 知识库「本周引用 N 次」); no-op for fakes. */
    fun cite(files: Collection<String>) {}
    /**
     * 4.0.0 Beta6（M4-a）：混合检索（关键词 BM25 + 向量余弦，RRF 融合，与对话模式的「引用知识库」同一条管线）。
     * null = 没有嵌入模型 / 向量还没建好 / 出错 → 调用方退回纯关键词 [search]。
     */
    fun hybrid(query: String, limit: Int): List<KbHit>? = null
    /** 一个文件按索引切好的段落（给 [com.iris.localai.knowledge.KbMerge] 拼相邻段）；不知道就空。 */
    fun chunks(file: String): List<String> = emptyList()
}

/**
 * 4.0.0 Beta4：给模型的知识库检索工具（3.7.1 把 kb_search 退役后，模型只会 list contains 逐字匹配 + read 通读，
 * 知识库的向量 / 关键词检索基本用不上）。实现与 [KbSearchTool] 相同（向量 + 关键词召回、带来源、合并相邻块），
 * 只在知识库有文件且「应用知识库」开着时提供（[AgentTools.enabled] 的 knowledgeOn）。旧名 kb_search 由 [LegacyCalls] 映射过来。
 */
object SearchKnowledgeTool : AgentTool {
    override val group = ToolGroup.FILES
    override val name = "search_knowledge"
    override val label = "检索知识库"
    override val description = "按意思检索用户知识库里的资料（向量 + 关键词，带出处）"
    override val promptLine = "search_knowledge(query): 问资料先查知识库再 read"
    override val risk = ToolRisk.READ
    override fun run(args: JsonObject, env: ToolEnv): ToolResult = KbSearchTool.run(args, env)
}

/** 知识库: top snippets (with file names) from the files in knowledge/. */
object KbSearchTool : AgentTool {
    override val group = ToolGroup.FILES
    override val name = "kb_search"
    override val label = "知识库"
    override val description = "检索知识库文件夹里的资料"
    override val promptLine = "kb_search(query): search the user's knowledge folder"
    override val risk = ToolRisk.READ

    override fun run(args: JsonObject, env: ToolEnv): ToolResult {
        val q = Args.str(args, "query", "q", "text", "keywords")?.trim() ?: throw IllegalArgumentException("缺少参数 query")
        if (q.isEmpty()) throw IllegalArgumentException("query 不能为空")
        val kb = env.knowledge ?: return ToolResult(false, "Error: the knowledge base is empty", "知识库为空")
        // 4.0.0 Beta6（M4-a）：先走混合检索（装了嵌入模型才有）；没有再用关键词。
        // the same coverage gate as 引用知识库 (a query sharing one common word is "no match").
        val base = runCatching { kb.hybrid(q, KbPrompt.TOOL_SNIPPETS) }.getOrNull()
            ?: KbChat.let { g -> g.reach(kb.search(q, KbPrompt.TOOL_SNIPPETS * 2).filter(g::relevant)) }
        // 4.0.0 Beta6（M4-a）：命中段落顺着同一文件拼上前后相邻段（KbMerge），关键结论不再被切在两段中间。
        val hits = runCatching { KbMerge.expand(base.take(KbPrompt.TOOL_SNIPPETS), { kb.chunks(it) }, KbPrompt.TOOL_MERGE_CHARS) }
            .getOrDefault(base).take(KbPrompt.TOOL_SNIPPETS)
        if (hits.isEmpty()) return ToolResult(true, KbPrompt.toolOutput(q, hits), "无结果")
        // 智能体模式的检索也计入「本周引用」（之前只有对话模式的引用知识库会计数）。
        runCatching { kb.cite(hits.map { it.file }) }
        return ToolResult(true, capTokens(KbPrompt.toolOutput(q, hits, KbPrompt.TOOL_MERGE_CHARS), env.outputTokens), "${hits.size} 段 · " + hits.map { it.file }.distinct().joinToString("、").take(40))
    }
}
