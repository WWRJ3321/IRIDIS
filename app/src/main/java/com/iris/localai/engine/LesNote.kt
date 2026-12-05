package com.iris.localai.engine

import com.iris.localai.I18n
import com.iris.localai.R

/**
 * 3.2.5 vc340：LES（专家流式）请求了但原生层没启用时（lesStatus = "skip: <原因>"），把原因给用户看，
 * 不只写 logcat、也不让界面以为在流式运行。纯函数（[skipReason]）便于测试。
 */
object LesNote {
    /** 请求了 LES 且原生返回 "skip: …" 时的原因；否则 null。 */
    fun skipReason(requested: Boolean, status: String?): String? {
        if (!requested || status == null || !status.startsWith("skip:")) return null
        return status.removePrefix("skip:").trim().ifEmpty { "?" }
    }

    fun skipNote(requested: Boolean, status: String?): String? =
        skipReason(requested, status)?.let { I18n.s(R.string.v340_les_skip, it) }
}
