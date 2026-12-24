package com.iris.localai.ui.markdown

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.ui.theme.IrisFontSize
import com.iris.localai.ui.theme.IrisSpace
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.appendInlineContent
import com.iris.localai.agent.core.Citations
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.localai.ui.components.PressableIcon
import com.iris.localai.ui.theme.Iris
import com.iris.localai.ui.theme.IrisColors
import com.iris.localai.ui.theme.IrisDimens
import com.iris.localai.ui.theme.IrisRadius
import com.iris.localai.ui.theme.IrisType
import com.iris.localai.ui.theme.LocalChatTextScale
import com.iris.localai.ui.theme.chatScaled
import com.iris.localai.ui.theme.clipDraw
import kotlinx.coroutines.delay
import com.iris.localai.ui.icons.IrisIcons

/**
 * Renders Markdown. While [streaming], parsing is incremental (only the tail after the last
 * finished block is re-parsed per token, finished blocks keep their instances and skip
 * recomposition). Finished messages come from a shared LRU cache, so scrolling never re-parses.
 */
@Composable
fun Markdown(
    text: String,
    modifier: Modifier = Modifier,
    textColor: androidx.compose.ui.graphics.Color? = null,
    streaming: Boolean = false,
) {
    val incremental = remember { IncrementalMarkdown() }
    val blocks = remember(text, streaming) { if (streaming) incremental.parse(text) else MarkdownCache.get(text) }
    val c = Iris.colors
    val color = textColor ?: c.text
    // a finished reply that is one whole HTML document previews as a page (when 渲染网页代码 is on).
    val wholeHtml = remember(text, streaming) { !streaming && HtmlBlocks.wholeDocument(text) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(com.iris.localai.ui.theme.MdScale.BLOCK_GAP_DP.dp)) { // Beta6（U4）：块间 8 → 10 dp
        if (wholeHtml) HtmlCodeBlock(text.trim(), HtmlBlocks.Kind.HTML) { blocks.forEach { Block(it, c, color) } }
        // 3.7.5（RJ 12-19 对比 Claude）：生成中最后一段的最新几个字淡入（墨水晕开），停下来很快变实。
        else blocks.forEachIndexed { i, b -> Block(b, c, color, fadeTail = streaming && i == blocks.lastIndex) }
    }
}

private const val CITE_TAG = "iris.cite"

