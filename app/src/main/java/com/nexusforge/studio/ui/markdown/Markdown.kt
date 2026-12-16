package com.nexusforge.studio.ui.markdown

import kotlin.math.max
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.CompositionLocalProvider
import com.nexusforge.studio.ui.rich.appendMathInline
import com.nexusforge.studio.ui.rich.MAX_NESTED_DEPTH
import com.nexusforge.studio.ui.rich.LocalIdPrefix
import com.nexusforge.studio.ui.rich.LocalRichDepth
import com.nexusforge.studio.ui.rich.GalleryBlockUi
import com.nexusforge.studio.ui.rich.ImageBlockUi
import com.nexusforge.studio.ui.rich.MathBlock
import com.nexusforge.studio.ui.rich.EmbeddedJsonBlock
import com.nexusforge.studio.ui.rich.RichBlockUi
import com.nexusforge.studio.richcontent.Align
import com.nexusforge.studio.richcontent.ParsedTable
import com.nexusforge.studio.richcontent.RichBlock
import com.nexusforge.studio.richcontent.RichContentParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.LocalTextStyle
import com.nexusforge.studio.richcontent.UrlPolicy
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import android.content.Context
import android.content.Intent
import android.net.Uri

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.nexusforge.studio.ui.components.CodeCard
import com.nexusforge.studio.ui.components.displayLanguage
import com.nexusforge.studio.ui.theme.MonoFamily

import kotlinx.coroutines.delay

/**
 * Lightweight Markdown renderer for AI/chat responses.
 *
 * Supported:
 * - # through #### headings
 * - **bold**
 * - *italic*
 * - ~~strikethrough~~
 * - `inline code`
 * - [links](url)
 * - unordered lists
 * - ordered lists
 * - blockquotes
 * - fenced code blocks
 * - streaming/incomplete code blocks
 *
 * This is intentionally dependency-free so it works with the existing Compose setup.
 */

/* -------------------------------------------------------------------------- */
/* Markdown model                                                             */
/* -------------------------------------------------------------------------- */

private sealed class MdBlock {

    data class Text(
        val content: String
    ) : MdBlock()

    data class Code(
        val language: String?,
        val code: String,
        val isOpen: Boolean
    ) : MdBlock()
}

/**
 * Text that opens [label](url) links when tapped. Only http, https and mailto are ever opened; anything else
 * (javascript:, file:, intent: …) is ignored. Text without links stays a plain, cheap Text.
 */
@Composable
private fun LinkText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    fontStyle: FontStyle? = null,
    textAlign: TextAlign? = null
) {
    val hasLinks = remember(text) { text.getStringAnnotations("URL", 0, text.length).isNotEmpty() }
    if (!hasLinks) {
        Text(text = text, modifier = modifier, style = style, fontWeight = fontWeight, fontStyle = fontStyle, textAlign = textAlign)
        return
    }
    val uriHandler = LocalUriHandler.current
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        modifier = modifier.pointerInput(text) {
            detectTapGestures { position ->
                val l = layout ?: return@detectTapGestures
                val offset = l.getOffsetForPosition(position)
                text.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { a ->
                    UrlPolicy.safe(a.item)?.let { url -> runCatching { uriHandler.openUri(url) } }
                }
            }
        },
        style = style,
        fontWeight = fontWeight,
        fontStyle = fontStyle,
        textAlign = textAlign,
        onTextLayout = { layout = it }
    )
}

/* -------------------------------------------------------------------------- */
/* Markdown patterns                                                          */
/* -------------------------------------------------------------------------- */

private val FENCE_LINE =
    Regex("^\\s*`{3,}\\s*([^\\s`]*)\\s*$")

private val HEADER_LINE =
    Regex("^\\s*(#{1,6})\\s+(.+?)\\s*$")

/** groups: 1 = indentation, 2 = marker, 3 = text */
private val BULLET_LINE =
    Regex("^(\\s*)([-*+])\\s+(.+)$")

/** groups: 1 = indentation, 2 = number, 3 = text */
private val NUMBERED_LINE =
    Regex("^(\\s*)(\\d+)[.)]\\s+(.+)$")

