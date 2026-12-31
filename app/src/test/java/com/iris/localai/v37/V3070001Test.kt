package com.iris.localai.v37

import com.iris.localai.agent.core.AgentStep
import com.iris.localai.data.AppSettings
import com.iris.localai.data.Attachment
import com.iris.localai.data.AttachmentKind
import com.iris.localai.data.ChatFiles
import com.iris.localai.data.ChatMessage
import com.iris.localai.data.Conversation
import com.iris.localai.data.HomeItem
import com.iris.localai.data.HomeLayout
import com.iris.localai.data.MessageVersion
import com.iris.localai.data.ModelOverrides
import com.iris.localai.data.RemoteNotice
import com.iris.localai.data.Role
import com.iris.localai.data.SemanticPad
import com.iris.localai.data.ThermalSlider
import com.iris.localai.data.TopZones
import com.iris.localai.data.UpdateCheck
import com.iris.localai.data.UpdateNotes
import com.iris.localai.ui.tour.TourId
import com.iris.localai.ui.tour.TourLogic
import com.iris.localai.ui.tour.TourSteps
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.7.0（3070001）：App 内更新（资产匹配 / SHA256SUMS / 签名证书 / 镜像 / 远程公告）、二维语义控制板、主页顶栏三区、
 * 聊天文件管理、新手引导补新增步骤、发热只留两根滑块（最右 = 无限制，「过热暂停」删除）。
 */
class V3070001Test {
    private fun file(rel: String) = File(rel).let { if (it.exists()) it else File("app/$rel") }
    private fun src(rel: String) = file("src/main/java/com/iris/localai/$rel").readText()
    private fun res(rel: String) = file("src/main/res/$rel").readText()
    private val LANGS = listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es")

    // ---------------- 1. App 内更新 ----------------

    private val releaseJson = """
        {"tag_name":"v3.7.0","html_url":"https://github.com/WWRJ3321/IRIDIS/releases/tag/v3.7.0","draft":false,"prerelease":false,
         "body":"## 3.7.0\r\n\r\n- **App 内更新**\n- ![img](https://x/y.png)\n<!-- note -->\n- [链接](https://example.com)",
         "assets":[
          {"name":"IRIDIS-3.7.0.apk","size":73000000,"browser_download_url":"https://github.com/WWRJ3321/IRIDIS/releases/download/v3.7.0/IRIDIS-3.7.0.apk","digest":"sha256:${"a".repeat(64)}"},
          {"name":"IRIDIS-3.7.0-compat.apk","size":86000000,"browser_download_url":"https://github.com/WWRJ3321/IRIDIS/releases/download/v3.7.0/IRIDIS-3.7.0-compat.apk"},
          {"name":"IRIDIS-3.7.0-source.zip","size":1000,"browser_download_url":"https://github.com/x/source.zip"},
          {"name":"SHA256SUMS.txt","size":200,"browser_download_url":"https://github.com/WWRJ3321/IRIDIS/releases/download/v3.7.0/SHA256SUMS.txt"},
          {"name":"evil.apk","size":10,"browser_download_url":"http://insecure/evil.apk"}
         ]}
    """.trimIndent()

    @Test fun releaseAssetsAndVariant() {
        val r = UpdateCheck.parse(releaseJson)!!
        assertEquals("3.7.0", r.version)
        assertEquals(4, r.assets.size) // http:// 的丢掉
        assertTrue(UpdateCheck.judge(r, "3.6.7-full") is UpdateCheck.Result.Newer)
        // 普通版挑不带 compat / legacy 的 apk；兼容版挑带的；源码包、SHA256SUMS 不算
        assertEquals("IRIDIS-3.7.0.apk", UpdateCheck.pickAsset(r.assets, compat = false)!!.name)
        assertEquals("IRIDIS-3.7.0-compat.apk", UpdateCheck.pickAsset(r.assets, compat = true)!!.name)
        val legacy = listOf(UpdateCheck.Asset("IRIDIS-2.5.0-legacy.apk", "https://g/l.apk", 5), UpdateCheck.Asset("IRIDIS-2.5.0.apk", "https://g/a.apk", 5))
        assertEquals("IRIDIS-2.5.0-legacy.apk", UpdateCheck.pickAsset(legacy, true)!!.name)
        assertEquals("IRIDIS-2.5.0.apk", UpdateCheck.pickAsset(legacy, false)!!.name)
        // 兼容版本机但 Release 只有普通包 → 不给装（打开发布页）
        assertNull(UpdateCheck.pickAsset(listOf(UpdateCheck.Asset("IRIDIS-3.5.6.apk", "https://g/a.apk", 5)), true))
        assertNull(UpdateCheck.pickAsset(listOf(UpdateCheck.Asset("IRIDIS-3.7.0-debug.apk", "https://g/a.apk", 5)), false))
        assertFalse(UpdateCheck.isCompatAsset("IRIDIS-3.7.0.apk"))
        // 老格式（没有 assets / body）照常解析
        assertTrue(UpdateCheck.parse("""{"tag_name":"v3.3.1"}""")!!.assets.isEmpty())
    }