/** One block's inline Markdown, with citation badges as inline content. */
@Composable
private fun InlineText(text: String, c: IrisColors, style: TextStyle, modifier: Modifier = Modifier, fadeTail: Boolean = false) {
    val a0 = rememberInline(text, c)
    val reduce = com.iris.localai.ui.theme.LocalReduceMotion.current
    // 4.0.0 Beta6 第6包：每批新字各自从淡到实走一次（按自己的年龄），已经变实的字不再被压灰——
    // 以前每来一批字整条尾巴从 0 重来，出字快时一直一亮一暗（RJ 12-24「一直闪」）。
    // 这一段不再是最后一段时不再记新批次，剩下的照常走完，不会「啪」一下变黑。
    val batches = remember { mutableStateListOf<StreamFade.Batch>() }
    var lastLen by remember { mutableIntStateOf(a0.length) }
    var now by remember { mutableLongStateOf(0L) }
    if (!reduce) LaunchedEffect(a0.length, fadeTail) {
        val t0 = withFrameNanos { it }
        val len = a0.length
        if (len < lastLen) batches.clear()
        else if (fadeTail && len > lastLen) batches.add(StreamFade.Batch(lastLen, len, t0))
        lastLen = len
        now = t0
        while (batches.isNotEmpty()) {
            now = withFrameNanos { it }
            batches.removeAll { (now - it.bornNanos) / 1_000_000L >= StreamFade.SETTLE_MS }
        }
    }
    val a = if (reduce || batches.isEmpty()) a0 else StreamFade.applyAged(a0, style.color, batches.toList(), now)
    val f = LocalChatTextScale.current
    val cites = remember(a, c, f) {
        a.getStringAnnotations(CITE_TAG, 0, a.length).associate { r ->
            val parts = r.item.split('\u0001')
            val num = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val url = parts.getOrNull(2).orEmpty()
            r.item to androidx.compose.foundation.text.InlineTextContent(
                androidx.compose.ui.text.Placeholder(
                    width = (CiteBadge.widthSp(num) * f).sp, height = (CiteBadge.HEIGHT_SP * f).sp,
                    placeholderVerticalAlign = androidx.compose.ui.text.PlaceholderVerticalAlign.TextCenter,
                ),
            ) { CitePill(num, url, c, f) }
        }
    }
    // 4.0.0 Beta6（U4）：行内代码画成圆角浅底小胶囊（以前是 SpanStyle 背景，直角）。
    val codeRanges = remember(a) { a.getStringAnnotations(INLINE_CODE_TAG, 0, a.length).map { it.start to it.end } }
    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val codeBg = c.surfaceVariant
    val codeRim = c.outline
    Text(
        a, style = style, inlineContent = cites,
        onTextLayout = { layout = it },
        modifier = if (codeRanges.isEmpty()) modifier else modifier.drawBehind {
            val l = layout ?: return@drawBehind
            val r = InlineCodeSpec.RADIUS_DP.dp.toPx()
            val padV = InlineCodeSpec.INSET_V_DP.dp.toPx()
            for ((s0, e0) in codeRanges) {
                val e = e0.coerceAtMost(l.layoutInput.text.length)
                if (s0 >= e) continue
                val first = l.getLineForOffset(s0)
                val last = l.getLineForOffset(e - 1)
                for (line in first..last) {
                    val x0 = if (line == first) l.getHorizontalPosition(s0, true) else l.getLineLeft(line)
                    val x1 = if (line == last) l.getHorizontalPosition(e, true) else l.getLineRight(line)
                    if (x1 - x0 < 1f) continue
                    val top = l.getLineTop(line) + padV
                    val bottom = l.getLineBottom(line) - padV
                    val tl = androidx.compose.ui.geometry.Offset(minOf(x0, x1), top)
                    val sz = androidx.compose.ui.geometry.Size(kotlin.math.abs(x1 - x0), (bottom - top).coerceAtLeast(1f))
                    drawRoundRect(codeBg, tl, sz, androidx.compose.ui.geometry.CornerRadius(r, r))
                    drawRoundRect(codeRim, tl, sz, androidx.compose.ui.geometry.CornerRadius(r, r), style = androidx.compose.ui.graphics.drawscope.Stroke(com.iris.localai.ui.theme.IrisStroke.Hairline.toPx()))
                }
            }
        },
    )
}

private const val INLINE_CODE_TAG = "iris.code"

/** 4.0.0 Beta6（U4）：行内代码小胶囊（纯常量，单测）。 */
object InlineCodeSpec {
    const val RADIUS_DP = 5f
    /** 胶囊比行高上下各收进这么多。 */
    const val INSET_V_DP = 2f
}

/** 3.1.1 citation badge sizes (sp, before the chat text scale). Pure. */
object CiteBadge {
    const val HEIGHT_SP = 15f
    /** 2 sp gap before the pill + 9 sp side padding + 6.5 sp per digit. */
    fun widthSp(n: Int): Float = 2f + 9f + 6.5f * n.coerceAtLeast(1).toString().length
}

@Composable
private fun CitePill(num: Int, url: String, c: IrisColors, f: Float) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Box(Modifier.fillMaxSize().padding(start = (2 * f).dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(50))
                .background(c.accent.copy(alpha = if (c.isDark) 0.22f else 0.12f))
                .clickable(enabled = url.isNotEmpty()) { runCatching { uri.openUri(url) } },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                num.toString(), color = c.accent, fontSize = (10.5f * f).sp, lineHeight = (11f * f).sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
                style = TextStyle(platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
            )
        }
    }
}

/** Builds (and remembers) the styled inline text of a block; keyed by content so equal text is never rebuilt. */
@Composable
private fun rememberInline(text: String, c: IrisColors): AnnotatedString {
    val f = LocalChatTextScale.current
    return remember(text, c, f) { inline(text, c, f) }
}