private val TASK_ITEM = Regex("^\\[([ xX])]\\s+(.*)$")

private val QUOTE_LINE =
    Regex("^\\s*>\\s?(.*)$")

private val HORIZONTAL_RULE =
    Regex("^\\s*([-*_])(?:\\s*\\1){2,}\\s*$")

/*
 * Inline Markdown parser.
 *
 * Order matters:
 * 1. links
 * 2. code
 * 3. bold
 * 4. strikethrough
 * 5. italic
 */
private val INLINE_TOKEN = Regex(
    "(`+)(.+?)\\1" +                                                       // 1,2  `code` (matching backtick runs)
        "|\\[([^\\]]+)]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)" +                 // 3,4  [label](url)
        "|\\*\\*(?=\\S)(.+?)(?<=\\S)\\*\\*" +                                // 5    **bold**
        "|__(?=\\S)(.+?)(?<=\\S)__" +                                       // 6    __bold__
        "|~~(.+?)~~" +                                                       // 7    ~~strike~~
        "|(?<![*\\w])\\*(?=[^\\s*])([^*\\n]+?)(?<![\\s*])\\*(?![*\\w])" +      // 8    *italic*
        "|(?<!\\w)_(?=[^\\s_])([^_\\n]+?)(?<![\\s_])_(?!\\w)" +                 // 9    _italic_ (never inside snake_case)
        "|\\$\\$(.+?)\\$\\$" +                                                // 10   $$math$$ inside a line
        "|\\$(?!\\s)([^$\\n]+?)(?<![\\s\\\\])\\$(?!\\d)" +                        // 11   $math$ (prices like "$5 and $6" are not math)
        "|\\\\\\((.+?)\\\\\\)" +                                               // 12   \( math \)
        "|(?i:<u>(.+?)</u>)" +                                               // 13   <u>underline</u>
        "|(?i:<sub>(.+?)</sub>)" +                                           // 14   <sub>
        "|(?i:<sup>(.+?)</sup>)" +                                           // 15   <sup>
        "|(?i:<mark>(.+?)</mark>)" +                                         // 16   <mark>
        "|(?i:<kbd>(.+?)</kbd>)" +                                           // 17   <kbd>
        "|(?i:(<br\\s*/?>))"                                                // 18   <br>
)

/* -------------------------------------------------------------------------- */
/* Markdown block parser                                                      */
/* -------------------------------------------------------------------------- */

/**
 * Converts the raw AI response into text/code blocks.
 *
 * Important streaming behavior:
 * If an opening fence has arrived but the closing fence has not arrived yet,
 * the remaining content becomes an open Code block instead of leaking the
 * backticks into the normal text renderer.
 */
private fun splitMarkdownBlocks(raw: String): List<MdBlock> {
    if (raw.isEmpty()) return emptyList()

    val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n")

    val blocks = mutableListOf<MdBlock>()
    val textBuffer = StringBuilder()

    fun flushText() {
        if (textBuffer.isNotEmpty()) {
            blocks += MdBlock.Text(
                content = textBuffer.toString().trimEnd('\n')
            )
            textBuffer.clear()
        }
    }

    var index = 0

    while (index < lines.size) {
        val fenceMatch = FENCE_LINE.matchEntire(lines[index])

        if (fenceMatch == null) {
            textBuffer.append(lines[index])

            if (index < lines.lastIndex) {
                textBuffer.append('\n')
            }

            index++
            continue
        }

        /* Opening fence */
        flushText()

        val language = fenceMatch
            .groupValues
            .getOrNull(1)
            ?.trim()
            ?.ifBlank { null }

        val codeLines = mutableListOf<String>()

        var cursor = index + 1
        var closed = false

        while (cursor < lines.size) {
            if (FENCE_LINE.matches(lines[cursor])) {
                closed = true
                break
            }

            codeLines += lines[cursor]
            cursor++
        }

        blocks += MdBlock.Code(
            language = language,
            code = codeLines.joinToString("\n").trimEnd(),
            isOpen = !closed
        )

        index = if (closed) {
            cursor + 1
        } else {
            lines.size
        }
    }

    flushText()

    return blocks
}