    @Test fun checksumsAndCertificate() {
        val sums = UpdateCheck.parseSums(
            "0b9d7d1bc4ae62b7730abfcc847b521171d60f003290ed16427b87e2d57a1d6e  IRIDIS-3.7.0.apk\n" +
                "1F83CDDA0C1DF297D07E7FD636E69F3A6D0A245AF34C2C1E57CA0C1B4304FD67 *IRIDIS-3.7.0-compat.apk\nbad line\n",
        )
        assertEquals("0b9d7d1bc4ae62b7730abfcc847b521171d60f003290ed16427b87e2d57a1d6e", sums["IRIDIS-3.7.0.apk"])
        assertEquals("1f83cdda0c1df297d07e7fd636e69f3a6d0a245af34c2c1e57ca0c1b4304fd67", sums["IRIDIS-3.7.0-compat.apk"])
        val r = UpdateCheck.parse(releaseJson)!!
        assertEquals("SHA256SUMS.txt", UpdateCheck.sumsAsset(r.assets)!!.name)
        val full = UpdateCheck.pickAsset(r.assets, false)!!
        // SHA256SUMS 优先，其次 GitHub digest，都没有 = null（只靠证书）
        assertEquals(sums["IRIDIS-3.7.0.apk"], UpdateCheck.expectedSha(full, sums))
        assertEquals("a".repeat(64), UpdateCheck.expectedSha(full, emptyMap()))
        assertNull(UpdateCheck.expectedSha(UpdateCheck.pickAsset(r.assets, true)!!, emptyMap()))
        assertNull(UpdateCheck.digestSha("md5:abc"))
        // 证书：完整指纹 54219777…3ea4（keystore 取的值），带冒号 / 大写也认；别的证书、空、混了别的证书都不认
        assertTrue(UpdateCheck.CERT_SHA256.startsWith("54219777") && UpdateCheck.CERT_SHA256.endsWith("3ea4") && UpdateCheck.CERT_SHA256.length == 64)
        assertTrue(UpdateCheck.certOk(listOf("54:21:97:77:AC:78:83:FE:A4:EC:70:F2:B9:E3:8A:FD:70:F0:7C:71:B8:68:EB:90:CF:8A:CC:87:3E:8A:3E:A4")))
        assertFalse(UpdateCheck.certOk(emptyList()))
        assertFalse(UpdateCheck.certOk(listOf("0".repeat(64))))
        assertFalse(UpdateCheck.certOk(listOf(UpdateCheck.CERT_SHA256, "1".repeat(64))))
    }

    @Test fun mirrorAndNotes() {
        val gh = "https://github.com/WWRJ3321/IRIDIS/releases/download/v3.7.0/IRIDIS-3.7.0.apk"
        assertEquals(listOf(gh), UpdateCheck.downloadUrls("", gh)) // 默认只用 GitHub
        assertEquals(listOf("https://m.example/$gh", gh), UpdateCheck.downloadUrls("https://m.example/", gh))
        assertEquals("https://m.example/get?u=$gh", UpdateCheck.mirrorUrl("https://m.example/get?u={url}", gh))
        assertNull(UpdateCheck.mirrorUrl("http://m.example/", gh))
        assertNull(UpdateCheck.mirrorUrl("https://a b/", gh))
        assertTrue(UpdateCheck.mirrorValid("")); assertFalse(UpdateCheck.mirrorValid("ftp://x"))
        assertEquals("", AppSettings().updateMirror)
        // App 里不写死任何第三方镜像
        val code = src("data/UpdateCheck.kt") + src("data/AppUpdater.kt") + src("data/RemoteNotice.kt") + src("ui/settings/UpdateUi.kt")
        for (bad in listOf("ghproxy", "ghfast", "gh-proxy", "mirror.ghproxy", "fastgit", "kkgithub", "jsdelivr")) assertFalse(bad, code.contains(bad, ignoreCase = true))
        // 发布说明转纯文本
        val n = UpdateCheck.notesText(UpdateCheck.parse(releaseJson)!!.body)
        assertFalse(n.contains("##") || n.contains("**") || n.contains("![") || n.contains("<!--"))
        assertTrue(n.contains("App 内更新") && n.contains("链接"))
        assertTrue(UpdateCheck.notesText("x".repeat(5000)).length <= 3001)
    }

