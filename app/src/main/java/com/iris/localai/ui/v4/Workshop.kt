package com.iris.localai.ui.v4

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.engine.resources.ThermalCutoff
import com.iris.localai.ui.chat.ChatViewModel
import com.iris.localai.ui.components.Chevron
import com.iris.localai.ui.components.Divider
import com.iris.localai.ui.components.ScrollBody
import com.iris.localai.ui.components.SectionTitle
import com.iris.localai.ui.components.SettingsGroup
import com.iris.localai.ui.components.SettingsRow
import com.iris.localai.ui.components.SubpageScaffold
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.theme.IrisDimens

/**
 * 4.0.0 Beta2 工坊 = 第二主页（RJ 12-20 15:26 / 15:27）。入口：侧边栏监控卡后面叠着的工坊卡（RJ 16:15，取代左滑），设置 › 系统 › 工坊。
 * 内容：食用方式、模型教学、跑分、个人信息、实用、好玩。
 */
object WorkshopNav {

    /** 「实用 / 好玩」的提示词：放进输入框，不直接发。 */
    data class Idea(val title: Int, val prompt: Int)
    val USEFUL = listOf(
        Idea(R.string.b402_ws_u1, R.string.b402_ws_u1p), Idea(R.string.b402_ws_u2, R.string.b402_ws_u2p),
        Idea(R.string.b402_ws_u3, R.string.b402_ws_u3p), Idea(R.string.b402_ws_u4, R.string.b402_ws_u4p),
        Idea(R.string.b402_ws_u5, R.string.b402_ws_u5p),
    )
    val FUN = listOf(
        Idea(R.string.b402_ws_f1, R.string.b402_ws_f1p), Idea(R.string.b402_ws_f2, R.string.b402_ws_f2p),
        Idea(R.string.b402_ws_f3, R.string.b402_ws_f3p),
    )
    val LESSONS = listOf(
        R.string.b402_ws_l1 to R.string.b402_ws_l1s, R.string.b402_ws_l2 to R.string.b402_ws_l2s,
        R.string.b402_ws_l3 to R.string.b402_ws_l3s, R.string.b402_ws_l4 to R.string.b402_ws_l4s,
        R.string.b402_ws_l5 to R.string.b402_ws_l5s, R.string.b402_ws_l6 to R.string.b402_ws_l6s,
    )

    fun gb(bytes: Long): String = String.format(java.util.Locale.ROOT, "%.1f GB", bytes / 1_073_741_824.0)
}

