package com.iris.localai.ui.chat

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.data.AppSettings
import com.iris.localai.data.TokenLimit
import com.iris.localai.ui.components.GroupFootnote
import com.iris.localai.ui.components.IrisButton
import com.iris.localai.ui.components.IrisButtonStyle
import com.iris.localai.ui.components.IrisSheet
import com.iris.localai.ui.components.SheetHeader
import com.iris.localai.ui.components.SliderRow
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisType
import java.util.Locale

/** 3.3.6b：模型菜单 ›「即时参数」。值就是全局「生成」设置（改这里 = 改设置），下一条消息生效。 */
@Composable
internal fun LiveParamsSheet(
    s: AppSettings,
    shown: List<LiveParams.Param>,
    remote: Boolean,
    overridden: Boolean,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Iris.colors
    fun f2(v: Float) = String.format(Locale.US, "%.2f", v)
    IrisSheet(onDismiss = onDismiss) {
        SheetHeader(I18n.s(R.string.v336_live_params)) {
            IrisButton(I18n.s(R.string.settings_7468f3), { onUpdate { LiveParams.reset(it) } }, style = IrisButtonStyle.Text, compact = true, enabled = !LiveParams.isDefault(s))
        }
        Text(
            I18n.s(R.string.v336_live_hint) + if (remote) " " + I18n.s(R.string.v336_live_remote) else "",
            style = IrisType.caption, color = c.textTertiary,
            modifier = Modifier.padding(horizontal = IrisDimens.pageGutter, vertical = IrisDimens.space4),
        )
        shown.forEach { p ->
            when (p) {
                LiveParams.Param.TEMPERATURE ->
                    SliderRow(I18n.s(R.string.settings_c9bf0b), s.temperature, 0f..2f, f2(s.temperature)) { v -> onUpdate { it.copy(temperature = (v * 20).toInt() / 20f) } }
                LiveParams.Param.TOP_P ->
                    SliderRow("Top-P", s.topP, 0.05f..1f, f2(s.topP)) { v -> onUpdate { it.copy(topP = (v * 20).toInt() / 20f) } }
                LiveParams.Param.TOP_K ->
                    SliderRow("Top-K", s.topK.toFloat(), 0f..100f, if (s.topK == 0) I18n.s(R.string.ui_b15d91) else s.topK.toString()) { v -> onUpdate { it.copy(topK = v.toInt()) } }
                LiveParams.Param.MIN_P ->
                    SliderRow("Min-P", s.minP, 0f..0.3f, f2(s.minP)) { v -> onUpdate { it.copy(minP = (v * 100).toInt() / 100f) } }
                LiveParams.Param.REPEAT_PENALTY ->
                    SliderRow(I18n.s(R.string.settings_43a45e), s.repeatPenalty, 1f..1.5f, f2(s.repeatPenalty)) { v -> onUpdate { it.copy(repeatPenalty = (v * 100).toInt() / 100f) } }
                LiveParams.Param.MAX_NEW ->
                    SliderRow(I18n.s(R.string.settings_fa7b28), TokenLimit.toSlider(s.maxNewTokens, 8192, 256), 256f..8448f, TokenLimit.label(s.maxNewTokens, " tokens")) { v -> onUpdate { it.copy(maxNewTokens = TokenLimit.fromSlider(v, 8192, 256)) } }
            }
        }
        if (overridden) GroupFootnote(I18n.s(R.string.v336_live_override))
    }
}