@Composable
private fun Block(block: MdBlock, c: IrisColors, color: androidx.compose.ui.graphics.Color, fadeTail: Boolean = false) {
    val f = LocalChatTextScale.current // 对话文字大小（只在对话页 ≠ 1）
    val body = remember(color, f) { IrisType.message.copy(color = color).chatScaled(f) }
    when (block) {
        is MdBlock.Heading -> {
            val head = when (block.level) { 1 -> IrisType.mdH1; 2 -> IrisType.mdH2; 3 -> IrisType.mdH3; else -> IrisType.message.copy(fontWeight = FontWeight.SemiBold) }
            InlineText(
                block.text, c,
                style = head.copy(color = color).chatScaled(f),
                modifier = Modifier.padding(top = (if (block.level <= 2) com.iris.localai.ui.theme.MdScale.HEAD_TOP_DP else com.iris.localai.ui.theme.MdScale.HEAD_TOP_SMALL_DP).dp), // 3.0.1 r2: more air above than below; Beta6（U4）：14 / 8 dp
                fadeTail = fadeTail,
            )
        }
        is MdBlock.Paragraph -> InlineText(block.text, c, style = body, fadeTail = fadeTail)
        is MdBlock.Code -> Box(Modifier.padding(vertical = com.iris.localai.ui.theme.MdScale.BLOCK_AIR_DP.dp)) {
            when (val kind = HtmlBlocks.kindOf(block)) {
                null -> CodeBlock(block, c)
                else -> HtmlCodeBlock(block.code, kind) { CodeBlock(block, c) }
            }
        }
        is MdBlock.Image -> MarkdownImage(block)
        // Beta6（U4）：引用块 = 浅底圆角容器 + 2.5 dp 圆头主色竖条（以前 3 dp 的 8 % 灰线几乎看不见）
        is MdBlock.Quote -> Row(
            Modifier.padding(vertical = com.iris.localai.ui.theme.MdScale.BLOCK_AIR_DP.dp).fillMaxWidth().height(IntrinsicSize.Min)
                .clip(IrisRadius.smallShape).background(c.surfaceVariant.copy(alpha = c.surfaceVariant.alpha * 0.45f))
                .padding(vertical = IrisDimens.space8),
        ) {
            Box(Modifier.padding(start = IrisDimens.space8).width(2.5.dp).fillMaxHeight().clip(RoundedCornerShape(50)).background(c.accent.copy(alpha = 0.55f)))
            Column(Modifier.padding(start = IrisDimens.space12, end = IrisDimens.space12), verticalArrangement = Arrangement.spacedBy(IrisDimens.space6)) {
                block.blocks.forEach { Block(it, c, c.textSecondary) }
            }
        }
        is MdBlock.ListItem -> Row(Modifier.padding(start = (block.depth * 18).dp)) {
            when (block.checked) {
                null -> Text(
                    block.marker, style = body.copy(color = c.textSecondary),
                    modifier = Modifier.widthIn(min = 22.dp),
                )
                else -> Icon(
                    if (block.checked) IrisIcons.CheckboxOn else IrisIcons.CheckboxOff, null,
                    tint = c.textSecondary, modifier = Modifier.padding(top = IrisDimens.space4, end = IrisDimens.space6).size(18.dp),
                )
            }
            InlineText(block.text, c, style = body, modifier = Modifier.weight(1f), fadeTail = fadeTail)
        }
        is MdBlock.Table -> Box(Modifier.padding(vertical = com.iris.localai.ui.theme.MdScale.BLOCK_AIR_DP.dp)) { TableBlock(block, c) }
        is MdBlock.Math -> MathBlock(block, c, color)
        MdBlock.Rule -> Box(Modifier.fillMaxWidth().padding(vertical = IrisDimens.space4).height(1.dp).background(c.outline))
    }
}

private fun inline(text: String, c: IrisColors, f: Float = 1f): AnnotatedString = buildAnnotatedString {
    fun emit(nodes: List<MdInline>) {
        nodes.forEach { n ->
            when (n) {
                is MdInline.Text -> append(n.text)
                is MdInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { emit(n.children) }
                is MdInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { emit(n.children) }
                is MdInline.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { emit(n.children) }
                is MdInline.Code -> {
                    // Beta6（U4）：底色改由 InlineText 画圆角胶囊，这里只标出范围
                    pushStringAnnotation(INLINE_CODE_TAG, "")
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = IrisFontSize.S.chatScaled(f))) { append("\u2009" + n.text + "\u2009") }
                    pop()
                }
                is MdInline.Math -> withStyle(SpanStyle(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic)) { append(TexText.render(n.tex)) }
                is MdInline.Link -> Citations.markNumber(n.text)?.let { num ->
                    // 3.1.1: a citation is a small rounded badge (inline content), not underlined superscript.
                    val id = "$CITE_TAG\u0001$num\u0001${n.url}"
                    pushStringAnnotation(CITE_TAG, id)
                    appendInlineContent(id, "[$num]")
                    pop()
                } ?: withLink(
                    LinkAnnotation.Url(
                        n.url,
                        TextLinkStyles(SpanStyle(color = c.onAccentContainer, textDecoration = TextDecoration.Underline)),
                    ),
                ) { append(n.text) }
            }
        }
    }
    emit(InlineParser.parse(text))
}