@Composable
fun WorkshopScreen(
    chat: ChatViewModel,
    onBack: () -> Unit,
    onOpenDownload: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenPerformance: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenGames: () -> Unit = {},
) {
    val context = LocalContext.current
    val ui by chat.state.collectAsStateWithLifecycle()
    var open by remember { mutableIntStateOf(-1) }
    val device = remember { deviceLine(context) }
    val put: (Int) -> Unit = { p -> chat.setDraft(I18n.s(p)); onBack() }
    SubpageScaffold(I18n.s(R.string.b402_ws), onBack) {
        ScrollBody {
            Spacer(Modifier.height(IrisDimens.space8))
            SectionTitle(I18n.s(R.string.b402_ws_howto))
            SettingsGroup {
                SettingsRow(I18n.s(R.string.b402_ws_h1), subtitle = I18n.s(R.string.b402_ws_h1s), icon = IrisIcons.Download, onClick = onOpenDownload, trailing = { Chevron() })
                Divider()
                SettingsRow(I18n.s(R.string.b402_ws_h2), subtitle = I18n.s(R.string.b402_ws_h2s), icon = IrisIcons.Cube, onClick = onOpenModels, trailing = { Chevron() })
                Divider()
                SettingsRow(I18n.s(R.string.b402_ws_h3), subtitle = I18n.s(R.string.b402_ws_h3s), icon = IrisIcons.Agent)
                Divider()
                SettingsRow(I18n.s(R.string.b402_ws_h4), subtitle = I18n.s(R.string.b402_ws_h4s), icon = IrisIcons.Voice)
            }
            SectionTitle(I18n.s(R.string.b402_ws_learn))
            SettingsGroup {
                WorkshopNav.LESSONS.forEachIndexed { i, (t, body) ->
                    if (i > 0) Divider()
                    SettingsRow(I18n.s(t), subtitle = if (open == i) I18n.s(body) else null, icon = IrisIcons.Info,
                        onClick = { open = if (open == i) -1 else i })
                }
                Divider()
                SettingsRow(I18n.s(R.string.b402_ws_guide), icon = IrisIcons.Spark, onClick = onOpenGuide, trailing = { Chevron() })
            }
            SectionTitle(I18n.s(R.string.b402_ws_bench))
            SettingsGroup {
                SettingsRow(I18n.s(R.string.b402_ws_bench), subtitle = I18n.s(R.string.b402_ws_bench_sub), icon = IrisIcons.Gauge, onClick = onOpenPerformance, trailing = { Chevron() })
            }
            SectionTitle(I18n.s(R.string.b402_ws_me))
            SettingsGroup {
                val temp = ThermalCutoff.lastTempC.let { if (it.isNaN()) batteryTemp(context) else it }
                SettingsRow(device.first, subtitle = I18n.s(R.string.b402_ws_device_sub, device.second, device.third,
                    if (temp.isNaN()) "—" else String.format(java.util.Locale.ROOT, "%.1f°C", temp)), icon = IrisIcons.Chip)
                Divider()
                SettingsRow(I18n.s(R.string.b402_ws_model), subtitle = ui.readyModel?.displayName ?: I18n.s(R.string.b402_ws_none), icon = IrisIcons.Cube, onClick = onOpenModels, trailing = { Chevron() })
                Divider()
                SettingsRow(I18n.s(R.string.b402_ws_memory), subtitle = I18n.s(R.string.b402_ws_memory_sub), icon = IrisIcons.Memory, onClick = onOpenMemory, trailing = { Chevron() })
            }
            SectionTitle(I18n.s(R.string.b402_ws_useful))
            SettingsGroup {
                // 4.0.0 Beta4 第 2 包：同声翻译悬浮窗（缺悬浮窗 / 麦克风权限时先申请）
                SettingsRow(I18n.s(R.string.b405_lt), subtitle = I18n.s(R.string.b405_lt_sub), icon = IrisIcons.Voice, onClick = { com.iris.localai.live.LiveTranslateActivity.open(context) }, trailing = { Chevron() })
                Divider()
                WorkshopNav.USEFUL.forEachIndexed { i, idea ->
                    if (i > 0) Divider()
                    SettingsRow(I18n.s(idea.title), subtitle = I18n.s(R.string.b402_ws_try), icon = IrisIcons.Edit, onClick = { put(idea.prompt) })
                }
            }
            SectionTitle(I18n.s(R.string.b402_ws_fun))
            SettingsGroup {
                // 4.0.0 Beta4：小游戏（一句话让模型写网页小游戏，内置 3 个示例）
                SettingsRow(I18n.s(R.string.b404_mg), subtitle = I18n.s(R.string.b404_mg_sub), icon = IrisIcons.Bolt, onClick = onOpenGames, trailing = { Chevron() })
                Divider()
                WorkshopNav.FUN.forEachIndexed { i, idea ->
                    if (i > 0) Divider()
                    SettingsRow(I18n.s(idea.title), subtitle = I18n.s(R.string.b402_ws_try), icon = IrisIcons.Spark, onClick = { put(idea.prompt) })
                }
                Divider()
                SettingsRow(I18n.s(R.string.b402_ws_f4), subtitle = I18n.s(R.string.b402_ws_f4s), icon = IrisIcons.Spark, onClick = { ChristmasSnow.startPreview(); onBack() })
            }
            Spacer(Modifier.height(IrisDimens.space16))
        }
    }
}

/** (品牌 型号 · 芯片, 内存, 可用空间) */
private fun deviceLine(context: android.content.Context): Triple<String, String, String> {
    val b = android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + android.os.Build.MODEL
    val soc = if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MODEL.takeIf { it.isNotBlank() && it != "unknown" } else null
    val mi = android.app.ActivityManager.MemoryInfo()
    runCatching { context.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(mi) }
    val free = runCatching { android.os.StatFs(context.filesDir.path).availableBytes }.getOrDefault(0L)
    return Triple(if (soc != null) "$b · $soc" else b, WorkshopNav.gb(mi.totalMem), WorkshopNav.gb(free))
}

private fun batteryTemp(context: android.content.Context): Float = runCatching {
    val t = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        ?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
    if (t == Int.MIN_VALUE) Float.NaN else t / 10f
}.getOrDefault(Float.NaN)
