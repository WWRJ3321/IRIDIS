package com.iris.localai.memory

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** one remembered fact (replaces the lines of USER.md / MEMORY.md). */
@Serializable
data class MemoryItem(
    val id: String = UUID.randomUUID().toString(),
    /** One fact, at most [MemoryStore.ITEM_MAX] characters. */
    val text: String,
    val kind: Kind,
    val source: Source,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
    val useCount: Int = 0,
) {
    enum class Kind { ABOUT, PREF, FACT }
    enum class Source { USER, AGENT, SUGGESTED, MIGRATED }
}

/** memory.json: the saved items and the suggestions waiting for the user (「等你确认」). */
@Serializable
data class MemoryFile(
    val version: Int = 2,
    val items: List<MemoryItem> = emptyList(),
    val pending: List<MemoryItem> = emptyList(),
)

/** Result of an item-list edit: the new list, or an error the model can act on (same texts as before). */
sealed interface ItemsEdit {
    /** [replaced] = the text of an entry this one overwrote (same slot), shown as 「已更新（原：…）」. */
    data class Ok(val items: List<MemoryItem>, val message: String, val replaced: String? = null) : ItemsEdit
    data class Err(val message: String) : ItemsEdit
}

/** Which kinds a legacy `target` (user / memory) covers. */
val MemoryTarget.kinds: Set<MemoryItem.Kind>
    get() = if (this == MemoryTarget.USER) setOf(MemoryItem.Kind.ABOUT, MemoryItem.Kind.PREF) else setOf(MemoryItem.Kind.FACT)

/** Kind of a new entry written to a legacy target: USER → PREF when it reads like a preference, else ABOUT. */
fun MemoryTarget.kindFor(text: String): MemoryItem.Kind =
    if (this == MemoryTarget.MEMORY) MemoryItem.Kind.FACT
    else if (MemorySuggest.kindOf(text) == MemoryItem.Kind.PREF) MemoryItem.Kind.PREF else MemoryItem.Kind.ABOUT

/** First-run migration from the two documents. Pure. */
object MemoryMigration {
    private fun clean(line: String) = line.replace(Regex("\\s+"), " ").trim().removePrefix("- ").removePrefix("* ").trim()

    fun fromDocs(user: String, memory: String, now: Long = System.currentTimeMillis()): List<MemoryItem> {
        var t = now
        fun conv(doc: String, kind: MemoryItem.Kind) = MemoryOps.entries(doc).map(::clean).filter { it.isNotEmpty() }.map {
            val text = if (it.length <= MemoryStore.ITEM_MAX) it else it.take(MemoryStore.ITEM_MAX - 1).trimEnd() + "…"
            MemoryItem(text = text, kind = kind, source = MemoryItem.Source.MIGRATED, createdAt = t++)
        }
        return conv(user, MemoryItem.Kind.ABOUT) + conv(memory, MemoryItem.Kind.FACT)
    }
}

/** Duplicate / slot-conflict rules. Pure. */
object MemoryMerge {
    sealed interface Outcome { val items: List<MemoryItem> }
    data class Added(override val items: List<MemoryItem>, val item: MemoryItem) : Outcome
    data class Duplicate(override val items: List<MemoryItem>, val existing: MemoryItem) : Outcome
    data class Replaced(override val items: List<MemoryItem>, val item: MemoryItem, val old: MemoryItem) : Outcome

    fun key(s: String): String = s.lowercase().replace(Regex("[\\s\\p{Punct}，。！？；：、「」“”‘’（）]+"), "")

    /** Key without a leading 我 / 用户 (so "我住在香港" and "住在香港" are the same fact). */
    private fun core(s: String) = key(s).removePrefix("用户").removePrefix("我")

    fun sameFact(a: String, b: String): Boolean {
        val x = core(a); val y = core(b)
        if (x.isEmpty() || y.isEmpty()) return x == y
        if (x == y) return true
        if (minOf(x.length, y.length) < 2) return false
        val (long, short) = if (x.length >= y.length) x to y else y to x
        if (!long.contains(short)) return false
        // "我不喜欢…" is not a duplicate of "我喜欢…".
        return long.replaceFirst(short, "").none { it in "不没别非" }
    }

    /**
     * 4.0.0 Beta7 第9包（A3）：[new] 是 [old] 的更详细说法（包含旧说法、更长、多出的部分不带否定），
     * 如「我住在北京」→「我住在北京朝阳区」：算更新，不算「已经记过了」。
     */
    fun moreDetailed(old: String, new: String): Boolean {
        val o = core(old); val n = core(new)
        return n.length > o.length && o.length >= 2 && n.contains(o) && sameFact(old, new)
    }

    /** 已记过（同一件事，且新说法不比旧的更详细）。 */
    fun isDup(items: List<MemoryItem>, text: String): Boolean = items.any { sameFact(it.text, text) && !moreDetailed(it.text, text) }

