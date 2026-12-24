package com.iris.localai.ui.markdown

/**
 * 4.0.0 Beta6（U4）：代码块的轻量语法着色（纯 Kotlin、无依赖、纯函数，单测 V4000032Test）。
 * 只认四类：关键字、字符串、注释、数字；颜色由界面按当前主题取（[MarkdownView] 的 CodeBlock）。
 * 一遍扫描、不回溯；超过 [MAX_CHARS] 的代码不着色（照常显示），不认识的语言也不着色。
 */
object LiteSyntax {
    enum class Kind { KEYWORD, STRING, COMMENT, NUMBER }
    data class Span(val start: Int, val end: Int, val kind: Kind)

    const val MAX_CHARS = 20_000

    private enum class Family { C_LIKE, PYTHON, SHELL, SQL, JSON }

    private class Lang(val family: Family, val keywords: Set<String>)

    private fun words(s: String) = s.trim().split(Regex("\\s+")).toSet()

    private val KOTLIN = words("""
        package import class interface object fun val var if else when for while do return break continue
        try catch finally throw in is as null true false this super override private public protected internal
        open abstract data sealed enum companion suspend inline lateinit const typealias init by get set operator
    """)
    private val JAVA = words("""
        package import class interface enum extends implements public private protected static final abstract void
        int long short byte char boolean float double new return if else switch case default for while do break
        continue try catch finally throw throws null true false this super instanceof synchronized volatile var record
    """)
    private val JS = words("""
        function const let var return if else for while do break continue switch case default new class extends
        import export from as async await try catch finally throw typeof instanceof in of null undefined true false
        this super yield delete void interface type enum implements readonly public private protected static
    """)
    private val CPP = words("""
        int long short char bool float double void unsigned signed const constexpr static inline extern struct class
        union enum typedef template typename namespace using public private protected virtual override return if else
        switch case default for while do break continue new delete nullptr true false this sizeof auto include define
    """)
    private val GO = words("""
        package import func var const type struct interface map chan go defer return if else for range switch case
        default break continue select nil true false
    """)
    private val RUST = words("""
        fn let mut const static struct enum impl trait pub use mod crate self super return if else match for while loop
        break continue as in ref move where async await true false Some None Ok Err
    """)
    private val SWIFT = words("""
        func let var class struct enum protocol extension import return if else guard switch case default for while
        repeat break continue in nil true false self init throws try catch
    """)
    private val PY = words("""
        def class return if elif else for while break continue pass import from as with try except finally raise
        lambda yield global nonlocal in is not and or None True False async await del assert
    """)
    private val SH = words("""
        if then else elif fi for in do done while until case esac function return export local echo exit set unset
        source alias cd
    """)
    private val SQL = words("""
        select from where insert into values update set delete create table drop alter add index primary key foreign
        references join left right inner outer on group by order having limit offset as and or not null is in like
        distinct union all count sum avg min max case when then else end
    """)

    private val LANGS: Map<String, Lang> = buildMap {
        fun put(names: String, l: Lang) { for (k in names.split(',')) this[k] = l }
        put("kotlin,kt,kts", Lang(Family.C_LIKE, KOTLIN))
        put("java", Lang(Family.C_LIKE, JAVA))
        put("javascript,js,jsx,typescript,ts,tsx,mjs", Lang(Family.C_LIKE, JS))
        put("c,cpp,c++,cc,h,hpp,cxx,objc,cs,csharp", Lang(Family.C_LIKE, CPP))
        put("go,golang", Lang(Family.C_LIKE, GO))
        put("rust,rs", Lang(Family.C_LIKE, RUST))
        put("swift,dart", Lang(Family.C_LIKE, SWIFT))
        put("python,py,python3", Lang(Family.PYTHON, PY))
        put("bash,sh,shell,zsh,console", Lang(Family.SHELL, SH))
        put("sql,sqlite,mysql,postgresql,postgres", Lang(Family.SQL, SQL))
        put("json,jsonc,json5", Lang(Family.JSON, setOf("true", "false", "null")))
    }

    /** 认识这门语言（代码块标签，大小写不敏感）。 */
    fun supports(language: String): Boolean = language.trim().lowercase() in LANGS

    /** [code] 的着色区间（按位置排好、互不重叠）。 */
    fun spans(code: String, language: String): List<Span> {
        val lang = LANGS[language.trim().lowercase()] ?: return emptyList()
        if (code.isEmpty() || code.length > MAX_CHARS) return emptyList()
        val out = ArrayList<Span>()
        val n = code.length
        val sql = lang.family == Family.SQL
        var i = 0
        fun lineEnd(from: Int): Int { val e = code.indexOf('\n', from); return if (e < 0) n else e }
        while (i < n) {
            val ch = code[i]
            // ---- 注释
            val lineComment = when (lang.family) {
                Family.C_LIKE -> ch == '/' && i + 1 < n && code[i + 1] == '/'
                Family.PYTHON, Family.SHELL -> ch == '#' && !(lang.family == Family.SHELL && i > 0 && code[i - 1] == '$')
                Family.SQL -> ch == '-' && i + 1 < n && code[i + 1] == '-'
                Family.JSON -> ch == '/' && i + 1 < n && code[i + 1] == '/'
            }
            if (lineComment) { val e = lineEnd(i); out += Span(i, e, Kind.COMMENT); i = e; continue }
            if ((lang.family == Family.C_LIKE || sql || lang.family == Family.JSON) && ch == '/' && i + 1 < n && code[i + 1] == '*') {
                val e = code.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                out += Span(i, e, Kind.COMMENT); i = e; continue
            }
            // ---- 字符串
            if (lang.family == Family.PYTHON && (code.startsWith("\"\"\"", i) || code.startsWith("'''", i))) {
                val q = code.substring(i, i + 3)
                val e = code.indexOf(q, i + 3).let { if (it < 0) n else it + 3 }
                out += Span(i, e, Kind.STRING); i = e; continue
            }
            if (ch == '"' || ch == '\'' || (ch == '`' && lang.family == Family.C_LIKE)) {
                // Rust / Kotlin 的字符字面量和 'a 生命周期：单引号只在同一行内配对
                var j = i + 1
                var closed = false
                while (j < n) {
                    val c = code[j]
                    if (c == '\\' && !sql) { j += 2; continue }
                    if (c == ch) { closed = true; j++; break }
                    if (c == '\n' && ch != '`') break
                    j++
                }
                val e = j.coerceAtMost(n)
                if (closed || ch != '\'') { out += Span(i, e, Kind.STRING); i = e; continue }
                i++; continue
            }
            // ---- 数字（不在标识符中间）
            if (ch.isDigit() && (i == 0 || !isIdent(code[i - 1]))) {
                var j = i + 1
                if (ch == '0' && j < n && (code[j] == 'x' || code[j] == 'X' || code[j] == 'b' || code[j] == 'B')) j++
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_' || (code[j] == '.' && j + 1 < n && code[j + 1].isDigit()))) j++
                out += Span(i, j, Kind.NUMBER); i = j; continue
            }
            // ---- 标识符 / 关键字
            if (isIdentStart(ch)) {
                var j = i + 1
                while (j < n && isIdent(code[j])) j++
                val w = code.substring(i, j)
                val hit = if (sql) w.lowercase() in lang.keywords else w in lang.keywords
                if (hit) out += Span(i, j, Kind.KEYWORD)
                i = j; continue
            }
            i++
        }
        return out
    }

    private fun isIdentStart(c: Char) = c.isLetter() || c == '_' || c == '@' || c == '$'
    private fun isIdent(c: Char) = c.isLetterOrDigit() || c == '_'
}