/* -------------------------------------------------------------------------- */
/* Inline renderer                                                            */
/* -------------------------------------------------------------------------- */

/**
 * Pure Kotlin Markdown inline renderer.
 *
 * This function deliberately does NOT call MaterialTheme, remember(), or any
 * other @Composable API. That prevents the compiler errors that occurred in
 * the previous Markdown.kt.
 */
private fun renderInline(
    line: String,
    codeBackground: Color,
    linkColor: Color = Color.Unspecified
): AnnotatedString = buildAnnotatedString { appendInline(line, codeBackground, linkColor) }

/**
 * Styles nest: code inside bold, a link whose label has italics, bold inside a list item.
 * Only code spans are verbatim (never re-parsed), exactly as in Markdown.
 */
private fun AnnotatedString.Builder.appendInline(line: String, codeBackground: Color, linkColor: Color) {
    var cursor = 0
    for (m in INLINE_TOKEN.findAll(line)) {
        if (m.range.first > cursor) append(line.substring(cursor, m.range.first))
        val g = m.groups
        when {
            g[2] != null -> {
                // CommonMark: one space of padding inside the backticks is not part of the code.
                var code = g[2]!!.value
                if (code.length > 2 && code.startsWith(" ") && code.endsWith(" ")) code = code.substring(1, code.length - 1)
                withStyle(SpanStyle(fontFamily = MonoFamily, background = codeBackground)) {
                    append(" ")
                    append(code)
                    append(" ")
                }
            }
            g[3] != null -> {
                // The URL is not shown, but it is kept as an annotation so a tap can open it (see LinkText).
                pushStringAnnotation("URL", g[4]?.value.orEmpty())
                withStyle(
                    SpanStyle(color = linkColor, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)
                ) { appendInline(g[3]!!.value, codeBackground, linkColor) }
                pop()
            }
            g[5] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInline(g[5]!!.value, codeBackground, linkColor) }
            g[6] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInline(g[6]!!.value, codeBackground, linkColor) }
            g[7] != null -> withStyle(SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough)) {
                appendInline(g[7]!!.value, codeBackground, linkColor)
            }
            g[8] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(g[8]!!.value, codeBackground, linkColor) }
            g[9] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(g[9]!!.value, codeBackground, linkColor) }
            g[10] != null -> appendMathInline(g[10]!!.value)
            g[11] != null -> appendMathInline(g[11]!!.value)
            g[12] != null -> appendMathInline(g[12]!!.value)
            g[13] != null -> withStyle(SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)) { appendInline(g[13]!!.value, codeBackground, linkColor) }
            g[14] != null -> withStyle(SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em)) { append(g[14]!!.value) }
            g[15] != null -> withStyle(SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em)) { append(g[15]!!.value) }
            g[16] != null -> withStyle(SpanStyle(background = Color(0x66FFD54F))) { appendInline(g[16]!!.value, codeBackground, linkColor) }
            g[17] != null -> withStyle(SpanStyle(fontFamily = MonoFamily, background = codeBackground)) { append(" " + g[17]!!.value + " ") }
            g[18] != null -> append("\n")
            else -> append(m.value)
        }
        cursor = m.range.last + 1
    }
    if (cursor < line.length) append(line.substring(cursor))
}

/* -------------------------------------------------------------------------- */
/* Tables                                                                     */
/* -------------------------------------------------------------------------- */

/** "•" for top-level items, "◦" for nested ones, and a box for - [ ] / - [x] task items. */
private fun bulletGlyph(indent: String, text: String): String {
    val task = TASK_ITEM.find(text.trim())
    return when {
        task != null -> if (task.groupValues[1].isBlank()) "☐" else "☑"
        indent.replace("\t", "    ").length >= 2 -> "◦"
        else -> "•"
    }
}

@Composable
private fun TaskBox(checked: Boolean, onToggle: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(5.dp)
    Box(
        Modifier.padding(end = 8.dp, top = 2.dp).size(18.dp).clip(shape)
            .background(if (checked) primary else Color.Transparent)
            .border(1.5.dp, if (checked) primary else MaterialTheme.colorScheme.outline, shape)
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(13.dp))
    }
}

