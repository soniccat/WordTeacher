package com.aglushkov.wordteacher.android_app.features.book

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.aglushkov.wordteacher.shared.features.article.views.textHighlightBackgroundColor
import com.aglushkov.wordteacher.shared.features.book.BookChunkAnnotations
import com.aglushkov.wordteacher.shared.general.addClickableText
import com.aglushkov.wordteacher.shared.model.BookAsset
import com.aglushkov.wordteacher.shared.model.BookBlock
import com.aglushkov.wordteacher.shared.model.BookChunk
import com.aglushkov.wordteacher.shared.model.BookLink
import com.aglushkov.wordteacher.shared.model.BookSpan
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.book_define
import wordteacher.shared.generated.resources.book_image
import kotlin.math.roundToInt

internal class BookChunkGeometry {
    var root by mutableStateOf<LayoutCoordinates?>(null)
    val blocks = mutableStateMapOf<BookBlock, LayoutCoordinates>()
    val textLayouts = mutableStateMapOf<BookBlock, TextLayoutResult>()

    fun pixelAt(offset: Int): Int? {
        val container = root?.takeIf { it.isAttached } ?: return null
        val block = blocks.keys.sortedBy { it.start }
            .firstOrNull { offset < it.end } ?: blocks.keys.maxByOrNull { it.end } ?: return null
        val coordinates = blocks[block]?.takeIf { it.isAttached } ?: return null
        val top = container.localPositionOf(coordinates, Offset.Zero).y
        val text = textLayouts[block]
        val lineTop = text?.let {
            it.getLineTop(it.getLineForOffset((offset - block.start).coerceIn(0, block.end - block.start)))
        } ?: 0f
        return (top + lineTop).roundToInt().coerceAtLeast(0)
    }

    fun offsetAt(scroll: Int): Int? {
        val container = root?.takeIf { it.isAttached } ?: return null
        val block = blocks.entries.filter { it.value.isAttached }.sortedBy { it.key.start }.firstOrNull {
            container.localPositionOf(it.value, Offset.Zero).y + it.value.size.height > scroll
        } ?: return blocks.keys.maxOfOrNull { it.end }
        val text = textLayouts[block.key] ?: return block.key.start
        val y = scroll - container.localPositionOf(block.value, Offset.Zero).y
        return block.key.start + text.getLineStart(text.getLineForVerticalPosition(y))
    }
}

private data class Cell(val id: Long, val span: Int)
private class BlockGroup(val rowId: Long?, val blocks: MutableList<BookBlock>)

@Composable
internal fun BookChunkContent(
    chunk: BookChunk,
    annotations: BookChunkAnnotations,
    fontSize: Int,
    geometry: BookChunkGeometry,
    asset: suspend (String) -> BookAsset?,
    onLink: (BookLink) -> Unit,
    onDefine: (Int) -> Unit,
) {
    val groups = remember(chunk) {
        buildList<BlockGroup> {
            for (block in chunk.style.blocks) {
                val row = block.ancestors.lastOrNull { it.tag == "tr" }?.elementId
                val prior = lastOrNull()
                if (row != null && prior?.rowId == row) prior.blocks.add(block)
                else add(BlockGroup(row, mutableListOf(block)))
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).onGloballyPositioned { geometry.root = it },
    ) {
        for (group in groups) {
            if (group.rowId == null) {
                val block = group.blocks.single()
                BookBlockText(chunk, block, annotations, fontSize, geometry, asset, onLink, onDefine)
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    val cells = group.blocks.groupBy { block ->
                        val parent = block.ancestors.lastOrNull { it.tag == "td" || it.tag == "th" }
                        Cell(parent?.elementId ?: block.elementId,
                            (parent?.attributes ?: block.attributes)["colspan"]?.toIntOrNull()?.coerceIn(1, 16) ?: 1)
                    }
                    for ((cell, blocks) in cells) {
                        val span = cell.span
                        Column(Modifier.weight(span.toFloat()).border(0.5.dp, MaterialTheme.colors.onSurface.copy(alpha = 0.22f))
                            .padding(horizontal = 6.dp)) {
                            for (block in blocks) {
                                BookBlockText(chunk, block, annotations, fontSize, geometry, asset, onLink, onDefine)
                            }
                        }
                    }
                }
            }
        }
        if (groups.isEmpty()) Spacer(Modifier.height(1.dp))
    }
}

