package com.iris.localai.engine

import com.iris.localai.engine.remote.RemoteErrors
import com.iris.localai.engine.remote.RemoteImages
import com.iris.localai.engine.remote.RemoteRequest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.3.6 第 3 包（3030603）：外部模型发图片（OpenAI 多模态 content 数组）、「不支持看图」识别。 */
class V3030603Test {
    private fun root(p: String) = File(p).let { if (it.exists()) it else File("../$p") }.readText()
    private fun src(p: String) = root("app/src/main/java/com/iris/localai/$p")
    private val fake: (String) -> String? = { p -> if (p.endsWith(".bad")) null else RemoteImages.dataUrl(p.toByteArray()) }

    private fun msgs(body: String) = Json.parseToJsonElement(body).jsonObject["messages"]!!.jsonArray

    @Test fun plainTextStaysString() {
        val m = msgs(RemoteRequest.body("m", listOf(PromptMessage(PromptMessage.USER, "hi")), null, fake))
        val c = m[0].jsonObject["content"]!!
        assertTrue(c is JsonPrimitive)
        assertEquals("hi", c.jsonPrimitive.content)
        // 不传编码器也一样
        assertEquals("hi", msgs(RemoteRequest.body("m", listOf(PromptMessage(PromptMessage.USER, "hi")), null))[0].jsonObject["content"]!!.jsonPrimitive.content)
    }

