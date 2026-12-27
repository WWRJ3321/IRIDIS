package com.iris.localai.v40

import com.iris.localai.agent.core.CallFormat
import com.iris.localai.agent.core.ToolCall
import com.iris.localai.agent.tools.MemoryToolKind
import com.iris.localai.agent.tools.memoryPreview
import com.iris.localai.memory.ItemsEdit
import com.iris.localai.memory.MemoryCommand
import com.iris.localai.memory.MemoryEpochRule
import com.iris.localai.memory.MemoryItem
import com.iris.localai.memory.MemoryItem.Kind
import com.iris.localai.memory.MemoryItem.Source
import com.iris.localai.memory.MemoryMerge
import com.iris.localai.memory.MemoryOps
import com.iris.localai.memory.MemoryRecall
import com.iris.localai.memory.MemoryStore
import com.iris.localai.memory.MemoryTurns
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** 4.0.0 Beta7 第9包（4000048）：记忆修复 A1–A6（审查报告 A 档）。 */
class V4000048MemoryTest {
    private fun item(text: String, kind: Kind = Kind.FACT, t: Long = 1) = MemoryItem(text = text, kind = kind, source = Source.USER, createdAt = t)
    private fun ok(r: ItemsEdit) = (r as? ItemsEdit.Ok) ?: throw AssertionError("expected Ok, got $r")
    private val root = listOf(File("."), File("..")).first { File(it, "app/src").isDirectory }
    private fun src(p: String) = File(root, "app/src/main/java/com/iris/localai/$p").readText()

    // ---- A1 槽位规则收紧 ----

    @Test fun a1BareZaiIsNotAnAddress() {
        for (t in listOf("我在减肥", "我在准备考研", "我在吃药", "我在一家外企上班", "我住院了")) assertNull(t, MemoryMerge.slot(t))
        val home = listOf(item("我住在香港", Kind.ABOUT))
        for (t in listOf("我在减肥", "我在准备考研", "我在吃药")) {
            val r = ok(MemoryOps.add(home, Kind.ABOUT, t, Source.USER, now = 5))
            assertEquals(t, listOf("我住在香港", t), r.items.map { it.text })
            assertNull(r.replaced)
        }
        // 真搬家仍然替换
        for (t in listOf("我搬到深圳了", "我住在深圳", "我搬去上海了", "我定居在东京")) assertEquals(t, "location", MemoryMerge.slot(t))
        assertEquals(listOf("我搬到深圳了"), ok(MemoryOps.add(home, Kind.ABOUT, "我搬到深圳了", Source.USER)).items.map { it.text })
    }

    @Test fun a1RulesMustMatchWhole() {
        val a = "以后回复我时先给结论"
        val b = "以后回复我时用中文"
        assertNotEquals(MemoryMerge.slot(a), MemoryMerge.slot(b))
        val r = ok(MemoryOps.add(listOf(item(a, Kind.PREF)), Kind.PREF, b, Source.USER))
        assertEquals(listOf(a, b), r.items.map { it.text })
        // 去掉开头语气词后整句相同 → 同一条（新的替换旧的）
        assertEquals(MemoryMerge.slot("以后用中文回答"), MemoryMerge.slot("以后都用中文回答"))
        assertEquals(listOf("以后都用中文回答"), ok(MemoryOps.add(listOf(item("以后用中文回答", Kind.PREF)), Kind.PREF, "以后都用中文回答", Source.USER)).items.map { it.text })
    }

    // ---- A2 按内容判类型 ----

    @Test fun a2KindByContent() {
        val cases = mapOf(
            "以后回答用英文" to Kind.PREF,
            "以后回答什么问题都用中文" to Kind.PREF,
            "我喜欢简短的回答" to Kind.PREF,
            "我叫小明" to Kind.ABOUT,
            "我住在香港" to Kind.ABOUT,
            "我对花生过敏" to Kind.ABOUT,
            "我吃素" to Kind.ABOUT,
            "I'm allergic to peanuts" to Kind.ABOUT,
            "always answer in English" to Kind.PREF,
            "公司 Wi-Fi 密码是 abc123" to Kind.FACT,
            "项目代号 IRIDIS" to Kind.FACT,
            "my cat is Mimi" to Kind.FACT,
            "下周三交报告" to Kind.FACT,
        )
        for ((t, k) in cases) assertEquals(t, k, MemoryCommand.kindOf(t))
        // memory 工具：没写 target 按内容判；写了照旧
        assertEquals(Kind.PREF, MemoryToolKind.kind(null, "我喜欢简短的回答"))
        assertEquals(Kind.PREF, MemoryToolKind.kind("", "以后先给结论"))
        assertEquals(Kind.FACT, MemoryToolKind.kind(null, "项目代号 IRIDIS"))
        assertEquals(Kind.FACT, MemoryToolKind.kind("memory", "我喜欢简短的回答"))
        assertEquals(Kind.ABOUT, MemoryToolKind.kind("user", "我是做安卓的"))
        // 「记住：」走按内容判（不再固定 MemoryTarget.MEMORY）
        val vm = src("ui/chat/ChatViewModel.kt")
        val body = vm.substringAfter("internal fun rememberCommand(").substringBefore("\n    }\n")
        assertTrue(body.contains("MemoryCommand.kindOf(entry)"))
        assertFalse(body.contains("saveMemory(fact, MemoryTarget.MEMORY)"))
    }

