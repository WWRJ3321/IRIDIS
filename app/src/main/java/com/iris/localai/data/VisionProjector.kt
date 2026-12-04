package com.iris.localai.data

import com.iris.localai.engine.llama.MmprojPairing

/**
 * vc339 视觉投影（mmproj）：
 * - 有投影的推荐模型 / 搜索仓库，「视觉」勾选默认开；同仓库多个投影时优先 Q8（再 F16 / BF16 / F32，其余按体积）。
 * - 已在本机、没有配对投影的 GGUF：先在推荐列表里按文件名找到它的仓库，否则在线搜索同名文件所在的仓库，
 *   只下载投影（「下载视觉投影」），放到模型同一文件夹，本地名 [GgufSearch.projectorLocalName]。
 * 选择与匹配是纯函数（V339Test）；[find] 联网。
 */
object VisionProjector {
    /** Checkbox default: on whenever a projector is offered. */
    fun defaultChecked(hasProjector: Boolean): Boolean = hasProjector

    /** Catalog card / detail sheet default for [item]. */
    fun catalogDefault(item: RecommendedCatalog.Item): Boolean =
        defaultChecked((item.kind as? RecommendedCatalog.Kind.Gguf)?.mmproj != null)

    /** 0 = best. Q8 first (smaller than F16 with no visible loss), then F16, BF16, F32, anything else. */
    fun rank(name: String): Int {
        val n = name.lowercase()
        return when {
            "q8_0" in n || Regex("(^|[-_.])q8([-_.]|$)").containsMatchIn(n) -> 0
            Regex("(^|[-_.])f16([-_.]|$)").containsMatchIn(n) && "bf16" !in n -> 1
            "bf16" in n -> 2
            "f32" in n -> 3
            else -> 4
        }
    }

    /** The projector to offer among a repo's [projectors]: lowest [rank], then smallest. */
    fun preferred(projectors: List<GgufSearch.GgufFile>): GgufSearch.GgufFile? =
        projectors.minWithOrNull(compareBy<GgufSearch.GgufFile>({ rank(it.name) }, { it.size }))

    /** Where a projector comes from: repo, remote path (may be [GgufSearch.crossRepoPath]), size. */
    data class Source(val repoId: String, val site: GgufSearch.Site, val path: String, val size: Long) {
        val name: String get() = path.substringAfterLast("::").substringAfterLast('/')
    }

    /** A recommended GGUF item whose model file is [modelFile] (its local name or remote name) and that has a projector. */
    fun catalogSource(modelFile: String, items: List<RecommendedCatalog.Kind.Gguf>): Source? {
        val k = items.firstOrNull { k ->
            k.mmproj != null && (modelFile.equals(k.localFile, ignoreCase = true) ||
                modelFile.equals(ModelFiles.sanitizeFileName(k.localFile), ignoreCase = true))
        } ?: return null
        return Source(k.repoId, GgufSearch.Site.HF, k.mmprojPath ?: return null, k.mmprojSize)
    }

    /**
     * Offer 「下载视觉投影」 for a GGUF model: no projector is paired ([paired] null), the user did not
     * choose 不使用 ([userPick] == [MmprojPairing.OFF]), and it is not a projector itself.
     */
    fun offerDownload(isGguf: Boolean, modelFile: String, paired: String?, userPick: String?): Boolean =
        isGguf && paired == null && userPick != MmprojPairing.OFF && !isProjectorFile(modelFile)

    /** Search words for a local file: name without extension, split marker and quant tag ("Qwen3.5-4B-Q4_K_M.gguf" → "Qwen3.5-4B"). */
    fun searchQuery(modelFile: String): String {
        val base = modelFile.replace(GgufSearch.SPLIT, ".gguf").removeSuffix(".gguf").removeSuffix(".GGUF")
        return base.replace(QUANT_TAIL, "").trim('-', '_', '.', ' ').ifEmpty { base }
    }

    private val QUANT_TAIL = Regex("(?i)([-_.](i1|imat|ud))?[-_.](iq\\d[_a-z0-9]*|q\\d(_[a-z0-9]+)*|f16|bf16|f32|mxfp4[_a-z0-9]*)$")

    /** A repo's files match [modelFile] when one of its downloadable models is exactly that file and it has a projector. */
    fun matches(files: GgufSearch.Files, modelFile: String): Boolean =
        files.projectors.isNotEmpty() && files.choices.any { ch ->
            ch.main.name.equals(modelFile, ignoreCase = true) ||
                ModelFiles.sanitizeFileName(ch.main.name).equals(modelFile, ignoreCase = true)
        }

    /** Catalog first, then an online search for the repo holding this exact file (first [maxRepos] GGUF hits). */
    suspend fun find(modelFile: String, chosen: DownloadSource, maxRepos: Int = 4): Source? {
        val kinds = RecommendedCatalog.ITEMS.mapNotNull { it.kind as? RecommendedCatalog.Kind.Gguf }
        catalogSource(modelFile, kinds)?.let { return it }
        val page = runCatching { GgufSearch.browse(GgufSearch.Browse.HOT, searchQuery(modelFile), chosen, "", 1, 0) }.getOrNull() ?: return null
        for (hit in page.hits.filter { !it.mnn && !it.gated }.take(maxRepos)) {
            val files = runCatching { GgufSearch.files(hit, chosen) }.getOrNull() ?: continue
            if (!files.gated && matches(files, modelFile)) {
                val p = preferred(files.projectors) ?: continue
                return Source(hit.id, hit.site, p.path, p.size)
            }
        }
        return null
    }
}
