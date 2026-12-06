package com.iris.localai.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 3.4.0「下载模型 › 收藏」：收藏的模型仓库和下载过的仓库，方便以后再找。
 * 纯函数（编码、去重、上限）单元测试覆盖；[ModelBookmarkStore] 只负责存 SharedPreferences。
 */
object ModelBookmarks {
    /** [site] = GgufSearch.Site 的名字（HF / MS）；[mnn] = MNN 整仓库。 */
    data class Entry(val repoId: String, val site: String = "HF", val mnn: Boolean = false, val at: Long = 0L)

    const val HISTORY_MAX = 30

    fun valid(repoId: String): Boolean = repoId.isNotBlank() && '/' in repoId && '\t' !in repoId && '\n' !in repoId

    fun encode(list: List<Entry>): String =
        list.filter { valid(it.repoId) }.joinToString("\n") { listOf(it.repoId, it.site, if (it.mnn) "1" else "0", it.at.toString()).joinToString("\t") }

    fun decode(s: String?): List<Entry> = s.orEmpty().split('\n').mapNotNull { line ->
        val p = line.split('\t')
        val id = p.getOrNull(0)?.trim().orEmpty()
        if (!valid(id)) null
        else Entry(id, p.getOrNull(1)?.takeIf { it == "HF" || it == "MS" } ?: "HF", p.getOrNull(2) == "1", p.getOrNull(3)?.toLongOrNull() ?: 0L)
    }.distinctBy { it.repoId }

    /** 最新的在前，同一仓库只留一条，最多 [HISTORY_MAX] 条。 */
    fun addHistory(list: List<Entry>, e: Entry): List<Entry> =
        if (!valid(e.repoId)) list else (listOf(e) + list.filter { it.repoId != e.repoId }).take(HISTORY_MAX)

    /** 已收藏 → 取消；否则加到最前。 */
    fun toggle(list: List<Entry>, e: Entry): List<Entry> = when {
        !valid(e.repoId) -> list
        list.any { it.repoId == e.repoId } -> list.filter { it.repoId != e.repoId }
        else -> listOf(e) + list
    }

    fun has(list: List<Entry>, repoId: String?): Boolean = repoId != null && list.any { it.repoId == repoId }
}

class ModelBookmarkStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("iris_model_bookmarks", Context.MODE_PRIVATE)
    private val _favorites = MutableStateFlow(ModelBookmarks.decode(prefs.getString(FAV, null)))
    private val _history = MutableStateFlow(ModelBookmarks.decode(prefs.getString(HIST, null)))
    val favorites: StateFlow<List<ModelBookmarks.Entry>> = _favorites.asStateFlow()
    val history: StateFlow<List<ModelBookmarks.Entry>> = _history.asStateFlow()

    @Synchronized fun toggleFavorite(e: ModelBookmarks.Entry) {
        val n = ModelBookmarks.toggle(_favorites.value, e.copy(at = System.currentTimeMillis()))
        _favorites.value = n
        prefs.edit().putString(FAV, ModelBookmarks.encode(n)).apply()
    }

    @Synchronized fun recordDownload(e: ModelBookmarks.Entry) {
        val n = ModelBookmarks.addHistory(_history.value, e.copy(at = System.currentTimeMillis()))
        _history.value = n
        prefs.edit().putString(HIST, ModelBookmarks.encode(n)).apply()
    }

    @Synchronized fun clearHistory() {
        _history.value = emptyList()
        prefs.edit().remove(HIST).apply()
    }

    companion object {
        private const val FAV = "fav"
        private const val HIST = "hist"
        @Volatile private var inst: ModelBookmarkStore? = null
        fun get(context: Context): ModelBookmarkStore = inst ?: synchronized(this) { inst ?: ModelBookmarkStore(context).also { inst = it } }
    }
}