    @Test fun a2ConfirmTextByKind() {
        val okR = ItemsEdit.Ok(emptyList(), "added")
        val always = MemoryCommand.userMessage(okR, "我叫小明", Kind.ABOUT)
        assertTrue(always, always.contains("我叫小明") && always.contains("每次对话"))
        assertEquals(always, MemoryCommand.userMessage(okR, "我叫小明", Kind.PREF))
        val related = MemoryCommand.userMessage(okR, "密码是 1", Kind.FACT)
        assertTrue(related, related.contains("相关话题"))
        assertNotEquals(always.substringAfter("（"), related.substringAfter("（"))
        assertTrue(MemoryCommand.userMessage(ItemsEdit.Ok(emptyList(), "r", replaced = "旧"), "新", Kind.FACT).contains("已更新"))
    }

    // ---- A3 更详细的新说法 = 更新 ----

    @Test fun a3MoreDetailedUpdates() {
        val old = item("我住在北京", Kind.ABOUT)
        assertTrue(MemoryMerge.moreDetailed("我住在北京", "我住在北京朝阳区"))
        assertFalse(MemoryMerge.moreDetailed("我住在北京朝阳区", "我住在北京"))
        assertFalse(MemoryMerge.moreDetailed("我住在北京", "我住在北京。"))
        assertFalse(MemoryMerge.moreDetailed("我喜欢猫", "我不喜欢猫"))
        val m = MemoryMerge.merge(listOf(old), item("我住在北京朝阳区", Kind.FACT, 9), now = 9)
        assertTrue(m is MemoryMerge.Replaced)
        val one = m.items.single()
        assertEquals("我住在北京朝阳区", one.text)
        assertEquals(old.id, one.id)
        assertEquals(Kind.ABOUT, one.kind) // 常驻的不因按事实存而降级
        val r = ok(MemoryOps.add(listOf(item("我有一个女儿", Kind.ABOUT)), Kind.ABOUT, "我有一个女儿叫小美，5 岁", Source.USER))
        assertEquals("我有一个女儿", r.replaced)
        assertEquals(listOf("我有一个女儿叫小美，5 岁"), r.items.map { it.text })
        // 同样的话仍是「已经记过了」；更短的旧说法不当作重复（可再提议）
        assertTrue(MemoryOps.add(listOf(old), Kind.ABOUT, "住在北京", Source.USER) is ItemsEdit.Err)
        assertTrue(MemoryMerge.isDup(listOf(old), "我住在北京"))
        assertFalse(MemoryMerge.isDup(listOf(old), "我住在北京朝阳区"))
    }

    // ---- A4 记忆块只留最近 2 轮、跨轮去重、每轮最多 3 条 ----

    @Test fun a4KeptTurnsAndDedupe() {
        val blocks = mapOf("u1" to "【相关记忆】\n- 甲\n（相关记忆）", "u2" to "", "u3" to "【相关记忆】\n- 乙\n- 丙", "u4" to "【相关记忆】\n- 丁")
        assertEquals(setOf("u3", "u4"), MemoryTurns.kept(listOf("u1", "u2", "u3", "u4"), blocks).keys)
        assertEquals(setOf("u3"), MemoryTurns.kept(listOf("u1", "u2", "u3"), blocks).keys) // 空块不算
        assertEquals(setOf("乙", "丙"), MemoryTurns.exclude(listOf("u1", "u2", "u3", "u4"), blocks, "u4"))
        assertEquals(emptySet<String>(), MemoryTurns.exclude(listOf("u4"), blocks, "u4"))
        assertEquals(3, MemoryRecall.MAX_FACTS)
        val facts = (1..6).map { item("项目 IRIDIS 第${it}条约定 内容$it", t = it.toLong()) }
        val b = MemoryRecall.turnBlock(facts, "IRIDIS 项目约定", 2000)
        assertEquals(3, MemoryTurns.texts(b).size)
        val again = MemoryRecall.turnBlock(facts, "IRIDIS 项目约定", 2000, MemoryTurns.texts(b).toSet())
        assertTrue(MemoryTurns.texts(again).none { it in MemoryTurns.texts(b) })
        // ChatViewModel 只把保留的块贴进提示
        assertTrue(src("ui/chat/ChatViewModel.kt").contains("MemoryTurns.kept("))
        assertTrue(src("ui/chat/ChatViewModelMemory.kt").contains("MemoryTurns.exclude("))
    }