    @Test fun updaterWiring() {
        val man = file("src/main/AndroidManifest.xml").readText()
        assertTrue(man.contains("android.permission.REQUEST_INSTALL_PACKAGES"))
        assertTrue(man.contains(".data.UpdateCancelReceiver") && man.contains("android:exported=\"false\" />"))
        val paths = res("xml/shared_paths.xml")
        assertTrue(paths.contains("<files-path name=\"updates\" path=\"updates/\" />"))
        assertTrue(paths.contains("<files-path name=\"attachments\" path=\"attachments/\" />"))
        val up = src("data/AppUpdater.kt")
        assertTrue(up.contains("HttpDownload.fetchOnce(url, target, asset.size, sha)")) // .part 续传 + sha
        assertTrue(up.contains("GET_SIGNING_CERTIFICATES") && up.contains("UpdateCheck.certOk(prints)"))
        assertTrue(up.contains("info.packageName != ctx.packageName") && up.contains("info.longVersionCode <= current"))
        assertTrue(up.contains("canRequestPackageInstalls()") && up.contains("ACTION_MANAGE_UNKNOWN_APP_SOURCES"))
        assertTrue(up.contains("application/vnd.android.package-archive") && up.contains("FileProvider.getUriForFile"))
        // 不合格就删
        assertTrue(up.contains("target.delete(); fail(ctx, rel.version, bad)"))
        // 不执行下载来的代码
        for (bad in listOf("DexClassLoader", "PathClassLoader", "loadClass(", "System.load(")) assertFalse(bad, up.contains(bad) || src("data/RemoteNotice.kt").contains(bad))
        val ui = src("ui/settings/UpdateUi.kt")
        assertTrue(ui.contains("UpdateCheck.notesText(rel.body)") && ui.contains("AppUpdater.start(ctx, rel, mirror)") && ui.contains("AppUpdater.cancel()"))
    }

    @Test fun remoteNotices() {
        assertTrue(RemoteNotice.URL.startsWith("https://raw.githubusercontent.com/WWRJ3321/IRIDIS/main/docs/remote.json"))
        val body = """
            {"version":1,"announcements":[
              {"id":"a","title":{"zh":"标题","en":"Title","zh-TW":"標題"},"body":"正文","url":"https://example.com/x"},
              {"id":"b","title":"仅 3.8","minVersion":"3.8.0"},
              {"id":"c","title":"过期","until":"2026-01-01"},
              {"id":"","title":"没 id"},
              {"id":"d","title":"坏链接","url":"javascript:alert(1)"}
            ]}
        """.trimIndent()
        val list = RemoteNotice.parse(body)
        assertEquals(listOf("a", "b", "c", "d"), list.map { it.id })
        assertEquals("Title", list[0].title("en")); assertEquals("標題", list[0].title("zh-TW")); assertEquals("标题", list[0].title("zh"))
        assertEquals("Title", list[0].title("ja")) // 没有的语言退英文
        assertEquals("正文", list[0].body("de"))
        assertNull(list[3].url)
        val now = java.time.LocalDate.of(2026, 12, 16).toEpochDay() * 86_400_000L
        assertEquals("a", RemoteNotice.next(list, emptySet(), "3.7.0", now)!!.id)
        // 看过 a → 下一条适用的是 d（b 版本不够、c 过期）
        assertEquals("d", RemoteNotice.next(list, setOf("a"), "3.7.0", now)!!.id)
        assertTrue(RemoteNotice.applies(list[1], "3.8.0", now))
        assertNull(RemoteNotice.next(list, setOf("a", "d"), "3.7.0", now))
        // 拉不到 / 坏 JSON → 空，不出错
        assertTrue(RemoteNotice.parse("404: Not Found").isEmpty())
        assertTrue(RemoteNotice.parse("{}").isEmpty())
        assertTrue(AppSettings().noticesSeen.isEmpty())
    }