private fun bulletText(text: String): String {
    val trimmed = text.trim()
    return TASK_ITEM.find(trimmed)?.groupValues?.get(2) ?: trimmed
}

@Composable
private fun TableRowCells(cells: List<String>, aligns: List<Align>, widths: List<Dp>, header: Boolean, codeBackground: Color, linkColor: Color) {
    Row {
        cells.forEachIndexed { c, cell ->
            Box(Modifier.width(widths[c]).padding(horizontal = 10.dp, vertical = 8.dp)) {
                LinkText(
                    text = renderInline(cell, codeBackground, linkColor),
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (header) FontWeight.Bold else null,
                    textAlign = when (aligns.getOrNull(c)) { Align.CENTER -> TextAlign.Center; Align.RIGHT -> TextAlign.End; else -> TextAlign.Start }
                )
            }
        }
    }
}

/**
 * A table that fits the screen: column widths follow the longest cell, are shrunk proportionally to the available
 * width (cell text wraps), and only scroll sideways when there are so many columns that even the minimum width
 * wouldn't fit. Column alignment comes from the separator row (:--  :-:  --:).
 */
@Composable
private fun MarkdownTable(table: ParsedTable, codeBackground: Color, linkColor: Color) {
    val outline = MaterialTheme.colorScheme.outline
    val shape = RoundedCornerShape(10.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        val prefs = (0 until table.columns).map { c ->
            val longest = (listOf(table.header) + table.rows).maxOf { (it.getOrNull(c) ?: "").length }
            (longest.coerceIn(4, 34) * 7 + 24).toFloat()
        }
        val total = prefs.sum()
        val avail = maxWidth.value
        val widths: List<Dp> = if (total <= avail) prefs.map { (it * avail / total).dp }
        else prefs.map { max(84f, it * avail / total).dp }
        Column(
            Modifier.clip(shape).border(1.dp, outline.copy(alpha = 0.7f), shape).horizontalScroll(rememberScrollState())
        ) {
            Box(Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) { TableRowCells(table.header, table.aligns, widths, true, codeBackground, linkColor) }
            table.rows.forEachIndexed { r, row ->
                HorizontalDivider(color = outline.copy(alpha = 0.5f))
                Box(Modifier.background(if (r % 2 == 1) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f) else Color.Transparent)) {
                    TableRowCells(row, table.aligns, widths, false, codeBackground, linkColor)
                }
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/* Markdown text                                                              */
/* -------------------------------------------------------------------------- */

@Composable
fun MarkdownText(
    raw: String,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false
) {
    val blocks = remember(raw) { RichContentParser.splitBlocks(raw) }
    val depth = LocalRichDepth.current
    val prefix = LocalIdPrefix.current

    val codeBackground = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)

    Column(modifier = modifier) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is RichBlock.Markdown -> MarkdownTextBlock(
                    content = block.text,
                    codeBackground = codeBackground,
                    linkColor = MaterialTheme.colorScheme.primary
                )

                is RichBlock.Code -> {
                    val live = isStreaming && block.open
                    if (depth > 0 && !live && block.language.equals("json", ignoreCase = true)) {
                        // Inside a component body a JSON fence may really be a component (the model nests them that way).
                        CompositionLocalProvider(LocalIdPrefix provides prefix + "b" + index + "/") {
                            EmbeddedJsonBlock(block.code, block.language, displayLanguage(block.language))
                        }
                    } else {
                        CodeCard(
                            code = block.code,
                            language = block.language,
                            title = displayLanguage(block.language),
                            live = live,
                            verb = if (live) "Writing" else null,
                            showShare = true,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }

                is RichBlock.Ui -> {
                    val live = isStreaming && block.open
                    if (depth >= MAX_NESTED_DEPTH) {
                        CodeCard(code = block.raw, language = "json", title = "JSON", showShare = false, modifier = Modifier.padding(vertical = 4.dp))
                    } else {
                        CompositionLocalProvider(LocalIdPrefix provides prefix + "b" + index + "/") { RichBlockUi(block.raw, open = live) }
                    }
                }

                is RichBlock.DisplayMath -> MathBlock(block.expr)

                is RichBlock.Images ->
                    if (block.images.size == 1) ImageBlockUi(block.images[0]) else GalleryBlockUi(block.images)
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/* Normal Markdown text block                                                 */
/* -------------------------------------------------------------------------- */

@Composable
private fun MarkdownTextBlock(
    content: String,
    codeBackground: Color,
    linkColor: Color
) {
    if (content.isBlank()) return

    SelectionContainer {

        Column {

            val lines = content
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .split("\n")

            var index = 0

            while (index < lines.size) {

                val rawLine = lines[index]

                /*
                 * Preserve paragraph separation without rendering empty
                 * Text composables.
                 */
                if (rawLine.isBlank()) {
                    index++
                    continue
                }

                val header =
                    HEADER_LINE.matchEntire(rawLine)

                val bullet =
                    BULLET_LINE.matchEntire(rawLine)

                val numbered =
                    NUMBERED_LINE.matchEntire(rawLine)

                val quote =
                    QUOTE_LINE.matchEntire(rawLine)

                val horizontalRule =
                    HORIZONTAL_RULE.matches(rawLine)

                
                val table = if (rawLine.contains('|')) RichContentParser.parseTable(lines, index) else null

                when {

                    /* Table (consumes several lines) */
                    table != null -> {
                        MarkdownTable(table, codeBackground, linkColor)
                        index += table.consumed - 1
                    }


                    /* ------------------------------------------------------ */
                    /* Horizontal rule                                         */
                    /* ------------------------------------------------------ */

                    horizontalRule -> {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }

                    /* ------------------------------------------------------ */
                    /* Heading                                                  */
                    /* ------------------------------------------------------ */

                    header != null -> {

                        val level =
                            header.groupValues[1].length

                        val headingText =
                            header.groupValues[2]
                                .trim()

                        val style =
                            when (level) {

                                1 ->
                                    MaterialTheme.typography
                                        .titleLarge

                                2 ->
                                    MaterialTheme.typography
                                        .titleMedium

                                3 ->
                                    MaterialTheme.typography
                                        .bodyLarge

                                else ->
                                    MaterialTheme.typography
                                        .bodyMedium
                            }

                        LinkText(
                            text = renderInline(
                                headingText,
                                codeBackground,
                                linkColor
                            ),
                            style = style,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(
                                top =
                                    if (level <= 2) {
                                        12.dp
                                    } else {
                                        8.dp
                                    },
                                bottom = 2.dp
                            )
                        )
                    }

                    /* ------------------------------------------------------ */
                    /* Bullet list                                              */
                    /* ------------------------------------------------------ */

                    bullet != null -> {

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = (4 + bullet.groupValues[1].replace("\t", "    ").length / 2 * 14).dp,
                                    top = 2.dp
                                ),
                            verticalAlignment =
                                Alignment.Top
                        ) {

                            val task = TASK_ITEM.find(bullet.groupValues[3].trim())
                            if (task != null) {
                                // A real, tappable checkbox. Its state is the reader's, not the text's.
                                var checked by rememberSaveable(bullet.groupValues[3]) { mutableStateOf(task.groupValues[1].isNotBlank()) }
                                TaskBox(checked) { checked = !checked }
                                LinkText(
                                    text = renderInline(bulletText(bullet.groupValues[3]), codeBackground, linkColor),
                                    style = if (checked) MaterialTheme.typography.bodyMedium.copy(
                                        textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    ) else MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Text(
                                    text = bulletGlyph(bullet.groupValues[1], bullet.groupValues[3]),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                                LinkText(
                                    text = renderInline(bulletText(bullet.groupValues[3]), codeBackground, linkColor),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    /* ------------------------------------------------------ */
                    /* Numbered list                                           */
                    /* ------------------------------------------------------ */

                    numbered != null -> {

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = (4 + numbered.groupValues[1].replace("\t", "    ").length / 2 * 14).dp,
                                    top = 2.dp
                                ),
                            verticalAlignment =
                                Alignment.Top
                        ) {

                            Text(
                                text =
                                    "${numbered.groupValues[2]}.",
                                style =
                                    MaterialTheme.typography
                                        .bodyMedium,
                                modifier =
                                    Modifier.padding(
                                        end = 8.dp
                                    )
                            )

                            LinkText(
                                text = renderInline(
                                    numbered.groupValues[3].trim(),
                                    codeBackground,
                                linkColor
                                ),
                                style =
                                    MaterialTheme.typography
                                        .bodyMedium,
                                modifier =
                                    Modifier.weight(1f)
                            )
                        }
                    }

                    /* ------------------------------------------------------ */
                    /* Blockquote                                               */
                    /* ------------------------------------------------------ */

                    quote != null -> {

                        // Consecutive "> " lines are ONE quote (the last line may be an attribution like "— Author").
                        val quoteLines = ArrayList<String>()
                        quoteLines += quote.groupValues[1]
                        while (index + 1 < lines.size) {
                            val next = QUOTE_LINE.matchEntire(lines[index + 1]) ?: break
                            quoteLines += next.groupValues[1]
                            index++
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 2.dp)
                        ) {
                            Row(modifier = Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.width(3.dp).fillMaxHeight()
                                ) {}
                                Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    for (ql in quoteLines) {
                                        val t = ql.trimStart()
                                        val attribution = t.startsWith("—") || t.startsWith("– ") || t.startsWith("-- ")
                                        if (ql.isBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                        } else {
                                            LinkText(
                                                text = renderInline(ql, codeBackground, linkColor),
                                                modifier = Modifier.fillMaxWidth(),
                                                style = if (attribution) MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant) else MaterialTheme.typography.bodyMedium,
                                                fontStyle = if (attribution) null else FontStyle.Italic,
                                                textAlign = if (attribution) TextAlign.End else null
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    /* ------------------------------------------------------ */
                    /* Normal paragraph                                         */
                    /* ------------------------------------------------------ */

                    else -> {

                        LinkText(
                            text = renderInline(
                                rawLine,
                                codeBackground,
                                linkColor
                            ),
                            style =
                                MaterialTheme.typography
                                    .bodyMedium,
                            modifier =
                                Modifier.padding(
                                    top = 2.dp,
                                    bottom = 1.dp
                                )
                        )
                    }
                }

                index++
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/* Sender-side content                                                        */
/* -------------------------------------------------------------------------- */

private val MENTION_TOKEN = Regex("(?<=^|\\s)@[\\w\\-./]+")

/** true when [raw] contains a fenced code block (the sender bubble then widens to fit it). */
fun containsCodeFence(raw: String): Boolean = raw.lineSequence().any { FENCE_LINE.matches(it) }

/**
 * What the user typed, as rich content: plain text with @file mentions picked out as small mono
 * chips, and any fenced code they pasted shown as a proper code card instead of raw backticks.
 */
@Composable
fun UserMessageText(
    raw: String,
    modifier: Modifier = Modifier
) {
    val blocks = remember(raw) { splitMarkdownBlocks(raw) }
    val mentionColor = MaterialTheme.colorScheme.primary
    val mentionBackground = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Code -> CodeCard(
                    code = block.code,
                    language = block.language,
                    title = displayLanguage(block.language),
                    showShare = false
                )

                is MdBlock.Text -> {
                    if (block.content.isNotBlank()) {
                        SelectionContainer {
                            Text(
                                text = remember(block.content, mentionColor) {
                                    buildAnnotatedString {
                                        var cursor = 0
                                        for (m in MENTION_TOKEN.findAll(block.content)) {
                                            append(block.content.substring(cursor, m.range.first))
                                            withStyle(
                                                SpanStyle(
                                                    color = mentionColor,
                                                    fontFamily = MonoFamily,
                                                    background = mentionBackground
                                                )
                                            ) { append(m.value) }
                                            cursor = m.range.last + 1
                                        }
                                        append(block.content.substring(cursor))
                                    }
                                },
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
        }
    }
}