    private val NAME = Regex("^(?:我|用户)?(?:叫|的名字是|名字是|名叫)")
    private val DEVICE = Regex("(?:^(?:我|用户)?(?:在用|用|使用)(?:的是)?.{1,30}手机)|(?:手机(?:是|用的是|型号是))")
    // 4.0.0 Beta7 第9包（A1）：去掉单独的「在」（「我在减肥」「我在准备考研」不是住址，原来会顶掉「我住在香港」）。
    private val LOCATION = Regex("^(?:我|用户)?(?:现在|目前)?(?:住在|住(?!院|宿)|搬到了?|搬去了?|定居在?|老家(?:是|在))")
    private val RULE = Regex("^(?:请|你)?(?:以后|之后|今后)(?:都|请|你)?(.+)$")
    private val NEVER = Regex("^(?:请|你)?(?:别|不要)再(.+)$")

    /** The "slot" a fact fills; two facts in one slot conflict (the newer replaces the older). */
    fun slot(text: String): String? {
        val t = text.replace(Regex("\\s+"), "").trim()
        return when {
            NAME.containsMatchIn(t) -> "name"
            DEVICE.containsMatchIn(t) -> "device"
            LOCATION.containsMatchIn(t) -> "location"
            else -> (RULE.find(t) ?: NEVER.find(t))?.groupValues?.get(1)
                // A1：「以后…」规则整句（去掉开头的语气词后）相同才算同一条；原来只比前 4 个字，「以后回复我时先给结论」会被「以后回复我时用中文」顶掉。
                ?.replace(Regex("^(?:都|请|你|给我|帮我|也)+"), "")?.let(::key)?.takeIf { it.isNotEmpty() }?.let { "rule:$it" }
        }
    }

    fun merge(items: List<MemoryItem>, item: MemoryItem, now: Long = item.updatedAt): Outcome {
        items.firstOrNull { sameFact(it.text, item.text) }?.let { ex ->
            if (moreDetailed(ex.text, item.text)) {
                // A3：更详细的新说法替换旧的（常驻的关于你 / 偏好不会因为这次按「事实」存而降级）。
                val kind = if (item.kind == MemoryItem.Kind.FACT && ex.kind != MemoryItem.Kind.FACT) ex.kind else item.kind
                val next = ex.copy(text = item.text, kind = kind, source = item.source, updatedAt = now)
                return Replaced(items.map { if (it.id == ex.id) next else it }, next, ex)
            }
            val bumped = ex.copy(updatedAt = now)
            return Duplicate(items.map { if (it.id == ex.id) bumped else it }, bumped)
        }
        val s = slot(item.text)
        if (s != null) items.firstOrNull { slot(it.text) == s }?.let { old ->
            val next = old.copy(text = item.text, kind = item.kind, source = item.source, updatedAt = now)
            return Replaced(items.map { if (it.id == old.id) next else it }, next, old)
        }
        return Added(items + item, item)
    }
}

/** memory.json in the same directory as the old USER.md / MEMORY.md; atomic writes. */
class MemoryStore(private val dir: File) {
    companion object {
        const val FILE = "memory.json"
        const val MAX_ITEMS = 200
        const val ITEM_MAX = 300
        const val MAX_PENDING = 30
        // 3.3.4：coerceInputValues 让个别坏字段退回默认值，而不是整份记忆解码失败。
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    }

    private val lock = Any()
    private var cache: MemoryFile? = null

    /**
     * 4.0.0 Beta7 第9包（A6）：有「关于你 / 偏好」条目被删掉或改掉（不含新增）。读一次清零（[consumeFixedChange]），
     * 调用方据此让已冻结的记忆快照作废、下一条消息重取。
     */
    @Volatile private var fixedChanged = false
    fun consumeFixedChange(): Boolean = synchronized(lock) { fixedChanged.also { fixedChanged = false } }

    fun file(): MemoryFile = synchronized(lock) {
        cache ?: load().also { cache = it }
    }

    fun items(): List<MemoryItem> = file().items
    fun pending(): List<MemoryItem> = file().pending

    private fun load(): MemoryFile {
        val f = File(dir, FILE)
        if (f.isFile) return runCatching { json.decodeFromString(MemoryFile.serializer(), f.readText(Charsets.UTF_8)) }.getOrElse {
            // 3.3.4：解码失败先把原文件改名为 "$FILE.bad-<时间戳>" 保留，再用空记忆，避免下次保存覆盖。
            runCatching { f.renameTo(File(dir, "$FILE.bad-${System.currentTimeMillis()}")) }
            MemoryFile()
        }
        val user = File(dir, MemoryTarget.USER.fileName)
        val mem = File(dir, MemoryTarget.MEMORY.fileName)
        if (!user.isFile && !mem.isFile) return MemoryFile()
        val migrated = MemoryFile(items = MemoryMigration.fromDocs(
            user.takeIf { it.isFile }?.readText(Charsets.UTF_8) ?: "",
            mem.takeIf { it.isFile }?.readText(Charsets.UTF_8) ?: "",
        ))
        write(migrated)
        listOf(user, mem).filter { it.isFile }.forEach { it.renameTo(File(dir, it.name + ".bak")) }
        return migrated
    }