    // ---------------- 2. 二维语义控制板 ----------------

    @Test fun padCenterIsDefault() {
        val d = AppSettings()
        assertEquals(SemanticPad.of(d), SemanticPad.CENTER)
        assertEquals(SemanticPad.Point(0f, 0f), SemanticPad.invert(SemanticPad.of(d)))
        // 中心附近吸到正中
        assertEquals(SemanticPad.Point(0f, 0f), SemanticPad.snap(0.03f, -0.04f))
    }

    @Test fun padMonotoneAndRanges() {
        var last: SemanticPad.Params? = null
        for (i in -10..10) {
            val p = SemanticPad.raw(i / 10f, 0f)
            last?.let { l ->
                assertTrue(p.temperature >= l.temperature && p.topP >= l.topP && p.topK >= l.topK && p.minP <= l.minP)
            }
            last = p
        }
        last = null
        for (i in -10..10) {
            val p = SemanticPad.raw(0f, i / 10f)
            last?.let { l -> assertTrue(p.repeatPenalty >= l.repeatPenalty && p.repeatLastN >= l.repeatLastN && p.presencePenalty >= l.presencePenalty) }
            last = p
        }
        // 角上的值在各滑块范围内
        for (x in listOf(-1f, 1f)) for (y in listOf(-1f, 1f)) {
            val p = SemanticPad.raw(x, y)
            assertTrue(p.temperature in 0f..2f && p.topP in 0.05f..1f && p.topK in 0..100 && p.minP in 0f..0.3f)
            assertTrue(p.repeatPenalty in 1f..1.5f && p.repeatLastN in 0..512 && p.repeatLastN % 16 == 0 && p.presencePenalty in -2f..2f)
        }
        assertEquals(0.2f, SemanticPad.raw(-1f, 0f).temperature, 1e-6f)
        assertEquals(1.3f, SemanticPad.raw(1f, 0f).temperature, 1e-6f)
        assertEquals(1.3f, SemanticPad.raw(0f, 1f).repeatPenalty, 1e-6f)
    }

    @Test fun padRoundTripAndCustom() {
        // 任意落点：吸附后的参数能反算回同一点
        var n = 0
        for (i in -20..20) for (j in -20..20) {
            val (pt, p) = SemanticPad.map(i / 20f + 0.013f, j / 20f - 0.007f)
            val back = SemanticPad.invert(p)
            assertNotNull("($i,$j) $p", back)
            assertEquals(pt.x, back!!.x, 1e-3f); assertEquals(pt.y, back.y, 1e-3f)
            assertEquals(p, SemanticPad.raw(back.x, back.y))
            n++
        }
        assertEquals(41 * 41, n)
        // 手动改过一项 → 自定义
        val p = SemanticPad.map(0.4f, 0.3f).second
        assertNull(SemanticPad.invert(p.copy(topK = p.topK + 7)))
        assertNull(SemanticPad.invert(p.copy(minP = p.minP + 0.05f)))
        assertNull(SemanticPad.invert(p.copy(temperature = 1.9f)))
        // 单模型：引擎没有的项不参与反算、也不写
        val mask = SemanticPad.Mask(minP = false, presence = false)
        assertNotNull(SemanticPad.invert(p.copy(minP = 0.3f, presencePenalty = -1f), mask))
        assertEquals(5, mask.count); assertEquals(7, SemanticPad.Mask().count)
        val o = SemanticPad.apply(ModelOverrides(minP = 0.2f), p, mask)
        assertEquals(0.2f, o.minP); assertNull(o.presencePenalty); assertEquals(p.temperature, o.temperature)
        // 3.7.3：全局只写温度 / Top-P / Top-K / 重复惩罚，Min-P / 窗口 / Presence 保持默认
        val s = SemanticPad.apply(AppSettings(), p)
        assertEquals(p.copy(minP = AppSettings().minP, repeatLastN = AppSettings().repeatLastN, presencePenalty = AppSettings().presencePenalty), SemanticPad.of(s))
        assertEquals(AppSettings().frequencyPenalty, s.frequencyPenalty)
        // 屏幕坐标：上 = 强防重复（y = +1），右 = 发散
        assertEquals(SemanticPad.Point(1f, 1f), SemanticPad.fromPx(300f, 0f, 300f, 300f))
        assertEquals(SemanticPad.Point(-1f, -1f), SemanticPad.fromPx(0f, 300f, 300f, 300f))
        assertEquals(150f to 150f, SemanticPad.toPx(SemanticPad.Point(0f, 0f), 300f, 300f))
    }