@Composable
private fun CodeBlock(block: MdBlock.Code, c: IrisColors) {
    val clipboard = LocalClipboardManager.current
    val cf = LocalChatTextScale.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    val shape = IrisRadius.mediumShape
    // 3.3.4：clip 换成 clipDraw，只裁绘制不裁命中测试（长内容远处也能点）。
    // 3.3.5：宽度锁在消息宽度内（boundedWidth），矩形 clipToBounds 兜底，长行只在块内横向滑动。
    Column(Modifier.boundedWidth().clipToBounds().clipDraw(shape).background(c.codeBackground).border(IrisDimens.hairline, c.outline, shape)) {
        // Beta6（U4）：独立的顶栏——底色比代码区深 / 浅一阶，下边一条发丝线；左边小圆点 + 大写语言名。
        val headerBg = com.iris.localai.ui.theme.SoftLook.mix(c.codeBackground, c.text, if (c.isDark) 0.05f else 0.035f)
        Row(
            Modifier.fillMaxWidth().background(headerBg)
                .drawBehind { drawLine(c.outline, androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height), com.iris.localai.ui.theme.IrisStroke.Hairline.toPx()) }
                .padding(start = IrisSpace.M, end = IrisDimens.space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(c.accent.copy(alpha = 0.7f)))
            Spacer(Modifier.width(IrisDimens.space8))
            Text(
                block.language.ifBlank { "text" }.uppercase(), color = c.textTertiary, fontSize = IrisFontSize.XS,
                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp, modifier = Modifier.weight(1f),
            )
            PressableIcon(
                if (copied) IrisIcons.Check else IrisIcons.Copy,
                contentDescription = if (copied) I18n.s(R.string.chat_52e6ab) else I18n.s(R.string.markdown_224996), size = 36.dp, iconSize = IrisDimens.space16, tint = c.textSecondary,
            ) {
                clipboard.setText(AnnotatedString(block.code))
                copied = true
            }
        }
        // 长代码默认折叠，回复里不再一屏屏都是代码；生成中不折叠
        val lines = remember(block.code) { block.code.count { it == '\n' } + 1 }
        val foldable = block.closed && lines > CODE_FOLD_LINES
        var expanded by remember(block.code) { mutableStateOf(false) }
        val shown = remember(block.code, expanded, foldable) {
            if (foldable && !expanded) block.code.lineSequence().take(CODE_PEEK_LINES).joinToString("\n") else block.code
        }
        // Beta6（U4）：轻量语法着色（关键字 / 字符串 / 注释 / 数字，颜色取当前主题）；生成中不着色，写完再上色。
        val palette = remember(c) { CodePalette.of(c) }
        val styled = remember(shown, block.language, block.closed, palette) {
            if (!block.closed) AnnotatedString(shown) else highlight(shown, block.language, palette)
        }
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().clipToBounds().horizontalScroll(rememberScrollState()).padding(start = IrisSpace.M, end = IrisSpace.M, top = IrisDimens.space8, bottom = if (foldable) IrisDimens.space4 else IrisDimens.space12)) {
                Text(
                    styled, fontFamily = FontFamily.Monospace, fontSize = IrisFontSize.XS.chatScaled(cf), lineHeight = 20.sp.chatScaled(cf), color = c.text,
                    softWrap = false,
                )
            }
            // Beta6（U4）：折叠着时底部渐隐，看得出下面还有
            if (foldable && !expanded) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(32.dp)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.codeBackground.copy(alpha = 0f), c.codeBackground))),
            )
        }
        if (foldable) {
            Text(
                if (expanded) I18n.s(R.string.md258_fold) else I18n.s(R.string.md258_unfold, lines),
                color = c.onAccentContainer, fontSize = IrisFontSize.S,
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }
                    .padding(start = IrisSpace.M, end = IrisSpace.M, top = IrisDimens.space4, bottom = IrisDimens.space12),
            )
        }
    }
}

