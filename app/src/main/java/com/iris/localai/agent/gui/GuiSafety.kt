package com.iris.localai.agent.gui

/** What happens with one action before it runs. */
sealed interface GuiVerdict {
    data object Allow : GuiVerdict
    /** Ask the user first (one tap: 允许 / 拒绝). */
    data class Confirm(val reason: String) : GuiVerdict
    /** Never done by the agent; the user is asked to take over. */
    data class Block(val reason: String) : GuiVerdict
}

/**
 * Safety rules for GUI actions. Conservative on purpose: money, sending, deleting, permissions and
 * typing into password fields never happen silently.
 */
object GuiSafety {
    /** Words on a tapped element that mean "this commits something". */
    val SENSITIVE_WORDS = listOf(
        "支付", "付款", "转账", "收款", "提现", "充值", "购买", "下单", "提交订单", "确认订单", "结算",
        "删除", "清空", "卸载", "注销", "退出登录", "格式化", "恢复出厂",
        "发送", "发布", "发表", "转发", "评论",
        "授权", "允许", "同意", "开启权限", "安装",
        "pay", "purchase", "buy", "checkout", "send", "post", "delete", "remove", "uninstall", "install", "allow", "authorize",
    )

    /** Apps the agent never operates by itself (payment and banking) — the user takes over there. */
    val PROTECTED_PACKAGE_HINTS = listOf(
        "com.eg.android.alipaygphone", "bank", "wallet", "com.unionpay",
        // 4.0.2（安全 A7）：国内主要银行 / 支付 / 数字人民币
        "alipay", "icbc", "chinamworld", "cmbchina", "cmb.pb", "psbc", "pingan.paces", "citic", "spdb", "cmbc",
        "cib.cibmb", "cebbank", "cgbchina", "jrapp", "dcep", "ecny", "paypal",
    )

    /** 4.0.2（A7）：按名字启动时认出支付 / 银行 App（「打开云闪付」以前绕过了包名规则）。 */
    val PROTECTED_APP_NAMES = listOf(
        "支付宝", "云闪付", "银行", "钱包", "数字人民币", "京东金融", "财付通", "掌上生活", "手机银行",
        "alipay", "paypal", "bank", "wallet",
    )

    /** 4.0.2（A7）：有支付页的常用 App，进到支付 / 转账页面就交给用户。 */
    val PAY_PAGE_APPS = listOf("com.tencent.mm", "com.tencent.mobileqq", "com.taobao.taobao", "com.tmall", "com.sankuai.meituan",
        "me.ele", "com.jingdong.app.mall", "com.xunmeng.pinduoduo", "com.ss.android.ugc.aweme", "com.sdu.didi", "com.autonavi")
    // 只认支付 / 转账页面自己才有的字（聊天里的「[转账]」消息、加号面板的「转账」格子不算；点它们另有 SENSITIVE_WORDS 先问）
    val PAY_PAGE_WORDS = listOf("确认支付", "立即支付", "立即付款", "支付密码", "收付款", "付款码", "转账金额", "确认转账", "塞钱进红包", "免密支付")

    /** 4.0.2（A7）：回车会直接发出去的 App（聊天、社交）。 */
    val SEND_APPS = listOf("com.tencent.mm", "com.tencent.mobileqq", "com.tencent.wework", "com.alibaba.android.rimet", "com.ss.android.lark",
        "com.sina.weibo", "com.ss.android.ugc.aweme", "com.xingin.xhs", "org.telegram", "com.whatsapp")

    /** 4.0.2（A7）：系统的权限 / 安装页面：点之前先问。 */
    val SYSTEM_GATE_PACKAGES = listOf("com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.android.packageinstaller", "com.google.android.packageinstaller")

    fun protectedName(app: String): Boolean {
        val a = app.trim().lowercase()
        return PROTECTED_PACKAGE_HINTS.any { it in a } || PROTECTED_APP_NAMES.any { it in a }
    }

    /** 屏幕上出现支付 / 转账字样（只在 [PAY_PAGE_APPS] 里看）。 */
    fun payPage(pkg: String, elements: List<UiElement>): String? {
        if (PAY_PAGE_APPS.none { pkg.startsWith(it) }) return null
        for (e in elements) { val l = e.label; PAY_PAGE_WORDS.firstOrNull { it in l }?.let { return it } }
        return null
    }

