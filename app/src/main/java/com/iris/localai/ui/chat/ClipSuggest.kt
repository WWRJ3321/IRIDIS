package com.iris.localai.ui.chat

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.components.IrisPill
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.icons.IrisIcons
import com.iris.localai.ui.motion.IrisMotion
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisSpace
import com.iris.localai.ui.theme.IrisType
import kotlinx.coroutines.flow.first

/**
 * 3.4.0 猜你想贴：打开对话页 / 回到前台时，剪贴板里有「没提示过」的文字或图片，就在输入框上方出一个小胶囊。
 * 纯逻辑（单测覆盖）：同一内容只提示一次——指纹 = 复制时间 + 类型，只看剪贴板描述即可判断，
 * 不是新内容就不读正文（Android 13+ 读正文时系统会弹「已读取剪贴板」）。
 */
object ClipSuggest {
    const val PREVIEW_CHARS = 20
    const val PREFS = "clip_suggest"
    const val KEY_LAST = "last"

    fun fingerprint(timestamp: Long, mimeTypes: List<String>): String =
        timestamp.toString() + "|" + mimeTypes.map { it.lowercase() }.sorted().joinToString(",")

    fun isNew(fp: String?, last: String?): Boolean = !fp.isNullOrEmpty() && fp != last

    fun isImage(mimeTypes: List<String>): Boolean = mimeTypes.any { it.lowercase().startsWith("image/") }

    /** 前 20 个字（空白压成一个空格），超出加「…」。按码点截，不切断表情。 */
    fun preview(text: String): String {
        val t = text.trim().replace(Regex("\\s+"), " ")
        if (t.codePointCount(0, t.length) <= PREVIEW_CHARS) return t
        return t.substring(0, t.offsetByCodePoints(0, PREVIEW_CHARS)) + "…"
    }

    /** 值得提示：非空，且不是输入框里已有的内容。 */
    fun worth(text: String?, input: String): Boolean {
        val t = text?.trim().orEmpty()
        return t.isNotEmpty() && !input.contains(t)
    }

    /** 点了以后输入框里的文字：空 → 直接填；已有 → 接在后面（中间空一格）。 */
    fun merge(input: String, clip: String): String =
        when {
            input.isBlank() -> clip
            input.endsWith("\n") -> input + clip
            else -> input.trimEnd() + " " + clip
        }
}

sealed interface ClipOffer {
    data class Text(val text: String) : ClipOffer
    data class Image(val uri: Uri) : ClipOffer
}

/** 读剪贴板（主线程；需窗口已获焦点）。不是新内容 / 敏感内容 / 读不到 → null。 */
internal object ClipReader {
    fun read(ctx: Context, input: String): ClipOffer? = runCatching {
        val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return null
        if (!cm.hasPrimaryClip()) return null
        val d = cm.primaryClipDescription ?: return null
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            d.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true) return null
        val mimes = (0 until d.mimeTypeCount).map { d.getMimeType(it) }
        val fp = ClipSuggest.fingerprint(d.timestamp, mimes)
        val prefs = ctx.getSharedPreferences(ClipSuggest.PREFS, Context.MODE_PRIVATE)
        if (!ClipSuggest.isNew(fp, prefs.getString(ClipSuggest.KEY_LAST, null))) return null
        // 记下指纹再读：同一内容只读、只提示一次
        prefs.edit().putString(ClipSuggest.KEY_LAST, fp).apply()
        val item = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return null
        val uri = item.uri
        if (uri != null && ClipSuggest.isImage(mimes)) return ClipOffer.Image(uri)
        val text = item.text?.toString()
        if (!ClipSuggest.worth(text, input)) return null
        ClipOffer.Text(text!!.trim())
    }.getOrNull()
}

/** 输入框上方的「粘贴：…」胶囊。点 = 填入（图片作附件），× = 关掉。 */
@Composable
internal fun ClipSuggestPill(
    input: String,
    enabled: Boolean,
    onText: (String) -> Unit,
    onImage: (Uri) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val window = LocalWindowInfo.current
    var offer by remember { mutableStateOf<ClipOffer?>(null) }
    val inputNow by rememberUpdatedState(input)
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Android 10+ 只有获得焦点的窗口能读剪贴板：等焦点到了再读一次
            snapshotFlow { window.isWindowFocused }.first { it }
            ClipReader.read(ctx, inputNow)?.let { offer = it }
        }
    }
    val shown = offer
    AnimatedVisibility(
        visible = enabled && shown != null,
        enter = fadeIn(IrisMotion.enter()),
        exit = fadeOut(IrisMotion.standard()),
        modifier = modifier,
    ) {
        val o = shown ?: return@AnimatedVisibility
        val c = Iris.colors
        val label = when (o) {
            is ClipOffer.Text -> I18n.s(R.string.v340_clip_paste, ClipSuggest.preview(o.text))
            is ClipOffer.Image -> I18n.s(R.string.v340_clip_image)
        }
        IrisPill(
            modifier = Modifier.padding(bottom = IrisSpace.S).widthIn(max = 320.dp),
            height = 36.dp,
            onClick = {
                offer = null
                when (o) {
                    is ClipOffer.Text -> onText(o.text)
                    is ClipOffer.Image -> onImage(o.uri)
                }
            },
            onClickLabel = label,
        ) {
            Spacer(Modifier.width(IrisSpace.M))
            Icon(if (o is ClipOffer.Image) IrisIcons.Image else Icons.Outlined.ContentPaste, null, tint = c.textSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(IrisSpace.S))
            Text(label, style = IrisType.labelSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            PressableIcon(IrisIcons.Close, I18n.s(R.string.v340_clip_close), size = 32.dp, iconSize = 14.dp, tint = c.textSecondary) { offer = null }
        }
    }
}