    @Test fun padWiring() {
        val gen = src("ui/settings/SettingsScreens.kt")
        assertTrue(gen.contains("SemanticPadCard(com.iris.localai.data.SemanticPad.of(s)"))
        assertTrue(gen.contains("AdvancedFold(\"sampling\"")) // 逐项滑块仍在「高级」
        assertTrue(src("ui/models/ModelConfigSheet.kt").contains("SemanticPad.apply(it, p, padMask)"))
        val ui = src("ui/settings/SemanticPadUi.kt")
        assertTrue(ui.contains("onDoubleTap") && ui.contains("R.string.b370_pad_custom") && ui.contains("aspectRatio(1f / PAD_HEIGHT_RATIO)")) // 3070002 板改扁
    }

    // ---------------- 3. 主页顶栏三区 ----------------

    @Test fun layoutCenterZone() {
        val d = HomeLayout.DEFAULT
        assertTrue(d.center(HomeLayout.Row.TOP).isEmpty())
        // 老布局（v2）读回来中区空；没用中区仍写 v2
        val old = d.move(HomeItem.CHARACTER, HomeLayout.Row.TOP, true, 0)
        assertTrue(old.encode().startsWith("v2|"))
        assertEquals(old, HomeLayout.parse(old.encode()))
        assertTrue(HomeLayout.parse("v2|TOP:MENU.MODEL/CHARACTER.NEW_CHAT|UPPER:AGENT.SKILLS.THINK/|LOWER:/VOICE").center(HomeLayout.Row.TOP).isEmpty())
        // 拖到中区
        val c = d.move(HomeItem.MODEL, HomeLayout.Row.TOP, HomeLayout.Zone.CENTER, 0)
        assertEquals(listOf(HomeItem.MODEL), c.center(HomeLayout.Row.TOP))
        assertEquals(listOf(HomeItem.MENU, HomeItem.CHARACTER), c.start(HomeLayout.Row.TOP))
        assertEquals(HomeLayout.Place(HomeLayout.Row.TOP, false, 0, HomeLayout.Zone.CENTER), c.placeOf(HomeItem.MODEL))
        assertTrue(c.encode().startsWith("v3|"))
        assertEquals(c, HomeLayout.parse(c.encode()))
        assertFalse(c.isDefault)
        val c2 = c.move(HomeItem.CHARACTER, HomeLayout.Row.TOP, HomeLayout.Zone.CENTER, 1)
        assertEquals(listOf(HomeItem.MODEL, HomeItem.CHARACTER), c2.center(HomeLayout.Row.TOP))
        // 拖回左区，中区空了 → 又写 v2
        val back = c.move(HomeItem.MODEL, HomeLayout.Row.TOP, HomeLayout.Zone.START, 1)
        assertTrue(back.isDefault)
        // 输入框排没有中区
        assertSame(d, d.move(HomeItem.AGENT, HomeLayout.Row.UPPER, HomeLayout.Zone.CENTER, 0))
        // 坏的 v3：输入框排写了中区 → 并到右边；重复的丢掉，缺的补回
        val bad = HomeLayout.parse("v3|TOP:MENU/MODEL/NEW_CHAT|UPPER:AGENT/THINK/|LOWER://VOICE")
        assertTrue(bad.center(HomeLayout.Row.UPPER).isEmpty())
        assertTrue(HomeItem.THINK in bad.end(HomeLayout.Row.UPPER))
        assertEquals(HomeItem.entries.filter { !it.retired }.toSet(), HomeLayout.Row.entries.flatMap { bad.start(it) + bad.center(it) + bad.end(it) }.toSet())
    }

