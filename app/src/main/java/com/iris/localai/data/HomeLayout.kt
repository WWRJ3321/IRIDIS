package com.iris.localai.data

/**
 * 3.0.0 Beta6 自定布局：主页（对话页）上可以换位置的按钮。
 *
 * 每排分「左边」「右边」两串按钮，主页就是左边一串靠左、右边一串靠右——没有空格子，
 * 编辑页看到的顺序就是主页的顺序（r2 起；r1 的 6 格模型在主页上会把空格挤掉，挪一格看不出变化）。
 * - 顶栏（[Row.TOP]）：侧栏、模型、角色、新建对话，只能在顶栏里换。
 * - 输入框上排（[Row.UPPER]）与下排（[Row.LOWER]）：智能体、技能、附件、思考、速度、语音，两排之间可互换，
 *   每排最多 [MAX_COMPOSER] 个（再多手机上排不下）。
 * 存成一行文字（AppSettings.homeLayout），空串 = 默认（Beta5 的样子）。纯逻辑，可单测。
 *
 * 3.7.0（RJ 录屏：顶栏中间一大块拖不进按钮）：顶栏分 左 / 中 / 右 三区（[Zone]），中区在顶栏正中。
 * 输入框两排仍只有左右两串（中区只给顶栏）。存的串：没用中区时仍写 3.6 的 v2 格式（老版本照样读得懂）；
 * 用了中区写 v3「排:左/中/右」。v2 / 老布局读回来中区为空。
 */
data class HomeLayout(val rows: Map<Row, Sides>) {

    enum class Group { TOP, COMPOSER }

    enum class Row(val group: Group) { TOP(Group.TOP), UPPER(Group.COMPOSER), LOWER(Group.COMPOSER) }

    /** 3.7.0：一排里的区。中区只有顶栏有。 */
    enum class Zone { START, CENTER, END }

    data class Sides(val start: List<HomeItem> = emptyList(), val end: List<HomeItem> = emptyList(), val center: List<HomeItem> = emptyList()) {
        val all: List<HomeItem> get() = start + center + end
        fun side(end: Boolean) = if (end) this.end else start
        fun zone(z: Zone) = when (z) { Zone.START -> start; Zone.CENTER -> center; Zone.END -> end }
        fun with(z: Zone, list: List<HomeItem>) = when (z) { Zone.START -> copy(start = list); Zone.CENTER -> copy(center = list); Zone.END -> copy(end = list) }
    }

    fun start(row: Row): List<HomeItem> = rows[row]?.start.orEmpty()
    fun end(row: Row): List<HomeItem> = rows[row]?.end.orEmpty()
    fun center(row: Row): List<HomeItem> = rows[row]?.center.orEmpty()
    fun zone(row: Row, z: Zone): List<HomeItem> = rows[row]?.zone(z).orEmpty()
    fun count(row: Row): Int = start(row).size + center(row).size + end(row).size
    fun isEmpty(row: Row): Boolean = count(row) == 0

    /** where [item] is now: row, which side, position on that side（[zone] 3.7.0 起：左 / 中 / 右）。 */
    data class Place(val row: Row, val end: Boolean, val pos: Int, val zone: Zone = if (end) Zone.END else Zone.START)

    fun placeOf(item: HomeItem): Place? {
        for ((row, s) in rows) {
            s.start.indexOf(item).takeIf { it >= 0 }?.let { return Place(row, false, it) }
            s.center.indexOf(item).takeIf { it >= 0 }?.let { return Place(row, false, it, Zone.CENTER) }
            s.end.indexOf(item).takeIf { it >= 0 }?.let { return Place(row, true, it) }
        }
        return null
    }

    /** 中区能不能用：只有顶栏。 */
    fun hasCenter(row: Row): Boolean = row.group == Group.TOP

    /**
     * 把 [item] 插到 [row] 的左/右边第 [pos] 个位置（其余按钮顺延）。
     * 不同组、目标排已满时原样返回。
     */
    fun move(item: HomeItem, row: Row, end: Boolean, pos: Int): HomeLayout = move(item, row, if (end) Zone.END else Zone.START, pos)

    /** 3.7.0：插到 [row] 的 [zone] 第 [pos] 个位置。中区只给顶栏；不同组、目标排已满时原样返回。 */
    fun move(item: HomeItem, row: Row, zone: Zone, pos: Int): HomeLayout {
        if (row.group != item.group || item.retired) return this
        if (zone == Zone.CENTER && !hasCenter(row)) return this
        val without = rows.mapValues { (_, s) -> Sides(s.start - item, s.end - item, s.center - item) }
        val target = without[row] ?: Sides()
        if (target.all.size >= cap(row)) return this
        val list = target.zone(zone).toMutableList()
        list.add(pos.coerceIn(0, list.size), item)
        val next = without.toMutableMap()
        next[row] = target.with(zone, list)
        val out = HomeLayout(next)
        return if (out == this) this else out
    }

    val isDefault: Boolean get() = Row.entries.all { start(it) == DEFAULT.start(it) && end(it) == DEFAULT.end(it) && center(it) == DEFAULT.center(it) }

    /** 有没有按钮放在中区。 */
    val usesCenter: Boolean get() = Row.entries.any { center(it).isNotEmpty() }