    private fun write(m: MemoryFile) {
        dir.mkdirs()
        val f = File(dir, FILE)
        val tmp = File(dir, "$FILE.tmp")
        tmp.writeText(json.encodeToString(MemoryFile.serializer(), m), Charsets.UTF_8)
        if (!tmp.renameTo(f)) { f.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8); tmp.delete() }
    }

    private fun save(m: MemoryFile) {
        val before = cache?.items
        write(m); cache = m
        if (before != null && MemoryEpochRule.stale(before, m.items)) fixedChanged = true
    }

    /** Read-modify-write of the item list under one lock (the agent tool, 「记住：…」). */
    fun editItems(op: (List<MemoryItem>) -> ItemsEdit): ItemsEdit = synchronized(lock) {
        val cur = file()
        val r = op(cur.items)
        if (r is ItemsEdit.Ok) {
            // A saved fact no longer waits in 「等你确认」.
            save(cur.copy(items = r.items, pending = cur.pending.filterNot { p -> r.items.any { MemoryMerge.sameFact(it.text, p.text) } }))
        }
        r
    }

    fun add(text: String, kind: MemoryItem.Kind, source: MemoryItem.Source, now: Long = System.currentTimeMillis()): ItemsEdit =
        editItems { MemoryOps.add(it, kind, text, source, now) }

    fun update(id: String, text: String, kind: MemoryItem.Kind, now: Long = System.currentTimeMillis()): ItemsEdit = editItems { items ->
        val t = MemoryCommand.entryFrom(text)
        val pii = PiiGuard.find(t)
        when {
            t.isEmpty() -> ItemsEdit.Err("content is empty")
            pii != null -> ItemsEdit.Err(PiiGuard.refusal(pii))
            items.none { it.id == id } -> ItemsEdit.Err("no such entry")
            else -> ItemsEdit.Ok(items.map { if (it.id == id) it.copy(text = t, kind = kind, updatedAt = now) else it }, "updated")
        }
    }

    fun delete(id: String) = synchronized(lock) { val c = file(); save(c.copy(items = c.items.filterNot { it.id == id })) }

    /** Adds a suggestion to 「等你确认」 (skipped when already saved or already waiting). */
    fun addPending(text: String, kind: MemoryItem.Kind, now: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        val c = file()
        if (MemoryMerge.isDup(c.items, text) || MemoryMerge.isDup(c.pending, text)) return false
        val p = MemoryItem(text = text, kind = kind, source = MemoryItem.Source.SUGGESTED, createdAt = now)
        save(c.copy(pending = (c.pending + p).takeLast(MAX_PENDING)))
        true
    }

    fun acceptPending(id: String, now: Long = System.currentTimeMillis()): ItemsEdit {
        val p = pending().firstOrNull { it.id == id } ?: return ItemsEdit.Err("no such entry")
        val r = add(p.text, p.kind, MemoryItem.Source.USER, now)
        if (r is ItemsEdit.Err) dismissPending(id)
        return r
    }

    fun dismissPending(id: String) = synchronized(lock) { val c = file(); save(c.copy(pending = c.pending.filterNot { it.id == id })) }

    fun dismissPendingText(text: String) = synchronized(lock) {
        val c = file(); save(c.copy(pending = c.pending.filterNot { MemoryMerge.sameFact(it.text, text) }))
    }

    fun clear() = synchronized(lock) {
        save(MemoryFile())
        MemoryTarget.entries.forEach { File(dir, it.fileName).delete() }
        // A6：迁移留下的 USER.md.bak / MEMORY.md.bak、读坏时改名的 memory.json.bad-*、写到一半的 .tmp 一并删掉。
        dir.listFiles()?.filter { MemoryEpochRule.leftover(it.name) }?.forEach { runCatching { it.delete() } }
    }
}

/** 4.0.0 Beta7 第9包（A6）：冻结快照何时作废、清空时删哪些残留文件。Pure. */
object MemoryEpochRule {
    /** [before] 里某条「关于你 / 偏好」在 [after] 里没了或文字 / 类型变了（只新增不算）。 */
    fun stale(before: List<MemoryItem>, after: List<MemoryItem>): Boolean {
        val now = after.associateBy { it.id }
        return before.any { b -> b.kind != MemoryItem.Kind.FACT && now[b.id].let { a -> a == null || a.text != b.text || a.kind != b.kind } }
    }

    /** 记忆目录里「清空记忆」要一并删掉的残留文件名。 */
    fun leftover(name: String): Boolean =
        name == "USER.md.bak" || name == "MEMORY.md.bak" || name.startsWith(MemoryStore.FILE + ".bad-") || name == MemoryStore.FILE + ".tmp"
}

/** The adapter: items rendered back into the old two-document text, so injection keeps working. Pure. */
object MemoryRender {
    fun doc(items: List<MemoryItem>, t: MemoryTarget): String {
        val ks = if (t == MemoryTarget.USER) listOf(MemoryItem.Kind.ABOUT, MemoryItem.Kind.PREF) else listOf(MemoryItem.Kind.FACT)
        return ks.flatMap { k -> items.filter { it.kind == k } }.joinToString("\n") { "- ${it.text}" }
    }
}