/** 4.0.0 Beta6（U4）：代码着色用的四种颜色，全部由当前主题派生。 */
private data class CodePalette(val keyword: androidx.compose.ui.graphics.Color, val string: androidx.compose.ui.graphics.Color,
    val comment: androidx.compose.ui.graphics.Color, val number: androidx.compose.ui.graphics.Color) {
    companion object {
        fun of(c: IrisColors): CodePalette = CodePalette(
            keyword = c.onAccentContainer,
            string = com.iris.localai.ui.theme.SoftLook.mix(c.success, c.text, if (c.isDark) 0.2f else 0.35f),
            comment = c.textTertiary,
            number = com.iris.localai.ui.theme.SoftLook.mix(c.warning, c.text, if (c.isDark) 0.15f else 0.3f),
        )
    }
}

private fun highlight(code: String, language: String, p: CodePalette): AnnotatedString {
    val spans = LiteSyntax.spans(code, language)
    if (spans.isEmpty()) return AnnotatedString(code)
    return buildAnnotatedString {
        append(code)
        for (s in spans) addStyle(
            when (s.kind) {
                LiteSyntax.Kind.KEYWORD -> SpanStyle(color = p.keyword, fontWeight = FontWeight.Medium)
                LiteSyntax.Kind.STRING -> SpanStyle(color = p.string)
                LiteSyntax.Kind.COMMENT -> SpanStyle(color = p.comment, fontStyle = FontStyle.Italic)
                LiteSyntax.Kind.NUMBER -> SpanStyle(color = p.number)
            },
            s.start, s.end,
        )
    }
}

/**
 * 3.3.5：代码块等宽内容的宽度上限。父级给了有限宽度就照用（= 消息宽度）；万一父级不限宽（嵌在可横滑的
 * 容器里），就按屏幕宽度封顶，绝不按最长一行把整块撑出屏幕。
 */
@Composable
private fun Modifier.boundedWidth(): Modifier {
    val screenPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.roundToPx()
    }
    return this.layout { measurable, constraints ->
        val w = CodeWidth.maxWidthPx(constraints.hasBoundedWidth, constraints.maxWidth, screenPx)
        val p = measurable.measure(androidx.compose.ui.unit.Constraints(minWidth = w, maxWidth = w, minHeight = constraints.minHeight, maxHeight = constraints.maxHeight))
        layout(p.width, p.height) { p.place(0, 0) }
    }
}

/** 3.3.5 代码块宽度上限（纯函数，单测）。 */
object CodeWidth {
    fun maxWidthPx(bounded: Boolean, parentMax: Int, screenPx: Int): Int = if (bounded) parentMax else screenPx.coerceAtLeast(0)
}

/** 超过这么多行的代码块折叠，只露前 [CODE_PEEK_LINES] 行。 */
internal const val CODE_FOLD_LINES = 40
internal const val CODE_PEEK_LINES = 20

/** 独立公式：转成 Unicode 文本，居中，过宽可横向滑动；长按复制原 LaTeX 由消息菜单负责。 */
@Composable
private fun MathBlock(block: MdBlock.Math, c: IrisColors, color: androidx.compose.ui.graphics.Color) {
    val text = remember(block.tex) { TexText.render(block.tex) }
    Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = IrisDimens.space4), contentAlignment = Alignment.Center) {
        Text(
            text, color = color, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic,
            fontSize = IrisFontSize.M.chatScaled(LocalChatTextScale.current), lineHeight = 26.sp.chatScaled(LocalChatTextScale.current), textAlign = TextAlign.Center, softWrap = false,
        )
    }
}