    @Test fun topZonesGeometry() {
        // 中区正中；右区 100 宽时不压右区
        assertEquals(450, TopZones.centerX(1000, 100, 100, 8, true, true))
        assertEquals(350, TopZones.centerX(1000, 300, 100, 8, true, true))
        assertEquals(1000 - 400 - 8 - 300, TopZones.centerX(1000, 300, 400, 8, true, true))
        assertEquals(442, TopZones.startMax(1000, 450, 100, 8, true, true))
        assertEquals(892, TopZones.startMax(1000, 1000, 100, 8, false, true)) // 没中区 = 3.6 的样子
        assertEquals(1000, TopZones.startMax(1000, 1000, 0, 8, false, false))
        // 拖动落区：最近的区；空白处一样近时中区优先
        assertEquals(HomeLayout.Zone.START, TopZones.nearest(50f, 0f..200f, 480f..520f, 900f..1000f))
        assertEquals(HomeLayout.Zone.CENTER, TopZones.nearest(400f, 0f..200f, 480f..520f, 900f..1000f))
        assertEquals(HomeLayout.Zone.END, TopZones.nearest(800f, 0f..200f, 480f..520f, 900f..1000f))
        assertEquals(HomeLayout.Zone.START, TopZones.nearest(400f, 0f..200f, null, 900f..1000f))
        val chat = src("ui/chat/ChatScreen.kt")
        assertTrue(chat.contains("TopBarZones(") && chat.contains("homeLayout.center(HomeLayout.Row.TOP)"))
        val page = src("ui/settings/LayoutPage.kt")
        assertTrue(page.contains("TopEditRow(shown, dragging") && page.contains("TopZones.nearest(") && page.contains("R.string.b370_layout_center"))
    }

    // ---------------- 4. 聊天文件管理 ----------------

    @Test fun chatFilesCollect() {
        val att = Attachment("a.jpg", "/data/files/attachments/1-a.jpg", "image/jpeg", 10, AttachmentKind.IMAGE)
        val doc = Attachment("r.pdf", "/data/files/attachments/2-r.pdf", "application/pdf", 10, AttachmentKind.FILE)
        val aud = Attachment("v.m4a", "/data/files/attachments/3-v.m4a", null, 10, AttachmentKind.AUDIO)
        val old = Attachment("old.png", "/data/files/attachments/0-old.png", null, 10, AttachmentKind.IMAGE)
        val conv = Conversation(messages = listOf(
            ChatMessage(id = "u1", role = Role.USER, content = "hi", createdAt = 1, attachments = listOf(att, doc),
                versions = listOf(MessageVersion(attachments = listOf(old)), MessageVersion())),
            ChatMessage(id = "a1", role = Role.ASSISTANT, content = "见 ![图](out/chart.png) 和 ![网](https://x/y.png)", createdAt = 2,
                agentSteps = listOf(
                    AgentStep(tool = "write_file", args = "{\"path\":\"notes/plan.md\",\"content\":\"x\"}"),
                    AgentStep(tool = "generate_image", args = "{\"prompt\":\"cat\"}", images = listOf("images/cat.png")),
                    AgentStep(tool = "read_file", args = "{\"path\":\"notes/plan.md\"}"),
                    AgentStep(tool = "move_file", args = "{\"from\":\"a.txt\",\"to\":\"done/a.txt\"}"),
                )),
            ChatMessage(id = "u2", role = Role.USER, content = "again", createdAt = 3, attachments = listOf(att, aud)),
        ))
        val refs = ChatFiles.collect(conv)
        val paths = refs.map { it.path }
        assertEquals(paths.distinct(), paths) // 同一文件只列一次
        assertTrue(paths.containsAll(listOf(att.path, doc.path, old.path, aud.path, "notes/plan.md", "images/cat.png", "out/chart.png", "done/a.txt")))
        assertFalse(paths.any { it.startsWith("https://") })
        assertEquals(8, refs.size) // read_file 读的不算生成
        assertEquals(ChatFiles.Origin.SENT, refs.first { it.path == att.path }.origin)
        assertEquals("u1", refs.first { it.path == att.path }.messageId)
        assertEquals(ChatFiles.Group.WORKSPACE, refs.first { it.path == "notes/plan.md" }.group)
        assertEquals(ChatFiles.Group.IMAGE, refs.first { it.path == "images/cat.png" }.group)
        assertEquals(ChatFiles.Group.MEDIA, refs.first { it.path == aud.path }.group)
        assertEquals(ChatFiles.Group.DOC, refs.first { it.path == doc.path }.group)
        assertEquals(listOf(ChatFiles.Group.IMAGE, ChatFiles.Group.MEDIA, ChatFiles.Group.DOC, ChatFiles.Group.WORKSPACE), ChatFiles.grouped(refs).map { it.first })
        assertTrue(ChatFiles.collect(Conversation()).isEmpty())
        assertNull(ChatFiles.writtenPath("write_file", "not json"))
        assertFalse(ChatFiles.isLocalRef("data:image/png;base64,xx")); assertTrue(ChatFiles.isLocalRef("file:///sdcard/a.png"))
    }

