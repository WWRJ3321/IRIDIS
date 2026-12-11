package com.iris.localai.v34

import com.iris.localai.data.Conversation
import com.iris.localai.data.ConversationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.4.3 第 1 包（3040301）：删除全部对话改回进回收站、去掉「关闭思考」、对话页顶栏放大、去掉胶囊下拉尖头、切换对话不叠消息。 */
class V3040301Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private fun res(dir: String) = root("app/src/main/res/$dir/strings.xml")

    // ---- 1 删除全部对话 → 回收站

    @Test fun deleteAllGoesToTrashAndRestores() = runBlocking<Unit> {
        val base = kotlin.io.path.createTempDirectory("v343").toFile(); val dir = File(base, "chats")
        val repo = ConversationRepository(dir, Dispatchers.Unconfined)
        repo.init()
        repo.save(Conversation(id = "old", title = "旧"))
        repo.delete("old") // 先前单条删除的仍在回收站
        repo.save(Conversation(id = "a", title = "A"))
        repo.save(Conversation(id = "b", title = "B"))
        repo.deleteAll(permanent = false)
        assertTrue(repo.summaries.value.isEmpty())
        assertEquals(setOf("old", "a", "b"), repo.trash.value.map { it.id }.toSet())
        assertTrue(File(base, "chats-trash/a.json").exists())
        // 恢复一个 → 回到列表；其余仍在回收站
        assertEquals("A", repo.restore("a")?.title)
        assertEquals(listOf("a"), repo.summaries.value.map { it.id })
        assertEquals(setOf("old", "b"), repo.trash.value.map { it.id }.toSet())
        repo.emptyTrash()
        assertTrue(repo.trash.value.isEmpty())
        base.deleteRecursively()
    }

    @Test fun storagePageUsesTrash() {
        val s = src("ui/settings/StoragePage.kt")
        assertTrue(s.contains("c.conversations.deleteAll(permanent = false)"))
        assertFalse(s.contains("deleteAll(permanent = true)"))
        assertFalse(s.contains("StrongWipeDialog"))
        assertTrue(s.contains("R.string.v343_wipe_title") && s.contains("R.string.v343_wipe_body, conversations.size") && s.contains("R.string.v343_wipe_go"))
        assertTrue(s.contains("subtitle = I18n.s(R.string.v343_wipe_sub)"))
    }

    // ---- 2 去掉「关闭思考」

    @Test fun noThinkOff() {
        assertFalse(src("ui/chat/MessageItem.kt").contains("LocalThinkOff"))
        assertFalse(src("ui/chat/ChatScreen.kt").contains("LocalThinkOff"))
        assertFalse(src("ui/chat/MessageItem.kt").contains("R.string.v342_think_off"))
    }

    // ---- 3 / 4 顶栏放大、去掉下拉尖头

    @Test fun topBar() {
        val t = src("ui/theme/Tokens.kt")
        assertTrue(t.contains("val topBarControl = 46.dp"))
        assertTrue(t.contains("val topBarIcon = 23.dp") && t.contains("val topBarAvatar = 32.dp"))
        assertTrue(t.contains("val pillTitle = TextStyle(fontSize = IrisFontSize.M"))
        val c = src("ui/chat/ChatScreen.kt")
        assertTrue(c.contains("height(IrisDimens.topBarHeight + 14.dp)"))
        // 3.6：AUTO_SPEAK 是第三个吃顶栏图标尺寸的圆按钮（菜单/新建对话/自动朗读）
        assertEquals(3, Regex("iconSize = IrisDimens.topBarIcon").findAll(c).count())
        assertTrue(c.contains(".onSizeChanged { topBarHeight = it.height }"))
        assertTrue(c.contains("top = with(density) { topBarHeight.toDp() } + 8.dp"))
        assertTrue(src("ui/components/Kit.kt").contains("modifier = Modifier.size(iconSize)"))
        val b = src("ui/chat/ChatTopBar.kt")
        assertFalse(b.contains("KeyboardArrowDown"))
        assertTrue(b.contains("CharacterAvatar(entry.avatar, entry.card.name, IrisDimens.topBarAvatar)"))
        // 只有对话页用这两个令牌
        for (f in listOf("ui/components/Kit.kt", "ui/components/Scaffold.kt", "ui/settings/StoragePage.kt")) {
            assertFalse(f, src(f).contains("IrisDimens.topBarControl"))
            assertFalse(f, src(f).contains("IrisType.pillTitle"))
        }
    }

    // ---- 5 切换对话

    @Test fun listStatePerConversation() {
        val c = src("ui/chat/ChatScreen.kt")
        assertTrue(c.contains("rememberSaveable(ui.conversation.id, saver = androidx.compose.foundation.lazy.LazyListState.Saver)"))
        assertTrue(c.contains("val atBottom by remember(listState) { derivedStateOf { !listState.canScrollForward } }"))
        assertTrue(c.contains("LaunchedEffect(streamingNow, reduce, listState)"))
        assertFalse(c.contains("rememberLazyListState()"))
    }

    // ---- 文案 / 版本

    @Test fun strings() {
        val keys = listOf("v343_wipe_sub", "v343_wipe_title", "v343_wipe_body", "v343_wipe_go", "v343_wipe_done", "b343_n1", "b343_n5")
        for (d in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")) {
            val x = res(d)
            for (k in keys) assertTrue("$d/$k", x.contains("name=\"$k\""))
        }
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3040301)
        val r = com.iris.localai.data.UpdateNotes.RELEASES.first { it.version == "3.4.3" }
        assertEquals(5, r.items.size)
        assertTrue(r.items.none { it.text.contains("未测试") || it.text.contains("LazyList") || it.text.contains("dp") })
        val ch = root("CHANGELOG.md")
        assertTrue(ch.contains("## 3.4.3")); assertTrue(ch.contains("3040301"))
    }
}
