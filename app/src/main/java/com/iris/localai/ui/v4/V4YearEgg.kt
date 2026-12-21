package com.iris.localai.ui.v4

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.iris.localai.BuildConfig
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.components.ConfirmDialog

/**
 * 4.0.0 Beta3（V4 计划第 17 条「V4 彩蛋：2027 年还在用 V4 就弹出来」）：2027-01-01 起第一次打开、装的还是 4.x，弹一次新年卡片。
 * 只弹一次（prefs「v4egg」）。纯判断在 [shouldShow]，单测。
 */
object V4YearEgg {
    const val PREFS = "v4egg"
    const val KEY = "shown_2027"
    val FROM: java.time.LocalDate = java.time.LocalDate.of(2027, 1, 1)

    fun shouldShow(today: java.time.LocalDate, versionName: String, shown: Boolean): Boolean =
        !shown && !today.isBefore(FROM) && V4Intro.major(versionName) == 4
}

@Composable
fun V4YearEggPrompt() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(V4YearEgg.PREFS, android.content.Context.MODE_PRIVATE) }
    var show by remember { mutableStateOf(V4YearEgg.shouldShow(java.time.LocalDate.now(), BuildConfig.VERSION_NAME, prefs.getBoolean(V4YearEgg.KEY, false))) }
    if (!show) return
    ConfirmDialog(
        I18n.s(R.string.b403_egg_title), I18n.s(R.string.b403_egg_msg), I18n.s(R.string.b403_egg_ok),
        onConfirm = {},
        onDismiss = { prefs.edit().putBoolean(V4YearEgg.KEY, true).apply(); show = false },
        destructive = false,
    )
}
