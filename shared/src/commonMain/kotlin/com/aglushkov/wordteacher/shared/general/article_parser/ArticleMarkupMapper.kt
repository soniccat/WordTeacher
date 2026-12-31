package com.aglushkov.wordteacher.shared.general.article_parser

import com.aglushkov.wordteacher.shared.model.ArticleImage
import com.aglushkov.wordteacher.shared.model.ArticleVideo
import com.aglushkov.wordteacher.shared.model.BlockKind
import com.aglushkov.wordteacher.shared.model.InlineKind

internal class ArticleMarkupMapper(private val resolveUrl: (String) -> String?) {
    private data class Frame(
        val tag: String,
        val hidden: Boolean,
        val style: DraftStyle? = null,
        val list: ListCounter? = null,
        var start: Int? = null,
    )

    private class ListCounter(val ordered: Boolean, var next: Int, val step: Int) {
        fun label(value: String?): String {
            if (!ordered) return "•"
            val number = value?.toIntOrNull() ?: next
            next = (number.toLong() + step).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
            return "$number."
        }
    }

    private val frames = ArrayDeque<Frame>()
    private val pendingStyles = ArrayDeque<Frame>()
    private val text = StringBuilder()
    private val blocks = mutableListOf<DraftBlock>()
    private val spans = mutableListOf<DraftSpan>()
    private val anchors = mutableListOf<DraftAnchor>()
    private var block: DraftBlock? = null
    private var pendingSpace = false
    private var lastSeparator = -1
    private var nextStyleId = 0
    private var preDepth = 0
    private var listDepth = 0
    private var quoteDepth = 0

    fun open(tag: String, attributes: Map<String, String>, directListItems: Int = 0) {
        if (frames.lastOrNull()?.hidden == true || isHiddenArticleElement(tag, attributes)) {
            frames.addLast(Frame(tag, hidden = true))
            return
        }

        if (tag in blockTags) endBlock()
        if (tag == "pre") preDepth++
        if (tag == "blockquote") quoteDepth++

        val list = when (tag) {
            "ul" -> ListCounter(false, 1, 1)
            "ol" -> {
                val reversed = "reversed" in attributes
                ListCounter(
                    true,
                    attributes["start"]?.toIntOrNull() ?: if (reversed) directListItems else 1,
                    if (reversed) -1 else 1,
                )
            }
            else -> null
        }
        if (list != null) listDepth++

        val style = when (tag) {
            in headingTags -> DraftStyle.Heading(tag.last().digitToInt())
            in inlineTags -> DraftStyle.Inline(inlineTags.getValue(tag))
            "a" -> attributes["href"]?.let(resolveUrl)?.let(DraftStyle::Link)
            "blockquote" -> blockStyle(BlockKind.Quote, quoteDepth)
            "ul", "ol" -> blockStyle(BlockKind.List, listDepth)
            "li" -> {
                val label = frames.lastOrNull { it.list != null }?.list?.label(attributes["value"]) ?: "•"
                blockStyle(BlockKind.ListItem, listDepth.coerceAtLeast(1), label)
            }
            "pre" -> blockStyle(BlockKind.Preformatted, preDepth)
            "figure" -> blockStyle(BlockKind.Figure, 0)
            "figcaption" -> blockStyle(BlockKind.Caption, 0)
            else -> null
        }
        val frame = Frame(tag, hidden = false, style = style, list = list)
        frames.addLast(frame)
        if (style != null) pendingStyles.addLast(frame)

        when (tag) {
            "br" -> {
                pendingSpace = false
                val id = currentBlock().id
                anchors += DraftAnchor(text.length, id, anchors.size)
                markStyleStarts()
                text.append('\n')
            }
            "img" -> attributes["src"]?.let(resolveUrl)?.let { url ->
                anchors += DraftAnchor(
                    text.length, currentBlock().id, anchors.size,
                    ArticleImage(
                        url = url,
                        alt = attributes["alt"]?.trim()?.takeIf(String::isNotEmpty),
                        width = attributes.positiveInt("width"),
                        height = attributes.positiveInt("height"),
                    )
                )
            }
        }
    }

    fun addVideo(attributes: Map<String, String>, references: Sequence<String>): Boolean {
        val urls = references.mapNotNull(resolveUrl).distinct().toList()
        if (urls.isEmpty()) return false
        val poster = attributes["poster"]?.let(resolveUrl)
            ?: attributes["style"]?.let { style ->
                backgroundUrl.findAll(style).firstNotNullOfOrNull { match ->
                    resolveUrl(match.groupValues.drop(1).firstOrNull(String::isNotEmpty).orEmpty())
                }
            }
        anchors += DraftAnchor(
            text.length, currentBlock().id, anchors.size,
            video = ArticleVideo(
                urls = urls,
                posterUrl = poster,
                width = attributes.positiveInt("width"),
                height = attributes.positiveInt("height"),
            ),
        )
        return true
    }