    @Test fun chatFilesWiring() {
        val logic = src("ui/chat/MenuCapsuleLogic.kt")
        assertTrue(logic.contains("Entry(Kind.CHAT_FILES, enabled = hasCurrent)"))
        val chat = src("ui/chat/ChatScreen.kt")
        assertTrue(chat.contains("MenuCapsule.Kind.CHAT_FILES -> capsuleFiles = true") && chat.contains("ChatFilesSheet(ui.conversation"))
        val ui = src("ui/chat/ChatFilesSheet.kt")
        // 删除要确认；分享 / 打开走 FileProvider；不改聊天记录
        assertTrue(ui.contains("ConfirmDialog(") && ui.contains("R.string.b370_files_del_msg"))
        assertTrue(ui.contains("FileProvider.getUriForFile") && ui.contains("Intent.ACTION_SEND") && ui.contains("Intent.ACTION_VIEW"))
        assertFalse(ui.contains("vm.") || ui.contains("ConversationRepository") || ui.contains(".save("))
    }

    // ---------------- 5. 新手引导 ----------------

    @Test fun tourNewSteps() {
        val ids = TourSteps.NEW_370.map { it.id }
        assertEquals(setOf(TourId.COMPOSER_TOOLS, TourId.SOLAR, TourId.SEMANTIC_PAD, TourId.CHAT_FILES, TourId.APP_UPDATE), ids.toSet())
        assertEquals(5, ids.size)
        val all = TourSteps.ALL.map { it.id }
        assertTrue(all.containsAll(ids))
        assertEquals(all.indexOf(TourId.REPLAY) - 1, all.indexOf(TourId.LAYOUT))
        // 全新 → 完整；看过旧的 → 只补新增；都看过 → 不放；欢迎页没过 → 不放
        assertEquals(TourLogic.Mode.FULL, TourLogic.mode(true, tourDone = false, tour370Done = false))
        assertEquals(TourLogic.Mode.NEW_ONLY, TourLogic.mode(true, tourDone = true, tour370Done = false))
        assertEquals(TourLogic.Mode.NONE, TourLogic.mode(true, tourDone = true, tour370Done = true))
        assertEquals(TourLogic.Mode.NONE, TourLogic.mode(false, false, false))
        assertEquals(TourLogic.Mode.FULL, TourLogic.mode(true, tourDone = false, tour370Done = true)) // 设置里点「重看」
        assertEquals(TourSteps.NEW_370, TourLogic.steps(TourLogic.Mode.NEW_ONLY))
        // 老存档（tour253_done=true、没有 tour370_done）→ 补看一次
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        val s = json.decodeFromString(AppSettings.serializer(), "{\"tour253_done\":true,\"welcomeAccepted\":true}")
        assertEquals(TourLogic.Mode.NEW_ONLY, TourLogic.mode(s.welcomeAccepted, s.tour253Done, s.tour370Done))
        // 看完记两个；「此次更新」等补看结束后再弹
        val main = src("ui/MainActivity.kt")
        assertTrue(main.contains("it.copy(tour253Done = true, tour370Done = true)"))
        assertTrue(main.contains("settings.tour253Done && settings.tour370Done, settings.notesSeen"))
        // 目标都挂上了
        assertTrue(src("ui/chat/Composer.kt").contains("tourTarget(TourId.COMPOSER_TOOLS)"))
        assertTrue(src("ui/chat/ChatScreenParts.kt").contains("tourTarget(com.iris.localai.ui.tour.TourId.SOLAR)"))
        assertTrue(src("ui/chat/ChatScreen.kt").contains("tourTarget(TourId.CHAT_FILES)"))
        assertTrue(src("ui/settings/SettingsScreens.kt").contains("tourTarget(TourId.SEMANTIC_PAD)"))
        assertTrue(src("ui/settings/UpdateUi.kt").contains("tourTarget(TourId.APP_UPDATE)"))
        assertTrue(main.contains("TourScreen.ABOUT -> listOf(Route.CHAT, Route.SETTINGS, Route.ABOUT)"))
    }

    // ---------------- 6. 发热：两根滑块，最右 = 无限制 ----------------

