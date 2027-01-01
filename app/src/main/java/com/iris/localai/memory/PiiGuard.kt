package com.iris.localai.memory

/**
 * 4.0.2（安全 M7）：高敏信息识别，纯规则、不联网。记忆不存这些；手机操作输入这些要先问。
 * 只认「一旦泄露就出事」的：身份证号、银行卡号、验证码、密码 / 口令、密钥与令牌。手机号、邮箱、生日不在内。
 * 纯函数，单测 V4000201Test。
 */
object PiiGuard {
    enum class Kind(val zh: String, val en: String) {
        ID_CARD("身份证号", "ID card number"),
        BANK_CARD("银行卡号", "bank card number"),
        OTP("验证码", "verification code"),
        PASSWORD("密码", "password"),
        SECRET("密钥或令牌", "API key / token"),
    }

    private val ID18 = Regex("(?<![0-9A-Za-z])[1-9]\\d{16}[0-9Xx](?![0-9A-Za-z])")
    private val CARD = Regex("(?<![0-9])(?:\\d[ -]?){15,18}\\d(?![0-9])")
    private val OTP = Regex("(?i)(验证码|校验码|动态码|动态密码|短信码|\\botp\\b|verification code|security code)\\D{0,8}\\d{4,8}(?!\\d)")
    private val PASSWORD = Regex("(?i)(密码|口令|支付密码|登录密码|\\bpassword\\b|\\bpasswd\\b|\\bpwd\\b|\\bpin\\b)\\s*(?:是|为|:|：|=|\\bis\\b)\\s*\\S{3,}")
    private val SECRET = Regex("(?<![A-Za-z0-9])(?:sk-[A-Za-z0-9_-]{16,}|ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|gh[ousr]_[A-Za-z0-9]{20,}|AKIA[0-9A-Z]{16}|xox[abpr]-[A-Za-z0-9-]{10,}|AIza[0-9A-Za-z_-]{30,}|eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,})")

    /** 第一种命中的高敏信息；没有 = null。 */
    fun find(text: String?): Kind? {
        val t = text ?: return null
        if (t.isBlank()) return null
        if (SECRET.containsMatchIn(t)) return Kind.SECRET
        if (PASSWORD.containsMatchIn(t)) return Kind.PASSWORD
        if (OTP.containsMatchIn(t)) return Kind.OTP
        ID18.findAll(t).forEach { if (idChecksum(it.value)) return Kind.ID_CARD }
        CARD.findAll(t).forEach { m ->
            val d = m.value.filter { it.isDigit() }
            if (d.length in 16..19 && luhn(d)) return Kind.BANK_CARD
        }
        return null
    }

    fun idChecksum(id: String): Boolean {
        if (id.length != 18) return false
        val w = intArrayOf(7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2)
        var s = 0
        for (i in 0 until 17) { val c = id[i]; if (!c.isDigit()) return false; s += (c - '0') * w[i] }
        val check = "10X98765432"[s % 11]
        return id[17].uppercaseChar() == check
    }

    fun luhn(digits: String): Boolean {
        var sum = 0
        var dbl = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i] - '0'
            if (dbl) { d *= 2; if (d > 9) d -= 9 }
            sum += d; dbl = !dbl
        }
        return sum % 10 == 0 && digits.any { it != '0' }
    }

    /** 记忆拒收时给模型 / 界面的话。 */
    fun refusal(k: Kind): String = "sensitive info (${k.en}) is never saved to memory; if needed, save a hint without the value (e.g. only the last 4 digits)"
}

/** 4.0.2（M7）：哪些对话能改长期记忆。纯函数。 */
object MemoryScope {
    /** 无痕不写；角色卡对话不写（角色扮演里的话不是现实）。 */
    fun writable(incognito: Boolean, characterId: String?): Boolean = !incognito && characterId.isNullOrBlank()
}
