package com.iris.localai

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList

/**
 * 多语言界面. App UI strings live in res/values-xx/strings.xml; code reads them through [s] so
 * view models, notifications and object constants (which have no Composable scope) work too.
 *
 * Language choice: Android 13+ uses the system per-app language (LocaleManager, also shown in
 * system Settings › Apps › Language). Android 12 keeps the tag in prefs and wraps the app /
 * activity contexts; the activity is recreated on change either way, so every screen re-reads.
 *
 * Adding a language = one values-xx/strings.xml + one [LANGS] entry + one line in
 * res/xml/locales_config.xml (I18nResourcesTest checks the three agree).
 */
object I18n {
    /** tag → native name; "" = 跟随系统. Order = picker order. 3.5.1 第 3 包起 6 种（去掉印地语，I-037）。 */
    val LANGS: List<Pair<String, String>> get() = I18nPure.LANGS

    private const val PREFS = "iris_i18n"
    private const val KEY = "app_locale"
    private lateinit var app: Context
    @Volatile private var override: Resources? = null

    fun init(context: Context) {
        app = context.applicationContext
        dropRemoved(app)
        if (Build.VERSION.SDK_INT < 33) override = stored(app).takeIf { it.isNotEmpty() }?.let { localized(app, it).resources }
        if (bootLang == null) bootLang = runCatching { res.getString(R.string.lang_code) }.getOrNull()
    }

    /** UI language this process started in. Enum labels and object-level texts are read once and keep it. */
    @Volatile private var bootLang: String? = null

    /** the language changed since the process started → MainActivity restarts the process so cached labels follow. */
    fun langChangedSinceStart(): Boolean = ::app.isInitialized && bootLang != null && runCatching { res.getString(R.string.lang_code) }.getOrNull() != bootLang

    private val res: Resources get() = override ?: app.resources

    fun s(id: Int): String = if (::app.isInitialized) res.getString(id) else jvm(id)
    fun s(id: Int, vararg args: Any?): String =
        if (::app.isInitialized) res.getString(id, *args) else String.format(jvm(id), *args)

    /** Plain-JVM unit tests only (no Application): 简中 text from res/values. */
    private val jvmTable: Map<Int, String> by lazy {
        val f = listOf("app/src/main/res/values/strings.xml", "src/main/res/values/strings.xml").map { java.io.File(it) }.firstOrNull { it.isFile }
            ?: return@lazy emptyMap()
        val builder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val byName = f.parentFile?.listFiles { file -> file.name.endsWith("strings.xml") }.orEmpty().flatMap { file ->
            val nodes = builder.parse(file).getElementsByTagName("string")
            (0 until nodes.length).map { nodes.item(it) }
        }.associate {
            it.attributes.getNamedItem("name").nodeValue to it.textContent.replace("\\n", "\n").replace("\\u0020", " ")
                .replace("\\'", "'").replace("\\\"", "\"")
        }
        R.string::class.java.fields.mapNotNull { fld -> byName[fld.name]?.let { fld.getInt(null) to it } }.toMap()
    }
    private fun jvm(id: Int) = jvmTable[id] ?: ""

