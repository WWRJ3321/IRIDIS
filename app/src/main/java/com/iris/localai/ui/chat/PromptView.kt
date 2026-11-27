package com.iris.localai.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.engine.PromptMessage
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.util.TokenEstimator

/** 3.1: 「发送给模型的提示内容」 as one quiet card per message instead of a monospace dump. */
@Composable
internal fun PromptViewBody(calls: List<List<PromptMessage>>) {
    Column(
        Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(IrisSpace.S),
    ) {
        if (calls.isEmpty()) {
            Text(I18n.s(R.string.v31_pv_none), style = IrisType.secondary, color = Iris.colors.textSecondary)
            return@Column
        }
        calls.forEachIndexed { i, msgs ->
            val tok = msgs.sumOf { TokenEstimator.message(it.content) }
            val head = if (calls.size > 1) I18n.s(R.string.v31_pv_call, i + 1, msgs.size, tok)
                else I18n.s(R.string.v31_pv_total, msgs.size, tok)
            Text(head, style = IrisType.caption, color = Iris.colors.textTertiary,
                modifier = Modifier.padding(top = if (i > 0) IrisSpace.S else 0.dp, start = IrisSpace.XS))
            msgs.forEach { PromptMessageCard(it) }
        }
    }
}

@Composable
private fun PromptMessageCard(m: PromptMessage) {
    var open by remember(m) { mutableStateOf(false) }
    val long = m.content.length > 400 || m.content.count { it == '\n' } > 8
    Column(
        Modifier.fillMaxWidth().clip(IrisRadius.mediumShape).background(Iris.colors.surfaceVariant)
            .then(if (long) Modifier.clickable { open = !open } else Modifier)
            .padding(horizontal = IrisSpace.M, vertical = IrisSpace.S),
        verticalArrangement = Arrangement.spacedBy(IrisSpace.XS),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(roleLabel(m.role), style = IrisType.labelSmall, color = Iris.colors.accent)
            Spacer(Modifier.weight(1f))
            Text(I18n.s(R.string.v31_pv_tok, TokenEstimator.message(m.content)), style = IrisType.caption, color = Iris.colors.textTertiary)
        }
        if (open || !long) SelectionContainer { Text(m.content, style = IrisType.body, color = Iris.colors.text) }
        else Text(m.content, style = IrisType.body, color = Iris.colors.text, maxLines = 6, overflow = TextOverflow.Ellipsis)
        if (long) Text(I18n.s(if (open) R.string.v31_pv_less else R.string.v31_pv_more), style = IrisType.caption, color = Iris.colors.textSecondary)
    }
}

@Composable
private fun roleLabel(r: String): String = when (r) {
    PromptMessage.SYSTEM -> I18n.s(R.string.v31_pv_system)
    PromptMessage.USER -> I18n.s(R.string.v31_pv_user)
    PromptMessage.ASSISTANT -> I18n.s(R.string.v31_pv_model)
    else -> r
}