    @Test fun imagesBecomeArray() {
        val h = listOf(
            PromptMessage(PromptMessage.SYSTEM, "sys"),
            PromptMessage(PromptMessage.USER, "看这两张", images = listOf("/a/1.jpg", "/a/2.png")),
        )
        val m = msgs(RemoteRequest.body("m", h, null, fake))
        assertTrue(m[0].jsonObject["content"] is JsonPrimitive)
        val arr = m[1].jsonObject["content"] as JsonArray
        assertEquals(3, arr.size)
        assertEquals("text", arr[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("看这两张", arr[0].jsonObject["text"]!!.jsonPrimitive.content)
        for (i in 1..2) {
            assertEquals("image_url", arr[i].jsonObject["type"]!!.jsonPrimitive.content)
            assertTrue(arr[i].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content.startsWith("data:image/jpeg;base64,"))
        }
        assertTrue(RemoteRequest.hasImages(h))
        assertFalse(RemoteRequest.hasImages(listOf(PromptMessage(PromptMessage.USER, "x"))))
    }

    @Test fun imageOnlyAndFailedImage() {
        // 只有图没有字：数组里只有 image_url
        val w = RemoteRequest.wire(listOf(PromptMessage(PromptMessage.USER, "", images = listOf("/x.jpg"))), fake)
        assertEquals(1, w.size)
        val arr = RemoteRequest.content(w[0]) as JsonArray
        assertEquals(1, arr.size)
        assertEquals("image_url", arr[0].jsonObject["type"]!!.jsonPrimitive.content)
        // 读不出的图 → 文字占位「[图片]」，不崩
        val w2 = RemoteRequest.wire(listOf(PromptMessage(PromptMessage.USER, "这张", images = listOf("/y.bad"))), fake)
        assertEquals("这张\n[图片]", w2[0].text)
        assertTrue(w2[0].images.isEmpty())
        assertTrue(RemoteRequest.content(w2[0]) is JsonPrimitive)
        // 编码器抛异常也不崩
        val w3 = RemoteRequest.wire(listOf(PromptMessage(PromptMessage.USER, "", images = listOf("/z.jpg")))) { throw OutOfMemoryError() }
        assertEquals(RemoteRequest.IMAGE_PLACEHOLDER, w3[0].text)
    }

    @Test fun mergeKeepsImages() {
        val w = RemoteRequest.wire(listOf(
            PromptMessage(PromptMessage.USER, "第一句"),
            PromptMessage(PromptMessage.USER, "第二句", images = listOf("/a.jpg")),
            PromptMessage(PromptMessage.ASSISTANT, "<think>x</think>好", images = listOf("/ignored.jpg")),
        ), fake)
        assertEquals(2, w.size)
        assertEquals("第一句\n\n第二句", w[0].text)
        assertEquals(1, w[0].images.size)
        assertTrue(w[1].images.isEmpty())
        assertEquals("好", w[1].text)
    }

    @Test fun dataUrlAndPassThrough() {
        assertEquals("data:image/jpeg;base64,AQID", RemoteImages.dataUrl(byteArrayOf(1, 2, 3)))
        assertTrue(RemoteImages.passThrough("data:image/png;base64,xx"))
        assertTrue(RemoteImages.passThrough("https://a.b/c.jpg"))
        assertFalse(RemoteImages.passThrough("/data/user/0/x/attachments/a.jpg"))
    }

    @Test fun scaleTarget() {
        assertEquals(1568, RemoteImages.MAX_SIDE)
        assertEquals(85, RemoteImages.QUALITY)
        assertEquals(1568 to 1176, RemoteImages.target(4000, 3000))
        assertEquals(1176 to 1568, RemoteImages.target(3000, 4000))
        assertEquals(800 to 600, RemoteImages.target(800, 600))
        assertEquals(1568 to 1568, RemoteImages.target(1568, 1568))
        assertEquals(1, RemoteImages.sample(1000, 800))
        assertEquals(2, RemoteImages.sample(4000, 3000))   // 解码 2000 宽，再缩到 1568
        assertTrue(maxOf(8000, 6000) / RemoteImages.sample(8000, 6000) >= 1568)
    }

    @Test fun noVisionError() {
        assertTrue(RemoteErrors.isNoVision(400, """{"error":{"message":"Model does not support image input"}}""", true))
        assertTrue(RemoteErrors.isNoVision(400, """{"error":{"message":"unknown variant `image_url`, expected `text`"}}""", true))
        assertTrue(RemoteErrors.isNoVision(422, "This model is not multimodal", true))
        assertTrue(RemoteErrors.isNoVision(400, "vision is not supported", true))
        assertTrue(RemoteErrors.isNoVision(0, "该模型不支持图片输入", true))
        assertFalse(RemoteErrors.isNoVision(400, "Model does not support image input", false))   // 没发图
        assertFalse(RemoteErrors.isNoVision(401, "image", true))
        assertFalse(RemoteErrors.isNoVision(500, "image", true))
        assertFalse(RemoteErrors.isNoVision(400, "max_tokens too large", true))
        assertFalse(RemoteErrors.isNoVision(400, null, true))
    }

    @Test fun wiring() {
        val e = src("engine/remote/RemoteEngine.kt")
        assertTrue(e.contains("supportsVision = true"))
        assertTrue(e.contains("RemoteImageCodec.encode(it)"))
        assertTrue(e.contains("RemoteErrors.isNoVision(code, raw, hadImages)"))
        assertTrue(e.contains("RemoteText.NO_VISION"))
        assertTrue(e.contains("CompressFormat.JPEG, q"))
        assertFalse(e.contains("Log."))
        // 3030601 的「外部模型只发文字」提示去掉
        assertFalse(src("ui/chat/ChatViewModel.kt").contains("rm336_no_image"))
        // 外部模型拿原图，由引擎缩到 1568
        assertTrue(src("ui/chat/ChatViewModelReply.kt").contains("if (ready.model.isRemote) originals"))
        // 附件菜单的「图片」不按模型隐藏
        assertTrue(src("ui/chat/Composer.kt").contains("AttachTile(ComposerText.ATTACH_PHOTOS, IrisIcons.Image) { attachMenu = false; onPickPhotos() }"))
        for (dir in listOf("values", "values-zh-rTW", "values-en", "values-ja", "values-de", "values-es", "values-hi")) {
            val x = root("app/src/main/res/$dir/strings.xml")
            listOf("rm3363_no_vision", "b336_n5").forEach { assertTrue("$dir $it", x.contains("name=\"$it\"")) }
        }
        assertTrue(root("app/src/main/res/values/strings.xml").contains(">这个模型不支持看图<"))
    }

    @Test fun release() {
        val g = root("app/build.gradle.kts")
        assertTrue(Regex("versionCode = 30306\\d\\d").containsMatchIn(g)); assertTrue(g.contains("versionName = \"3.3.6\""))
        val first = com.iris.localai.data.UpdateNotes.RELEASES.first()
        assertEquals("3.3.6", first.version)
        assertTrue(first.items.any { it.text.contains("看图") })
        assertTrue(first.items.none { it.text.contains("base64") || it.text.contains("image_url") })
        assertTrue(root("CHANGELOG.md").contains("3030603"))
    }
}