@Composable
private fun BookBlockText(
    chunk: BookChunk,
    block: BookBlock,
    chunkAnnotations: BookChunkAnnotations,
    fontSize: Int,
    geometry: BookChunkGeometry,
    asset: suspend (String) -> BookAsset?,
    onLink: (BookLink) -> Unit,
    onDefine: (Int) -> Unit,
) {
    val palette = MaterialTheme.colors
    val isHeading = block.tag.length == 2 && block.tag[0] == 'h' && block.tag[1] in '1'..'6'
    val listItem = block.ancestors.lastOrNull { it.tag == "li" }
    val listIndent = (block.ancestors.count { it.tag == "li" } - 1).coerceIn(0, 6) * 16
    val raw = chunk.text.substring(block.start, block.end)
    val inherited = remember(block) {
        block.ancestors.fold(emptyMap<String, String>()) { styles, parent -> styles + parent.styles } + block.styles
    }
    val readingSize = cssSize(block.styles["font-size"], fontSize.toFloat())
        ?: if (isHeading) fontSize + (7 - block.tag.last().digitToInt()) * 1.5f else fontSize.toFloat()
    val isQuote = block.tag == "blockquote" || block.ancestors.any { it.tag == "blockquote" }
    val isPre = block.tag == "pre" || block.ancestors.any { it.tag == "pre" }
    val authorDirection = block.attributes["dir"] ?: inherited["direction"]
        ?: block.ancestors.lastOrNull { it.attributes["dir"] != null }?.attributes?.get("dir")
    val style = TextStyle(
        color = if (palette.isLight) cssColor(inherited["color"]) ?: palette.onSurface else palette.onSurface,
        fontSize = readingSize.sp,
        lineHeight = (cssLineHeight(inherited["line-height"], readingSize) ?: readingSize * 1.48f).sp,
        textAlign = when (inherited["text-align"]) {
            "center" -> TextAlign.Center
            "right" -> TextAlign.Right
            "end" -> TextAlign.End
            "left" -> TextAlign.Left
            "justify" -> TextAlign.Justify
            else -> TextAlign.Start
        },
        fontWeight = cssWeight(inherited["font-weight"])
            ?: if (isHeading || block.tag == "th") FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (inherited["font-style"] in setOf("italic", "oblique")) FontStyle.Italic else FontStyle.Normal,
        fontFamily = cssFamily(inherited["font-family"]) ?: if (isPre) FontFamily.Monospace else FontFamily.Serif,
        textDirection = when (authorDirection) {
            "rtl" -> TextDirection.Rtl
            "ltr" -> TextDirection.Ltr
            else -> TextDirection.Content
        },
        letterSpacing = (cssSize(inherited["letter-spacing"], readingSize)?.coerceIn(-2f, 6f) ?: 0f).sp,
    )

    if (block.tag == "hr") {
        Divider(Modifier.padding(vertical = 12.dp).onGloballyPositioned { geometry.blocks[block] = it })
        return
    }

    val relevantSpans = remember(chunk, block) { chunk.style.spans.filter { it.start < block.end && it.end > block.start } }
    val imageSpans = remember(relevantSpans) { relevantSpans.filter { it.tag == "img" }.associateBy { it.start } }
    val imageText = stringResource(Res.string.book_image)
    val standAloneImage = raw.trim() == "\uFFFC"
    val openLink by rememberUpdatedState(onLink)
    val define by rememberUpdatedState(onDefine)
    val phrases = chunkAnnotations.dictionaryMatches
    val annotations = remember(chunk, block, phrases, palette, fontSize, imageText) {
        buildAnnotatedString {
            for (i in raw.indices) {
                val span = imageSpans[i + block.start]
                if (span == null) append(raw[i])
                else appendInlineContent(i.toString(), "\uFFFC")
            }
            val links = relevantSpans.filter { it.link != null }
            for (span in relevantSpans) {
                val start = (span.start - block.start).coerceAtLeast(0)
                val end = (span.end - block.start).coerceAtMost(raw.length)
                addStyle(spanStyle(span, readingSize, palette.isLight), start, end)
                span.link?.let { link ->
                    addClickableText("book-link", start, end,
                        SpanStyle(color = palette.primary, textDecoration = TextDecoration.Underline)) { openLink(link) }
                }
            }
            var endOfPrevious = block.start
            for (phrase in phrases) {
                val start = maxOf(phrase.start, block.start)
                val end = minOf(phrase.end, block.end)
                if (start >= end || start < endOfPrevious || links.any { start < it.end && end > it.start }) continue
                addClickableText("book-phrase", start - block.start, end - block.start,
                    SpanStyle(background = palette.secondary.copy(alpha = 0.22f))) { define(start) }
                endOfPrevious = end
            }
        }
    }
    val inline = imageSpans.map { (offset, span) ->
        val alt = span.attributes["alt"].orEmpty().ifBlank { imageText }
        val assetId = span.attributes["assetId"]
        (offset - block.start).toString() to InlineTextContent(
            Placeholder(
                width = (if (standAloneImage) 11 else 2).em,
                height = (if (standAloneImage) 8f else 1.5f).em,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
            )
        ) {
            BookImage(assetId, alt, asset, Modifier.fillMaxSize(), cover = false)
        }
    }.toMap()
    val firstWord = raw.indexOfFirst { it.isLetterOrDigit() }
    val lookup = stringResource(Res.string.book_define)
    val paddingTop = if (block.continuedFromPrevious) 0.dp else if (isHeading) 18.dp else 4.dp
    val paddingBottom = if (block.continuesInNext) 0.dp else 6.dp
    val listTag = listItem?.tag ?: block.tag
    val marker = if (listTag == "li" && !block.continuedFromPrevious && block.attributes["hideListMarker"] != "true") {
        (listItem?.attributes ?: block.attributes)["listNumber"]?.let { "$it." }
            ?: if (block.ancestors.any { it.tag == "ul" }) "•" else null
    } else null

    Row(
        Modifier.fillMaxWidth().padding(top = paddingTop, bottom = paddingBottom,
            start = (listIndent + if (isQuote) 16 else 0).dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        marker?.let { Text(it, style = style) }
        Text(
            text = annotations,
            style = style,
            inlineContent = inline,
            modifier = Modifier.weight(1f)
                .then(if (palette.isLight) cssColor(inherited["background-color"])?.let { Modifier.background(it) } ?: Modifier
                    else Modifier)
                .drawWithCache {
                    val layout = geometry.textLayouts[block]
                    val backgrounds = if (layout == null) emptyList() else chunkAnnotations.highlights.mapNotNull { highlight ->
                        val start = maxOf(highlight.start, block.start) - block.start
                        val end = minOf(highlight.end, block.end) - block.start
                        if (start >= end) return@mapNotNull null
                        val color = textHighlightBackgroundColor(highlight.annotation, palette) ?: return@mapNotNull null
                        layout.getPathForRange(start, end) to color
                    }
                    onDrawBehind {
                        for ((path, color) in backgrounds) drawPath(path, color)
                    }
                }
                .onGloballyPositioned { geometry.blocks[block] = it }
                .semantics {
                    if (isHeading) heading()
                    if (firstWord >= 0) customActions = listOf(CustomAccessibilityAction(lookup) {
                        define(block.start + firstWord)
                        true
                    })
                }
                .pointerInput(chunk.sectionId, chunk.index, block, annotations) {
                    detectTapGestures(onTap = { position ->
                        val layout = geometry.textLayouts[block] ?: return@detectTapGestures
                        val line = layout.getLineForVerticalPosition(position.y)
                        if (position.x < layout.getLineLeft(line) || position.x > layout.getLineRight(line)) return@detectTapGestures
                        val offset = layout.getOffsetForPosition(position)
                        if (offset in raw.indices && annotations.getLinkAnnotations(offset, offset + 1).isEmpty()) {
                            define(block.start + offset)
                        }
                    })
                },
            onTextLayout = { geometry.textLayouts[block] = it },
        )
    }
}

private fun spanStyle(span: BookSpan, fontSize: Float, light: Boolean): SpanStyle {
    val css = span.styles
    return SpanStyle(
        color = if (light) cssColor(css["color"]) ?: Color.Unspecified else Color.Unspecified,
        background = if (light) cssColor(css["background-color"]) ?: Color.Unspecified else Color.Unspecified,
        fontSize = (cssSize(css["font-size"], fontSize) ?: when (span.tag) {
            "small", "sup", "sub" -> fontSize * 0.82f
            "rt", "rp" -> fontSize * 0.65f
            else -> null
        })?.sp ?: androidx.compose.ui.unit.TextUnit.Unspecified,
        fontWeight = cssWeight(css["font-weight"]) ?: if (span.tag in setOf("b", "strong")) FontWeight.Bold else null,
        fontStyle = when {
            css["font-style"] == "normal" -> FontStyle.Normal
            css["font-style"] in setOf("italic", "oblique") || span.tag in setOf("em", "i", "cite", "q") -> FontStyle.Italic
            else -> null
        },
        baselineShift = when {
            span.tag == "sub" || css["vertical-align"] == "sub" -> BaselineShift.Subscript
            span.tag in setOf("sup", "rt") || css["vertical-align"] == "super" -> BaselineShift.Superscript
            else -> null
        },
        fontFamily = cssFamily(css["font-family"]) ?: if (span.tag in setOf("code", "kbd")) FontFamily.Monospace else null,
        fontFeatureSettings = if (css["font-variant"] == "small-caps" || css["font-variant-caps"] == "small-caps") "smcp" else null,
        textDecoration = when {
            span.tag in setOf("s", "strike", "del") || css["text-decoration"]?.contains("line-through") == true -> TextDecoration.LineThrough
            span.tag == "u" || css["text-decoration"]?.contains("underline") == true -> TextDecoration.Underline
            else -> null
        },
    )
}

private fun cssWeight(value: String?): FontWeight? = when (value) {
    "bold", "bolder" -> FontWeight.Bold
    "normal" -> FontWeight.Normal
    else -> value?.toIntOrNull()?.takeIf { it in 100..900 }?.let(::FontWeight)
}

private fun cssFamily(value: String?): FontFamily? {
    val families = value?.split(',')?.map { it.trim().trim('\'', '"').lowercase() }.orEmpty()
    return when {
        "monospace" in families -> FontFamily.Monospace
        "sans-serif" in families -> FontFamily.SansSerif
        "serif" in families -> FontFamily.Serif
        else -> null
    }
}

private fun cssLineHeight(value: String?, base: Float): Float? =
    (value?.toFloatOrNull()?.let { it * base } ?: cssSize(value, base))?.coerceIn(base, base * 2.5f)

private fun cssSize(value: String?, base: Float): Float? {
    if (value == null) return null
    val number = when {
        value.endsWith("rem") -> value.removeSuffix("rem").toFloatOrNull()?.times(base)
        value.endsWith("em") -> value.removeSuffix("em").toFloatOrNull()?.times(base)
        value.endsWith("%") -> value.removeSuffix("%").toFloatOrNull()?.times(base / 100f)
        value.endsWith("px") -> value.removeSuffix("px").toFloatOrNull()?.times(base / 17f)
        value.endsWith("pt") -> value.removeSuffix("pt").toFloatOrNull()?.times(base / 12.75f)
        else -> value.toFloatOrNull()
    }
    return number?.takeIf { it.isFinite() }?.coerceIn(-2f, 64f)
}

private fun cssColor(source: String?): Color? {
    if (source.isNullOrBlank()) return null
    val value = source.trim().lowercase()
    val expanded = if (value.startsWith("#") && value.length == 4) {
        "#" + value.drop(1).map { "$it$it" }.joinToString("")
    } else value
    return try {
        Color(android.graphics.Color.parseColor(expanded))
    } catch (_: IllegalArgumentException) {
        null
    }
}