    fun text(value: String) {
        if (frames.lastOrNull()?.hidden == true || value.isEmpty()) return
        if (preDepth > 0) {
            currentBlock()
            markStyleStarts()
            text.append(value)
            return
        }
        var start = 0
        while (start < value.length) {
            if (value[start].isArticleWhitespace()) {
                pendingSpace = true
                start++
            } else {
                val active = currentBlock()
                if (pendingSpace && text.length > active.start && text.last() != '\n') text.append(' ')
                pendingSpace = false
                val end = value.indexOfFirstFrom(start) { it.isArticleWhitespace() }
                markStyleStarts()
                text.append(value, start, end)
                start = end
            }
        }
    }

    fun close(tag: String) {
        val frame = frames.removeLast()
        check(frame.tag == tag)
        if (frame.hidden) return
        val start = frame.start
        if (frame.style != null) {
            if (start == null) {
                pendingStyles.removeLast()
            } else if (start < text.length) {
                spans += DraftSpan(start, text.length, frame.style)
            }
        }
        if (tag in blockTags) endBlock()
        if (tag == "pre") preDepth--
        if (tag == "blockquote") quoteDepth--
        if (frame.list != null) listDepth--
    }

    fun finish(): ArticleDraft {
        endBlock()
        if (lastSeparator == text.lastIndex && lastSeparator >= 0) text.setLength(lastSeparator)
        val length = text.length
        return ArticleDraft(
            text.toString(),
            blocks.map { it.copy(start = minOf(it.start, length), end = minOf(it.end, length)) },
            spans.map { it.copy(end = minOf(it.end, length)) },
            anchors.map { it.copy(offset = minOf(it.offset, length)) },
        )
    }

    private fun currentBlock(): DraftBlock = block ?: DraftBlock(
        blocks.size, text.length, text.length, preDepth > 0,
    ).also { block = it }

    private fun endBlock() {
        pendingSpace = false
        block?.let {
            blocks += it.copy(end = text.length)
            if (text.length > it.start) {
                lastSeparator = text.length
                text.append('\n')
            }
        }
        block = null
    }

    private fun markStyleStarts() {
        for (frame in pendingStyles) frame.start = text.length
        pendingStyles.clear()
    }

    private fun blockStyle(kind: BlockKind, depth: Int, listLabel: String? = null) =
        DraftStyle.Block(nextStyleId++, kind, depth, listLabel)

    private fun Map<String, String>.positiveInt(key: String) = get(key)?.trim()?.toIntOrNull()?.takeIf { it > 0 }
}

internal fun isHiddenArticleElement(tag: String, attributes: Map<String, String>): Boolean =
    tag in hiddenTags || "hidden" in attributes || attributes["aria-hidden"]?.equals("true", true) == true ||
        attributes["style"]?.split(';')?.any {
            val property = it.substringBefore(':').trim().lowercase()
            val value = it.substringAfter(':').substringBefore('!').trim().lowercase()
            (property == "display" && value == "none") ||
                (property == "visibility" && value in setOf("hidden", "collapse"))
        } == true

internal fun Char.isArticleWhitespace() = isWhitespace() || this == '\u0003'

private inline fun String.indexOfFirstFrom(start: Int, predicate: (Char) -> Boolean): Int {
    for (i in start until length) if (predicate(this[i])) return i
    return length
}

private val hiddenTags = setOf("script", "style", "template", "noscript", "head")
private val backgroundUrl = Regex(
    """(?:^|;)\s*background(?:-image)?\s*:[^;]*?\burl\(\s*(?:"([^"]*)"|'([^']*)'|([^\s)]+))\s*\)""",
    RegexOption.IGNORE_CASE,
)
private val headingTags = setOf("h1", "h2", "h3", "h4", "h5", "h6")
private val blockTags = headingTags + setOf(
    "p", "div", "section", "article", "address", "blockquote", "ul", "ol", "li", "pre",
    "figure", "figcaption", "table", "tr", "th", "td",
)
private val inlineTags = mapOf(
    "strong" to InlineKind.Strong, "b" to InlineKind.Strong,
    "em" to InlineKind.Emphasis, "i" to InlineKind.Emphasis,
    "u" to InlineKind.Underline, "s" to InlineKind.Strike, "del" to InlineKind.Strike,
    "code" to InlineKind.Code, "sup" to InlineKind.Superscript, "sub" to InlineKind.Subscript,
)
