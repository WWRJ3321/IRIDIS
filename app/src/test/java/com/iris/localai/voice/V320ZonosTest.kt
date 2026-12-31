package com.iris.localai.voice

import com.iris.localai.data.UpdateNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.2.0：ZONOS3 语音合成（llama.cpp zonos3 + mtmd）。 */
class V320ZonosTest {
    private fun root(p: String) = File(p).takeIf { it.exists() } ?: File("../$p")

    @Test fun voiceIndexFollowsTheGenderSwitch() {
        val names = listOf("Aria_en_F_1", ZonosVoices.MALE, "Bob_en_M_1", ZonosVoices.FEMALE)
        assertEquals(3, ZonosVoices.index(names, 3))   // 女声 (Kokoro 3..57)
        assertEquals(3, ZonosVoices.index(names, 0))
        assertEquals(1, ZonosVoices.index(names, 58))  // 男声
        assertEquals(0, ZonosVoices.index(listOf("x"), 58))
    }

    @Test fun packIsAMultiVoiceTtsWithGenderOnly() {
        val p = VoicePack.byId("zonos3-mini-q8")!!
        assertEquals(VoiceKind.TTS, p.kind)
        assertTrue(!p.singleSpeaker && p.genderOnly)
        assertTrue(VoicePack.entries.filter { it != p }.none { it.genderOnly })
    }

    @Test fun manifestNamesTheFilesTheEngineLoads() {
        val m = root("app/src/main/assets/voice/zonos3-mini-q8.json").readText()
        assertTrue(m.contains("\"ggml-org/ZONOS3-Mini-GGUF\""))
        assertTrue(m.contains("\"path\": \"$ZONOS_LM\", \"size\": 854726208"))
        assertTrue(m.contains("\"path\": \"$ZONOS_MMPROJ\", \"size\": 476378272"))
        assertTrue(m.contains("694926cc802b0f8dbeab1ba4e6237bae21cf7dfab7ed50762ab55b8e181c0e74"))
    }

    @Test fun nativeSourcesAreBuiltIntoLibirisLlama() {
        val cm = root("app/src/main/cpp/CMakeLists.txt").readText()
        assertTrue(cm.contains("target_sources(iris_llama PRIVATE iris_tts.cpp jni_tts.cpp)"))
        val jni = root("app/src/main/cpp/jni_tts.cpp").readText()
        assertTrue(jni.contains("Java_com_iris_localai_voice_ZonosNative_"))
        for (n in listOf("nativeTtsLoad", "nativeTtsSampleRate", "nativeTtsVoices", "nativeTtsSpeak", "nativeTtsCancel", "nativeTtsFree")) assertTrue(n, jni.contains("TTS_JNI($n)"))
        assertTrue(jni.contains("\"onAudio\", \"([F)Z\""))
        val pg = root("app/proguard-rules.pro").readText()
        assertTrue(pg.contains("com.iris.localai.voice.ZonosChunk") && pg.contains("com.iris.localai.voice.ZonosNative"))
    }

    @Test fun release() {
        val r = UpdateNotes.RELEASES.first()
        assertTrue(r.version.startsWith("3.2.") || r.version.startsWith("3.3.") || r.version.startsWith("3.4.") || r.version.startsWith("3.5.") || r.version.startsWith("3.6.") || r.version.startsWith("3.7.") || r.version.startsWith("4.0."))
        assertTrue(r.items.isNotEmpty() && r.items.all { it.res != 0 })
        val cl = root("CHANGELOG.md").readText()
        assertTrue(cl.indexOf("## 3.2.0") in 0 until cl.indexOf("## 3.1.6"))
        val g = root("app/build.gradle.kts").readText()
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 321 && Regex("versionName = \"(3\\.[234567]|4\\.0)\\.[0-9]").containsMatchIn(g))
    }
}