    // ---- A5 事实召回覆盖度门槛 ----

    @Test fun a5CoverageGate() {
        val phone = item("我的手机号是13800000000")
        assertEquals("", MemoryRecall.turnBlock(listOf(phone), "手机怎么截图", 500))
        assertTrue(MemoryRecall.turnBlock(listOf(phone), "我的手机号是多少", 500).contains("13800000000"))
        assertFalse(MemoryRecall.covers("我的手机号是13800000000", "手机怎么截图"))
        // 短问题、英文整词照样能召回
        assertTrue(MemoryRecall.turnBlock(listOf(item("我住在九龙")), "我住哪", 500).contains("九龙"))
        assertTrue(MemoryRecall.turnBlock(listOf(item("项目代号 IRIDIS")), "IRIDIS 是什么", 500).contains("IRIDIS"))
        assertEquals("", MemoryRecall.turnBlock(listOf(item("养了一只猫叫豆豆")), "今天天气怎么样", 500))
    }

    // ---- A6 删改关于你 / 偏好 → 快照作废；清空删残留 ----

    @Test fun a6FixedChangeAndClear() {
        val dir = Files.createTempDirectory("mem48").toFile()
        val s = MemoryStore(dir)
        ok(s.add("我叫小明", Kind.ABOUT, Source.USER))
        ok(s.add("项目代号 IRIDIS", Kind.FACT, Source.USER))
        assertFalse(s.consumeFixedChange()) // 只新增不算
        s.delete(s.items().first { it.kind == Kind.FACT }.id)
        assertFalse(s.consumeFixedChange()) // 删事实不影响快照
        val about = s.items().single()
        ok(s.update(about.id, "我叫阿明", Kind.ABOUT))
        assertTrue(s.consumeFixedChange())
        assertFalse(s.consumeFixedChange()) // 读一次清零
        s.delete(about.id)
        assertTrue(s.consumeFixedChange())
        // 「记住：」更新了一条关于你（A3）也算改
        ok(s.add("我住在北京", Kind.ABOUT, Source.USER)); s.consumeFixedChange()
        ok(s.add("我住在北京朝阳区", Kind.ABOUT, Source.USER))
        assertTrue(s.consumeFixedChange())

        for (n in listOf("USER.md.bak", "MEMORY.md.bak", "memory.json.bad-123", "memory.json.tmp", "别的.txt")) File(dir, n).writeText("x")
        s.clear()
        assertEquals(setOf("memory.json", "别的.txt"), dir.list()!!.toSet())
        assertTrue(s.items().isEmpty())
        dir.deleteRecursively()

        assertTrue(MemoryEpochRule.stale(listOf(item("a", Kind.PREF)), emptyList()))
        assertFalse(MemoryEpochRule.stale(listOf(item("a", Kind.FACT)), emptyList()))
        val p = item("a", Kind.PREF)
        assertFalse(MemoryEpochRule.stale(listOf(p), listOf(p, item("b", Kind.ABOUT))))
        assertTrue(MemoryEpochRule.stale(listOf(p), listOf(p.copy(kind = Kind.FACT))))
        // App 在记忆变化时据此让快照作废（epoch + 1）
        val mc = src("agent/core/AgentSettings.kt").substringAfter("fun memoryChanged()").substringBefore("\n    }\n")
        assertTrue(mc.contains("consumeFixedChange()") && mc.contains("epoch = it.epoch + 1"))
    }

    // ---- A10 智能体记忆确认框 ----

    @Test fun a10PreviewHasNoFileNames() {
        fun call(vararg kv: Pair<String, String>) = ToolCall("memory", buildJsonObject { kv.forEach { (k, v) -> put(k, JsonPrimitive(v)) } }, CallFormat.FENCED)
        val add = memoryPreview(call("action" to "add", "target" to "user", "content" to "我喜欢猫"))
        assertTrue(add, add.contains("关于你") && add.contains("内容：我喜欢猫"))
        val guess = memoryPreview(call("action" to "add", "content" to "项目代号 IRIDIS"))
        assertTrue(guess, guess.contains("记住的事"))
        val edit = memoryPreview(call("action" to "replace", "target" to "memory", "old" to "旧", "content" to "新"))
        assertTrue(edit, edit.contains("原条目：旧") && edit.contains("记住的事"))
        val bad = memoryPreview(call("action" to "remove", "target" to "xyz", "old" to "a"))
        assertTrue(bad, bad.contains("目标无效"))
        for (t in listOf(add, guess, edit, bad)) assertFalse(t, t.contains(".md"))
    }
}