    /** words in the model's stated intent (its thought) that make a tap / enter need the user's OK. */
    val INTENT_WORDS = listOf("确认支付", "支付", "付款", "转账", "购买", "下单", "发送", "删除", "pay", "send", "delete")

    fun intentWord(thought: String?): String? {
        val l = thought.orEmpty().lowercase()
        if (l.isBlank()) return null
        return INTENT_WORDS.firstOrNull { w ->
            if (w.all { it in 'a'..'z' }) Regex("(?<![a-z])${Regex.escape(w)}(?![a-z])").containsMatchIn(l) else w in l
        }
    }

    fun review(action: GuiAction, elements: List<UiElement>, screenW: Int, screenH: Int, foregroundPkg: String?, thought: String? = null): GuiVerdict {
        val pkg = foregroundPkg.orEmpty().lowercase()
        val protectedApp = pkg.isNotEmpty() && PROTECTED_PACKAGE_HINTS.any { it in pkg }
        // 4.0.2（A7）：微信 / 淘宝等进到支付页，和银行 App 一样交给用户
        val payWord = if (protectedApp) null else payPage(pkg, elements)
        if (payWord != null && action !is GuiAction.Launch && action !is GuiAction.Back && action !is GuiAction.Home)
            return GuiVerdict.Block("支付页面（「$payWord」）由你自己操作")
        return when (action) {
            is GuiAction.Tap, is GuiAction.LongPress, is GuiAction.DoubleTap -> {
                val at = when (action) { is GuiAction.Tap -> action.at; is GuiAction.LongPress -> action.at; is GuiAction.DoubleTap -> action.at; else -> null }!!
                if (protectedApp) return GuiVerdict.Block("支付/银行类应用由你自己操作")
                (action as? GuiAction.Tap)?.note?.let { return GuiVerdict.Confirm("模型标记为重要操作：$it") }
                val (x, y) = CoordMap.toPixels(at, screenW, screenH)
                val hit = UiTreeSerializer.hit(elements, x, y)
                val word = hit?.label?.let { sensitiveWord(it) }
                if (word != null) return GuiVerdict.Confirm("将点击「${hit.label}」（含「$word」）")
                // 4.0.2（A7）：系统权限 / 安装页上的点击都先问
                if (SYSTEM_GATE_PACKAGES.any { pkg.startsWith(it) }) return GuiVerdict.Confirm("将在系统权限 / 安装页面上点击")
                // 4.0.2（A7）：聊天类 App 里点到没有文字的按钮（常是发送）先问
                if (SEND_APPS.any { pkg.startsWith(it) } && hit != null && hit.label.isBlank() && hit.node.clickable) return GuiVerdict.Confirm("将点击一个没有文字说明的按钮")
                intentWord(thought)?.let { GuiVerdict.Confirm("将执行「${action.label()}」，意图含「$it」") } ?: GuiVerdict.Allow
            }
            GuiAction.Enter -> intentWord(thought)?.let { GuiVerdict.Confirm("将按回车提交，意图含「$it」") }
                // 4.0.2（A7）：聊天 App 里回车就是发出去
                ?: if (SEND_APPS.any { pkg.startsWith(it) }) GuiVerdict.Confirm("在聊天应用里按回车会直接发送") else GuiVerdict.Allow
            is GuiAction.Type -> {
                if (protectedApp) return GuiVerdict.Block("支付/银行类应用由你自己操作")
                val field = elements.firstOrNull { it.node.editable && it.node.focused }?.node
                if (field?.password == true) return GuiVerdict.Block("密码由你自己输入")
                // 4.0.2（A7）：要输入身份证、银行卡、验证码、密码、密钥时先问
                com.iris.localai.memory.PiiGuard.find(action.text)?.let { GuiVerdict.Confirm("将输入${it.zh}") } ?: GuiVerdict.Allow
            }
            is GuiAction.Swipe, is GuiAction.Scroll -> if (protectedApp) GuiVerdict.Block("支付/银行类应用由你自己操作") else GuiVerdict.Allow
            is GuiAction.Launch -> if (protectedName(action.app)) GuiVerdict.Block("支付/银行类应用由你自己操作") else GuiVerdict.Allow
            else -> GuiVerdict.Allow
        }
    }

    fun sensitiveWord(label: String): String? {
        val l = label.lowercase()
        return SENSITIVE_WORDS.firstOrNull { w ->
            if (w.all { it in 'a'..'z' }) Regex("(?<![a-z])${Regex.escape(w)}(?![a-z])").containsMatchIn(l) else w in l
        }
    }
}
