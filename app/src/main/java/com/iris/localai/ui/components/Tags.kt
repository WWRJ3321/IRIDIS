package com.iris.localai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iris.localai.ui.motion.selectTint
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisStroke
import com.iris.localai.ui.theme.IrisType

/**
 * 4.0.0 Beta6（U3）：全站标签只剩两种——
 *  · [IrisBadge] 只读的元数据（大小、引擎、适合你的手机、版本阶段…）：6 dp 小圆角、淡底、无描边、不能点；
 *  · [IrisChip] 能点的筛选 / 切换：胶囊形，看起来 [TagSpec.CHIP_HEIGHT_DP] 高，可点区域至少 [TagSpec.TOUCH_DP]；
 *    选中 = 主色淡底 + 发丝主色描边。
 * 一眼分清「能点」和「只看」。
 */
object TagSpec {
    const val BADGE_CORNER_DP = 6
    /** 有语义色的徽章底色透明度（无语义色时用次级底色）。 */
    const val BADGE_TONE_ALPHA = 0.12f
    const val CHIP_HEIGHT_DP = 30
    const val TOUCH_DP = 44
}

/** 只读徽章。[tone] = 语义色（成功 / 警告 / 主色…），null = 中性灰。 */
@Composable
fun IrisBadge(text: String, modifier: Modifier = Modifier, tone: Color? = null) {
    val c = Iris.colors
    Text(
        text, style = IrisType.micro.copy(fontWeight = FontWeight.Medium), color = tone ?: c.textSecondary, maxLines = 1, softWrap = false,
        modifier = modifier.clip(IrisRadius.xsShape)
            .background(tone?.copy(alpha = TagSpec.BADGE_TONE_ALPHA) ?: c.surfaceVariant)
            .padding(horizontal = IrisDimens.space6, vertical = 3.dp),
    )
}

/** 可点的筛选 / 切换芯片。[accentText] = 未选中时也用主色字（如自定义词条）。 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun IrisChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    accentText: Boolean = false,
) {
    val c = Iris.colors
    val bg = selectTint(if (selected) c.accentContainer else c.surfaceVariant)
    val fg = selectTint(if (selected) c.onAccentContainer else if (accentText) c.accent else c.textSecondary)
    val rim = selectTint(if (selected) c.accent.copy(alpha = 0.55f) else c.accent.copy(alpha = 0f))
    // 外层透明的可点区域撑到 44 dp 高，看得见的胶囊只有 30 dp（按下反馈画在胶囊上）
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        modifier
            .heightIn(min = TagSpec.TOUCH_DP.dp)
            .semantics { role = Role.Button; this.selected = selected }
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.heightIn(min = TagSpec.CHIP_HEIGHT_DP.dp)
                .clip(IrisRadius.pillShape)
                .background(bg)
                .indication(interaction, androidx.compose.foundation.LocalIndication.current)
                .border(IrisStroke.Hairline, rim, IrisRadius.pillShape)
                .padding(horizontal = IrisDimens.space12),
            contentAlignment = Alignment.Center,
        ) { Text(text, style = IrisType.labelSmall, color = fg, maxLines = 1) }
    }
}