    fun encode(): String = when {
        isDefault -> ""
        // 3.7.0：没用中区仍写 v2（降级回 3.6 也读得懂）；用了中区写 v3「左/中/右」
        !usesCenter -> PREFIX + Row.entries.joinToString("|") { r ->
            "${r.name}:" + start(r).joinToString(".") { it.name } + "/" + end(r).joinToString(".") { it.name }
        }
        else -> PREFIX3 + Row.entries.joinToString("|") { r ->
            "${r.name}:" + start(r).joinToString(".") { it.name } + "/" + center(r).joinToString(".") { it.name } + "/" + end(r).joinToString(".") { it.name }
        }
    }

    companion object {
        const val MAX_COMPOSER = 4
        private const val PREFIX = "v2|"
        private const val PREFIX3 = "v3|"

        /** 3.5.4：下排和文字区同一排，最多放 [MAX_LOWER] 个，不然文字区太窄。 */
        const val MAX_LOWER = 2
        fun cap(row: Row): Int = when { row.group == Group.TOP -> HomeItem.entries.size; row == Row.LOWER -> MAX_LOWER; else -> MAX_COMPOSER }

        val DEFAULT = HomeLayout(mapOf(
            Row.TOP to Sides(listOf(HomeItem.MENU, HomeItem.MODEL, HomeItem.CHARACTER), listOf(HomeItem.AUTO_SPEAK, HomeItem.NEW_CHAT)),
            // 3.5.4（I-050，RJ 12-12）：输入框两层——上排 智能体 / 技能 / 思考 + 附件，下排 文字区 + 语音；速度移到顶部模型菜单。
            // 3.5.4 第 2 包：附件「+」改成输入框背后的抽屉（AttachTray），不再是按钮。
            // 3.6.6：顶栏新增 AUTO_SPEAK 圆按钮
            Row.UPPER to Sides(listOf(HomeItem.AGENT, HomeItem.SKILLS, HomeItem.THINK), emptyList()),
            Row.LOWER to Sides(emptyList(), listOf(HomeItem.VOICE)),
        ))

        fun rowsOf(group: Group): List<Row> = Row.entries.filter { it.group == group }

        /**
         * 读回存的布局。旧格式（r1）或坏掉的串 → 默认；缺的按钮放回默认位置（排满就放同组别的排）；
         * 每个按钮只出现一次，不在错的组里，排不超上限。
         */
        fun parse(text: String?): HomeLayout {
            if (text.isNullOrBlank()) return DEFAULT
            val v3 = text.startsWith(PREFIX3)
            if (!v3 && !text.startsWith(PREFIX)) return DEFAULT
            val seen = HashSet<HomeItem>()
            val rows = HashMap<Row, Sides>()
            for (part in text.removePrefix(if (v3) PREFIX3 else PREFIX).split('|')) {
                val colon = part.indexOf(':'); if (colon <= 0) continue
                val row = Row.entries.firstOrNull { it.name == part.substring(0, colon) } ?: continue
                if (row in rows) continue
                val halves = part.substring(colon + 1).split('/')
                fun items(s: String?): MutableList<HomeItem> = s.orEmpty().split('.').mapNotNull { n ->
                    HomeItem.entries.firstOrNull { it.name == n }?.takeIf { !it.retired && it.group == row.group && seen.add(it) }
                }.toMutableList()
                // v2：左/右；v3：左/中/右（中区只给顶栏，别的排的中区并到右边）
                val st = items(halves.getOrNull(0))
                val ce = if (v3) items(halves.getOrNull(1)) else mutableListOf()
                val en = items(halves.getOrNull(if (v3) 2 else 1))
                if (ce.isNotEmpty() && row.group != Group.TOP) { en.addAll(0, ce); ce.clear() }
                while (st.size + ce.size + en.size > cap(row)) {
                    val drop = when { en.isNotEmpty() -> en.removeAt(en.lastIndex); ce.isNotEmpty() -> ce.removeAt(ce.lastIndex); else -> st.removeAt(st.lastIndex) }
                    seen.remove(drop)
                }
                rows[row] = Sides(st, en, ce)
            }
            var out = HomeLayout(Row.entries.associateWith { rows[it] ?: Sides() })
            for (item in HomeItem.entries) {
                if (item in seen || item.retired) continue
                val def = DEFAULT.placeOf(item)!!
                val tries = listOf(def.row) + rowsOf(item.group).filter { it != def.row }
                val row = tries.firstOrNull { out.count(it) < cap(it) } ?: return DEFAULT
                val zone = if (row == def.row) def.zone else Zone.START
                out = out.move(item, row, zone, if (row == def.row) def.pos else Int.MAX_VALUE)
            }
            return out
        }
    }
}

/** 主页上能换位置的按钮。 */
enum class HomeItem(val group: HomeLayout.Group, val retired: Boolean = false) {
    MENU(HomeLayout.Group.TOP),
    MODEL(HomeLayout.Group.TOP),
    CHARACTER(HomeLayout.Group.TOP),
    NEW_CHAT(HomeLayout.Group.TOP),
    AGENT(HomeLayout.Group.COMPOSER),
    SKILLS(HomeLayout.Group.COMPOSER),
    /** 3.5.4 第 2 包：附件改成输入框背后可拉出的抽屉（拍照 / 相册 / 文件），不再占按钮位。 */
    ATTACH(HomeLayout.Group.COMPOSER, retired = true),
    THINK(HomeLayout.Group.COMPOSER),
    /** 3.5.4：速度移到顶部模型菜单（三档切换），不再是输入框按钮；名字留着，旧布局串里的 SPEED 读回时丢掉。 */
    SPEED(HomeLayout.Group.COMPOSER, retired = true),
    VOICE(HomeLayout.Group.COMPOSER),
    AUTO_SPEAK(HomeLayout.Group.TOP),
}
