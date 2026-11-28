package com.iris.localai.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.MainActivity
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType

/**
 * 3.1.1 应用图标：启动入口是 manifest 里的三个 activity-alias（默认 / 夜色 / 极光），只开一个。
 * 切换时先开新的再关其余的，任何时刻都至少有一个启动入口。
 */
object AppIcons {
    enum class Variant(val alias: String, val icon: Int) {
        DEFAULT("LauncherDefault", R.mipmap.ic_launcher),
        NIGHT("LauncherNight", R.mipmap.ic_launcher_night),
        AURORA("LauncherAurora", R.mipmap.ic_launcher_aurora),
    }

    /** Enable [target] first, then disable every other alias. Pure. */
    fun plan(target: Variant): List<Pair<Variant, Boolean>> =
        listOf(target to true) + Variant.entries.filter { it != target }.map { it to false }

    /**
     * The icon in use from each alias's PackageManager state (0 = manifest default, 1 = on, 2 = off).
     * Only DEFAULT is on in the manifest; when nothing is on (should not happen) → DEFAULT. Pure.
     */
    fun resolve(states: Map<Variant, Int>): Variant {
        fun on(v: Variant): Boolean = when (states[v] ?: PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> v == Variant.DEFAULT
            else -> false
        }
        return Variant.entries.firstOrNull { it != Variant.DEFAULT && on(it) } ?: Variant.DEFAULT
    }

    private fun component(ctx: Context, v: Variant) =
        ComponentName(ctx.packageName, MainActivity::class.java.name.substringBeforeLast('.') + "." + v.alias)

    fun current(ctx: Context): Variant = runCatching {
        val pm = ctx.packageManager
        resolve(Variant.entries.associateWith { pm.getComponentEnabledSetting(component(ctx, it)) })
    }.getOrDefault(Variant.DEFAULT)

    fun apply(ctx: Context, target: Variant): Boolean = runCatching {
        val pm = ctx.packageManager
        for ((v, on) in plan(target)) {
            pm.setComponentEnabledSetting(
                component(ctx, v),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        // long-press shortcuts belong to the launcher entry: publish them again for the new one.
        com.iris.localai.widget.QuickLaunch.publishShortcuts(ctx)
        true
    }.getOrDefault(false)

    fun label(v: Variant): String = when (v) {
        Variant.DEFAULT -> I18n.s(R.string.v311_icon_default)
        Variant.NIGHT -> I18n.s(R.string.v311_icon_night)
        Variant.AURORA -> I18n.s(R.string.v311_icon_aurora)
    }
}

/** 外观 → 应用图标：三个图标预览，点一下切换。 */
@Composable
internal fun AppIconPicker() {
    val context = LocalContext.current
    val c = Iris.colors
    var cur by remember { mutableStateOf(AppIcons.current(context)) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = IrisDimens.rowPadding, vertical = IrisDimens.space12),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        AppIcons.Variant.entries.forEach { v ->
            val sel = v == cur
            val bmp = remember(v) { iconBitmap(context, v.icon) }
            Column(
                Modifier.width(84.dp).clip(IrisRadius.mediumShape)
                    .clickable {
                        if (!sel && AppIcons.apply(context, v)) {
                            cur = v
                            android.widget.Toast.makeText(context, I18n.s(R.string.v311_icon_done), android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    .padding(vertical = IrisDimens.space8),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val ring = if (sel) c.accent else c.outline.copy(alpha = 0f)
                androidx.compose.foundation.layout.Box(
                    Modifier.size(64.dp).border(2.dp, ring, IrisRadius.appIconShape).padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bmp != null) Image(bmp, AppIcons.label(v), Modifier.size(56.dp).clip(IrisRadius.appIconShape))
                    else androidx.compose.foundation.layout.Box(Modifier.size(56.dp).clip(IrisRadius.appIconShape).background(c.surfaceVariant))
                }
                Text(
                    AppIcons.label(v), style = IrisType.caption, color = if (sel) c.text else c.textSecondary,
                    maxLines = 1, modifier = Modifier.padding(top = IrisDimens.space6),
                )
            }
        }
    }
}

private fun iconBitmap(ctx: Context, res: Int): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val d = ctx.getDrawable(res) ?: return null
    val px = (56 * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(48)
    val b = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
    val cv = android.graphics.Canvas(b)
    d.setBounds(0, 0, px, px)
    d.draw(cv)
    b.asImageBitmap()
}.getOrNull()
