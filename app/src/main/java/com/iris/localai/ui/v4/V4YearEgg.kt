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

    /** 4000049：首次安装早于 2027-01-01（本机时区）才算「从 2026 一路用过来」；拿不到安装时间（null / ≤0）就不弹。 */
    fun installedBefore(firstInstallAt: Long?, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Boolean =
        firstInstallAt != null && firstInstallAt > 0L && firstInstallAt < FROM.atStartOfDay(zone).toInstant().toEpochMilli()

    /** 4000049：V4 开屏、此次更新、导览询问、导览都不在时才弹，免得几层弹窗叠在一起。 */
    fun othersClear(v4Up: Boolean, notesUp: Boolean, askTour: Boolean, tourUp: Boolean): Boolean =
        !v4Up && !notesUp && !askTour && !tourUp

    fun mayShow(today: java.time.LocalDate, versionName: String, shown: Boolean, firstInstallAt: Long?,
                zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Boolean =
        shouldShow(today, versionName, shown) && installedBefore(firstInstallAt, zone)
}

@Composable
fun V4YearEggPrompt() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(V4YearEgg.PREFS, android.content.Context.MODE_PRIVATE) }
    val installedAt = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime }.getOrNull() }
    var show by remember { mutableStateOf(V4YearEgg.mayShow(java.time.LocalDate.now(), BuildConfig.VERSION_NAME, prefs.getBoolean(V4YearEgg.KEY, false), installedAt)) }
    if (!show) return
    ConfirmDialog(
        I18n.s(R.string.b403_egg_title), I18n.s(R.string.b403_egg_msg), I18n.s(R.string.b403_egg_ok),
        onConfirm = {},
        onDismiss = { prefs.edit().putBoolean(V4YearEgg.KEY, true).apply(); show = false },
        destructive = false,
    )
}
