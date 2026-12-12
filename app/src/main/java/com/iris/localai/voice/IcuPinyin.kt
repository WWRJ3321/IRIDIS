package com.iris.localai.voice

/**
 * 3.6.0：热词用的汉字读音，走系统自带的 ICU（android.icu，Android 7+ 都有，不增加安装包）。
 * 「Han-Latin; Latin-ASCII; Lower」把一个汉字转成不带声调的小写拼音；多音字取 ICU 的默认读音。按字缓存。
 */
object IcuPinyin : Hotwords.Pinyin {
    private val cache = java.util.concurrent.ConcurrentHashMap<Char, String>()
    private val tr: android.icu.text.Transliterator? by lazy {
        runCatching { android.icu.text.Transliterator.getInstance("Han-Latin; Latin-ASCII; Lower") }.getOrNull()
    }

    override fun of(ch: Char): String? {
        if (ch !in '\u3400'..'\u9fff') return null
        cache[ch]?.let { return it.ifEmpty { null } }
        val t = tr ?: return null
        val py = runCatching { synchronized(t) { t.transliterate(ch.toString()) } }.getOrNull()
            ?.trim()?.filter { it in 'a'..'z' }.orEmpty()
        cache[ch] = py
        return py.ifEmpty { null }
    }
}