    /** The chosen tag, "" when following the system. */
    fun current(context: Context): String =
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales
                ?.takeIf { !it.isEmpty }?.get(0)?.toLanguageTag()?.let(::normalize) ?: ""
        } else stored(context)

    /** Apply [tag] ("" = system). Android 13+: the system recreates activities itself. */
    fun set(activity: android.app.Activity, tag: String) {
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales =
                if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        } else {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).apply()
            init(activity)
            activity.recreate()
        }
    }

    /**
     * 3.5.1 第 3 包（I-037）：之前选了已去掉的语言（印地语），或跟随系统而系统首选是印地语，
     * 改到 [I18nPure.fallbackFor] 给的语言（跟随系统 / 系统里第一个还支持的语言 / 英语）。只改一次，失败不影响启动。
     */
    private fun dropRemoved(c: Context) {
        runCatching {
            val sys = Resources.getSystem().configuration.locales
            val system = (0 until sys.size()).map { sys.get(it).toLanguageTag() }
            val to = I18nPure.fallbackFor(current(c), system) ?: return
            if (Build.VERSION.SDK_INT >= 33) {
                c.getSystemService(android.app.LocaleManager::class.java)?.applicationLocales =
                    if (to.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(to)
            } else {
                c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, to).commit()
            }
        }
    }

    /** For Activity.attachBaseContext on Android 12 (13+ handles it in the framework). */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val tag = stored(base)
        return if (tag.isEmpty()) base else localized(base, tag)
    }

    /** Effective UI language as the resources resolved it: zh-CN, zh-TW, en, ja, de, es. */
    fun uiLang(): String = if (::app.isInitialized) s(R.string.lang_code) else "zh-CN"

    private fun stored(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""

    private fun localized(c: Context, tag: String): Context {
        val conf = Configuration(c.resources.configuration)
        conf.setLocales(LocaleList.forLanguageTags(tag))
        return c.createConfigurationContext(conf)
    }

    /** zh-Hant-*, zh-HK, zh-MO → zh-TW; zh-Hans-* → zh-CN (picker check marks). */
    fun normalize(tag: String): String = I18nPure.normalize(tag)
}

/** Pure parts (unit-tested). */
object I18nPure {
    /** 界面语言（6 种）：tag → 本族语名称；顺序 = 选择列表顺序。印地语 3.5.1 第 3 包去掉（I-037）。 */
    val LANGS: List<Pair<String, String>> = listOf(
        "zh-CN" to "简体中文",
        "zh-TW" to "繁體中文",
        "en" to "English",
        "ja" to "日本語",
        "de" to "Deutsch",
        "es" to "Español",
    )

    /** 去掉的界面语言：选过它或系统首选是它的用户要换走（否则界面会掉回默认的简体中文）。 */
    val REMOVED: Set<String> = setOf("hi")

    /**
     * 已选语言 [chosen]（"" = 跟随系统）在本版是否要换、换成什么；null = 不用换。
     * - 选的语言还在列表里 → null；跟随系统且系统首选不是去掉的语言 → null（原样，别的不支持的系统语言不动）。
     * - 否则看系统语言列表 [system]：第一项就支持 → ""（跟随系统）；后面某项支持 → 那一项；都不支持 → "en"。
     */
    fun fallbackFor(chosen: String, system: List<String>): String? {
        val tags = LANGS.map { it.first }.toSet()
        val sys = system.filter { it.isNotBlank() }.map(::normalize)
        if (chosen.isBlank()) {
            if (sys.firstOrNull() !in REMOVED) return null
        } else if (normalize(chosen) in tags) return null
        val first = sys.indexOfFirst { it in tags }
        return when {
            first == 0 -> ""
            first > 0 -> sys[first]
            else -> "en"
        }
    }

    fun normalize(tag: String): String {
        val t = tag.replace('_', '-')
        val l = t.lowercase()
        return when {
            l.startsWith("zh") && (l.contains("hant") || l.endsWith("-tw") || l.endsWith("-hk") || l.endsWith("-mo")) -> "zh-TW"
            l.startsWith("zh") -> "zh-CN"
            else -> t.substringBefore('-')
        }
    }

    private val NAMES = mapOf(
        "en" to "English", "ja" to "Japanese", "de" to "German", "es" to "Spanish",
    )

    /** One system-prompt line asking for replies in the UI language; null for a Chinese UI (简/繁). */
    fun replyLine(uiLang: String): String? = NAMES[uiLang]?.let {
        "Reply in $it unless the user writes in another language."
    }

    fun withReplyLine(system: String, uiLang: String): String {
        val line = replyLine(uiLang) ?: return system
        return if (system.isBlank()) line else system.trimEnd() + "\n\n" + line
    }
}