@Composable
private fun TableBlock(block: MdBlock.Table, c: IrisColors) {
    val cols = maxOf(block.header.size, block.rows.maxOfOrNull { it.size } ?: 0)
    val rows = listOf(block.header) + block.rows
    val shape = IrisRadius.mediumShape
    // 3.3.4：clip 换成 clipDraw，只裁绘制不裁命中测试（长内容远处也能点）。
    val scroll = rememberScrollState()
    // Beta6（U4）：表格比屏幕宽时，右（左）边缘渐隐，看得出能横着滑
    val fadeColor = c.chatBackground.copy(alpha = 1f)
    Box(Modifier.boundedWidth().clipToBounds().clipDraw(shape).border(IrisDimens.hairline, c.outline, shape)
        .drawWithContent {
            drawContent()
            val w = TableFade.WIDTH_DP.dp.toPx()
            if (scroll.canScrollForward) drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(fadeColor.copy(alpha = 0f), fadeColor.copy(alpha = TableFade.ALPHA)), startX = size.width - w, endX = size.width),
                topLeft = androidx.compose.ui.geometry.Offset(size.width - w, 0f), size = androidx.compose.ui.geometry.Size(w, size.height))
            if (scroll.canScrollBackward) drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(fadeColor.copy(alpha = TableFade.ALPHA), fadeColor.copy(alpha = 0f)), startX = 0f, endX = w),
                size = androidx.compose.ui.geometry.Size(w, size.height))
        }
        .horizontalScroll(scroll)) {
        GridLayout(columns = cols, headerColor = c.surfaceVariant, lineColor = c.outline, zebra = c.text.copy(alpha = TableFade.ZEBRA_ALPHA)) {
            rows.forEachIndexed { r, row ->
                for (col in 0 until cols) {
                    val align = when (block.align.getOrNull(col)) {
                        MdBlock.Align.CENTER -> TextAlign.Center
                        MdBlock.Align.END -> TextAlign.End
                        else -> TextAlign.Start
                    }
                    InlineText(
                        row.getOrElse(col) { "" }, c,
                        style = TextStyle(
                            fontSize = IrisFontSize.S, lineHeight = 20.sp, color = c.text, textAlign = align,
                            fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal,
                        ).chatScaled(),
                        modifier = Modifier.widthIn(max = 260.dp).padding(horizontal = IrisDimens.space12, vertical = IrisSpace.S),
                    )
                }
            }
        }
    }
}

/** 4.0.0 Beta6（U4）：表格横滑提示与斑马纹（纯常量，单测）。 */
object TableFade {
    const val WIDTH_DP = 20f
    const val ALPHA = 0.9f
    const val ZEBRA_ALPHA = 0.03f
}

/** Lays children out row-major in a grid where every column is as wide as its widest cell. */
@Composable
private fun GridLayout(
    columns: Int,
    headerColor: androidx.compose.ui.graphics.Color,
    lineColor: androidx.compose.ui.graphics.Color,
    zebra: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Transparent,
    content: @Composable () -> Unit,
) {
    // Row heights are known after layout; the draw pass of the same frame reads them.
    val metrics = remember { mutableStateOf(GridMetrics(0, emptyList())) }
    androidx.compose.ui.layout.Layout(
        content = content,
        modifier = Modifier.drawWithGrid(metrics, headerColor, lineColor, zebra),
    ) { measurables, constraints ->
        if (columns == 0) return@Layout layout(0, 0) {}
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity)
        val placeables = measurables.map { it.measure(loose) }
        val rowCount = (placeables.size + columns - 1) / columns
        val widths = IntArray(columns)
        val heights = IntArray(rowCount)
        placeables.forEachIndexed { i, p ->
            widths[i % columns] = maxOf(widths[i % columns], p.width, 64.dp.roundToPx())
            heights[i / columns] = maxOf(heights[i / columns], p.height)
        }
        val totalW = widths.sum()
        val totalH = heights.sum()
        val m = GridMetrics(heights.firstOrNull() ?: 0, heights.toList())
        if (metrics.value != m) metrics.value = m
        layout(totalW, totalH) {
            var y = 0
            for (r in 0 until rowCount) {
                var x = 0
                for (col in 0 until columns) {
                    val idx = r * columns + col
                    if (idx < placeables.size) placeables[idx].place(x, y)
                    x += widths[col]
                }
                y += heights[r]
            }
        }
    }
}

private data class GridMetrics(val headerHeight: Int, val rowHeights: List<Int>)

private fun Modifier.drawWithGrid(
    metrics: androidx.compose.runtime.State<GridMetrics>,
    headerColor: androidx.compose.ui.graphics.Color,
    lineColor: androidx.compose.ui.graphics.Color,
    zebra: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Transparent,
): Modifier = this.then(
    Modifier.drawBehind {
        val m = metrics.value
        drawRect(headerColor, size = androidx.compose.ui.geometry.Size(size.width, m.headerHeight.toFloat()))
        // Beta6（U4）：数据行隔行极浅底色
        if (zebra.alpha > 0f) {
            var zy = 0f
            m.rowHeights.forEachIndexed { r, h ->
                if (r > 0 && r % 2 == 0) drawRect(zebra, topLeft = androidx.compose.ui.geometry.Offset(0f, zy), size = androidx.compose.ui.geometry.Size(size.width, h.toFloat()))
                zy += h
            }
        }
        var y = 0f
        m.rowHeights.dropLast(1).forEach { h ->
            y += h
            drawLine(lineColor, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.dp.toPx())
        }
    },
)