    @Test fun thermalSliders() {
        // 限速温度 35–50、终止温度 40–60；最右端（max + 1）= 0 = 关
        assertEquals(51f, ThermalSlider.position(0, 35, 50)) // 原来关着 → 最右（无限制）
        assertEquals(42f, ThermalSlider.position(42, 35, 50)) // 原来开着 → 原温度
        assertEquals(61f, ThermalSlider.position(0, 40, 60))
        assertEquals(0, ThermalSlider.value(51f, 35, 50))
        assertEquals(0, ThermalSlider.value(50.6f, 35, 50)) // 吸到最右格
        assertEquals(50, ThermalSlider.value(50.2f, 35, 50))
        assertEquals(35, ThermalSlider.value(20f, 35, 50))
        assertEquals(35f..51f, ThermalSlider.range(35, 50))
        assertEquals(15, ThermalSlider.steps(35, 50)) // 35..51 共 17 个位置
        for (c in listOf(0, 35, 42, 50)) assertEquals(c, ThermalSlider.value(ThermalSlider.position(c, 35, 50), 35, 50))
        assertTrue(ThermalSlider.unlimited(0)); assertFalse(ThermalSlider.unlimited(48))
        // 4.0.0 Beta5（#42，RJ 12-23）：新装默认 44 / 48（老存档里的 0 = 无限制照旧）
        assertEquals(44, AppSettings().thermalLimitC); assertEquals(48, AppSettings().thermalCutoffC)
        // 老存档：开着的温度保留；「过热暂停」的键被忽略
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        val s = json.decodeFromString(AppSettings.serializer(), "{\"thermalLimitC\":44,\"thermalCutoffC\":0,\"coolPauseC\":45,\"coolStopNow\":true}")
        assertEquals(44, s.thermalLimitC); assertEquals(0, s.thermalCutoffC)
        val out = json.encodeToString(AppSettings.serializer(), s)
        assertFalse(out.contains("coolPauseC") || out.contains("coolStopNow"))
        // 「过热暂停」整套删掉
        assertFalse(file("src/main/java/com/iris/localai/engine/resources/CoolDown.kt").exists())
        val perf = src("ui/settings/SettingsScreens.kt")
        assertFalse(perf.contains("cool267") || perf.contains("coolPauseC") || perf.contains("thermalLimitC = if (on)") || perf.contains("thermalCutoffC = if (on)"))
        assertTrue(perf.contains("CompactTempRow(") && perf.contains("R.string.b370_unlimited"))
        for (d in LANGS) assertFalse(d, res("$d/strings.xml").contains("name=\"cool267_"))
        assertFalse(src("engine/EngineManager.kt").contains("CoolDown") || src("ui/chat/ChatViewModelReply.kt").contains("CoolDown"))
    }

    // ---------------- 7. 文案、版本 ----------------

    @Test fun stringsSixLanguages() {
        val used = Regex("""R\.string\.((?:b370|tour370)_[a-z0-9_]+)""")
        val keys = File(file("src/main/java/com/iris/localai/I18n.kt").parentFile.path).walkTopDown()
            .filter { it.extension == "kt" }.flatMap { f -> used.findAll(f.readText()).map { it.groupValues[1] } }.toSet()
        assertTrue(keys.size >= 67) // 3070002 删了语义板 3 条
        for (d in LANGS) {
            val x = res("$d/strings.xml")
            for (k in keys) assertTrue("$d $k", x.contains("name=\"$k\""))
        }
    }

    @Test fun release() {
        val g = File("app/build.gradle.kts").let { if (it.exists()) it else File("build.gradle.kts") }.readText()
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 3070001 && Regex("versionName = \"(3\\.7\\.\\d+|4\\.0\\.\\d+( Beta\\d+)?)\"").containsMatchIn(g))
        val r = UpdateNotes.RELEASES.first { it.version == "3.7.0" } // 3.7.1 起不再是第一条
        assertTrue(r.items.size >= 6) // 3070002 起多 b370_n7
        // 白话：不写开发术语
        for (it in r.items) for (bad in listOf("FileProvider", "SHA256", "Kotlin", "Compose", "API", "JSON", "versionCode")) assertFalse(bad, it.text.contains(bad))
        assertTrue(File("CHANGELOG.md").let { if (it.exists()) it else File("../CHANGELOG.md") }.readText().contains("## 3.7.0"))
    }
}
