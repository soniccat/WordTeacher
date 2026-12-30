package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.util.IdentityHashMap

internal class BookMarkupMapper(
    private val section: BookSection,
    stylesheets: List<String>,
    private val assets: Set<String>,
    private val sink: BookImportSink,
    private val job: Job?,
    private val inlineSvgs: Map<Element, String> = emptyMap(),
) {
    private val css = BookCss(stylesheets)
    private var elementId = 0L
    private var nodeCount = 0
    private var paragraph: Paragraph? = null
    private val pendingAnchors = linkedSetOf("")
    private val seenAnchors = hashSetOf("")
    private val headings = mutableListOf<BookHeading>()
    private val listNumbers = IdentityHashMap<Element, Int>()
    private val writer = ChunkWriter(section, sink)

    fun map(body: Element): List<BookHeading> {
        val root = body.ownerDocument() ?: body
        val html = body.parent()
        val outerStyles = html?.let { css.style(it, root) }.orEmpty()
        val context = html?.let { listOf(BookBlockContext(++elementId, "html", attributes(it), outerStyles)) }.orEmpty()
        visit(body, root, context, emptyList(), outerStyles["white-space"], 0)
        flushParagraph()
        writer.finish(pendingAnchors)
        return headings
    }

    private fun visit(
        node: Node, root: Element, contexts: List<BookBlockContext>, inline: List<Inline>,
        whiteSpace: String?, depth: Int,
    ) {
        job?.ensureActive()
        if (++nodeCount > 65_000 || depth > MAX_MARKUP_DEPTH) epubLimit("EPUB chapter markup is too complex")
        if (node is TextNode) {
            append(node.wholeText, contexts, inline, whiteSpace)
            return
        }
        if (node !is Element) return
        val tag = node.normalName()
        if (tag in IGNORED || node.hasAttr("hidden")) return
        val styles = css.style(node, root)
        if (styles["display"].equals("none", ignoreCase = true) ||
            styles["visibility"].equals("hidden", ignoreCase = true)
        ) return

        val isBlock = tag in BLOCKS || styles["display"] in BLOCK_DISPLAY
        if (isBlock) flushParagraph()
        val elementId = ++elementId
        if (tag == "ol") assignListNumbers(node)
        val attributes = attributes(node)
        val headingLevel = tag.takeIf { it.length == 2 && it[0] == 'h' }?.get(1)?.digitToIntOrNull()
        for (anchor in listOf(node.id(), node.attr("xml:id"), node.attr("name").takeIf { tag == "a" }.orEmpty())) {
            if (anchor.length in 1..2048 && seenAnchors.add(anchor)) pendingAnchors.add(anchor)
        }
        if (headingLevel in 1..6) {
            val label = node.text().take(512)
            if (label.isNotBlank()) {
                val fragment = "\u0000heading-$elementId"
                pendingAnchors.add(fragment)
                headings.add(BookHeading(checkNotNull(headingLevel), label, BookTarget(section.resourceKey, fragment)))
            }
        }

        val mode = styles["white-space"]?.lowercase() ?: if (tag == "pre") "pre" else whiteSpace
        val nextContexts = if (isBlock) contexts + BookBlockContext(elementId, tag, attributes, styles) else contexts
        when (tag) {
            "br" -> append("\n", contexts, inline, "pre")
            "hr" -> {
                val block = obtain(nextContexts)
                acceptAnchors(block)
                flushParagraph()
            }
            "img", "image", "svg" -> {
                val referencedImage = if (tag == "svg") node.selectFirst("image") ?: node else node
                val href = referencedImage.attr("src").ifBlank { referencedImage.attr("href") }
                    .ifBlank { referencedImage.attr("xlink:href") }
                val resourceKey = bookLink(section.resourceKey, href).target?.resourceKey?.takeIf { it in assets }
                    ?: inlineSvgs[node]
                val alt = node.attr("alt").ifBlank { node.attr("aria-label") }.ifBlank {
                    if (tag == "svg") node.selectFirst("title")?.text().orEmpty() else ""
                }.take(1024)
                val image = Inline(elementId, "img", attributes + mapOf("alt" to alt) +
                    (resourceKey?.let { mapOf("assetId" to it) } ?: emptyMap()), styles)
                append("\uFFFC", nextContexts, inline + image, mode)
            }
            else -> {
                val link = node.attr("href").takeIf { tag == "a" && it.isNotBlank() && it.length <= 2048 }
                    ?.let { bookLink(section.resourceKey, it) }
                val nextInline = if (!isBlock && (tag in INLINE || link != null || styles.isNotEmpty() || attributes.isNotEmpty())) {
                    inline + Inline(elementId, tag, attributes, styles, link)
                } else inline
                for (child in node.childNodes()) visit(child, root, nextContexts, nextInline, mode, depth + 1)
            }
        }
        if (isBlock) flushParagraph()
    }

    private fun append(raw: String, contexts: List<BookBlockContext>, inline: List<Inline>, whiteSpace: String?) {
        val block = obtain(contexts)
        val text = block.text
        val preserve = whiteSpace in PRESERVE_SPACE
        var spanStart = -1
        for (character in raw) {
            if (!preserve && (character == ' ' || character == '\t' || character == '\n' ||
                    character == '\r' || character == '\u000c')
            ) {
                if (whiteSpace == "pre-line" && character == '\n') {
                    block.spacePending = false
                } else {
                    block.spacePending = text.isNotEmpty() && text.last() != '\n'
                    continue
                }
            }
            if (block.spacePending && character != '\n') text.append(' ')
            block.spacePending = false
            acceptAnchors(block)
            if (spanStart < 0) spanStart = text.length
            text.append(character)
        }
        if (spanStart >= 0) block.addSpans(inline, spanStart, text.length)
    }

    private fun obtain(contexts: List<BookBlockContext>): Paragraph {
        paragraph?.let { return it }
        val context = contexts.lastOrNull() ?: BookBlockContext(++elementId, "p")
        return Paragraph(context, contexts.dropLast(1)).also { paragraph = it }
    }

    private fun acceptAnchors(block: Paragraph) {
        if (pendingAnchors.isEmpty()) return
        pendingAnchors.forEach { block.anchors.add(it to block.text.length) }
        pendingAnchors.clear()
    }

    private fun flushParagraph() {
        val block = paragraph ?: return
        if (block.text.isNotEmpty() || block.context.tag == "hr") writer.append(block)
        paragraph = null
    }

    private fun assignListNumbers(list: Element) {
        val items = list.children().filter { it.normalName() == "li" }
        val step = if (list.hasAttr("reversed")) -1 else 1
        var number = list.attr("start").toIntOrNull() ?: if (step < 0) items.size else 1
        for (item in items) {
            number = item.attr("value").toIntOrNull() ?: number
            listNumbers[item] = number
            number = (number.toLong() + step).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        }
    }

    private fun attributes(element: Element): Map<String, String> = buildMap {
        listNumbers[element]?.let { put("listNumber", it.toString()) }
        for (name in ATTRIBUTES) {
            element.attr(name).takeIf { it.isNotEmpty() }?.let { put(name, it.take(512)) }
        }
    }

    private data class Inline(
        val id: Long, val tag: String, val attributes: Map<String, String>, val styles: Map<String, String>,
        val link: BookLink? = null,
    )

    private class Paragraph(val context: BookBlockContext, val ancestors: List<BookBlockContext>) {
        val text = StringBuilder()
        val anchors = mutableListOf<Pair<String, Int>>()
        val spans = mutableMapOf<Long, MutableList<BookSpan>>()
        var spacePending = false

        fun addSpans(inline: List<Inline>, start: Int, end: Int) {
            for (frame in inline) {
                val ranges = spans.getOrPut(frame.id) { mutableListOf() }
                val last = ranges.lastOrNull()
                if (last != null && last.end == start) {
                    ranges[ranges.lastIndex] = last.copy(end = end)
                } else {
                    ranges.add(BookSpan(start, end, frame.tag, frame.attributes, frame.styles, frame.link))
                }
            }
        }
    }

    private class ChunkWriter(private val section: BookSection, private val sink: BookImportSink) {
        private var index = 0L
        private val text = StringBuilder()
        private val blocks = mutableListOf<BookBlock>()
        private val spans = mutableListOf<BookSpan>()
        private val anchors = mutableListOf<BookAnchor>()

        fun append(paragraph: Paragraph) {
            val content = paragraph.text
            if (blocks.size >= 24 || spans.size >= 512 ||
                (text.isNotEmpty() && text.length + 1 + content.length > MAX_BOOK_CHUNK_LENGTH)
            ) flush()

            val orderedSpans = paragraph.spans.values.flatten().sortedBy { it.start }
            var nextSpan = 0
            var nextAnchor = 0
            val activeSpans = mutableListOf<BookSpan>()
            var start = 0
            do {
                val end = chunkEnd(content, start, minOf(content.length, start + MAX_BOOK_CHUNK_LENGTH))
                if (text.isNotEmpty()) text.append('\n')
                val destination = text.length
                text.append(content, start, end)
                val context = paragraph.context
                blocks.add(BookBlock(destination, text.length, context.tag, context.elementId, context.attributes,
                    context.styles, paragraph.ancestors, start > 0, end < content.length))

                while (nextSpan < orderedSpans.size && orderedSpans[nextSpan].start < end) {
                    activeSpans.add(orderedSpans[nextSpan++])
                }
                for (span in activeSpans) {
                    spans.add(span.copy(start = destination + maxOf(span.start, start) - start,
                        end = destination + minOf(span.end, end) - start))
                }
                activeSpans.removeAll { it.end <= end }

                while (nextAnchor < paragraph.anchors.size) {
                    val (fragment, offset) = paragraph.anchors[nextAnchor]
                    if (offset >= end && end < content.length) break
                    anchor(fragment, destination + offset - start)
                    nextAnchor++
                }
                start = end
                if (start < content.length) flush()
            } while (start < content.length)
        }

        fun finish(pending: Set<String>) {
            pending.forEach { anchor(it, text.length) }
            if (blocks.isNotEmpty() || anchors.isNotEmpty() || index == 0L) flush()
        }

        private fun anchor(fragmentId: String, offset: Int) {
            anchors.add(BookAnchor(BookTarget(section.resourceKey, fragmentId), BookLocator(section.id, index, offset)))
        }

        private fun flush() {
            sink.chunk(BookChunk(section.id, index++, text.toString(), BookStyle(blocks.toList(), spans.toList())),
                anchors.toList())
            text.clear()
            blocks.clear()
            spans.clear()
            anchors.clear()
        }

        private fun chunkEnd(text: CharSequence, start: Int, end: Int): Int {
            if (end == text.length) return end
            val floor = maxOf(start + 1, end - 1024)
            for (index in end downTo floor) {
                val previous = text[index - 1]
                if (previous == '\n' || (previous == ' ' && index > 1 && text[index - 2] in ".!?")) return index
            }
            for (index in end downTo floor) {
                if (text[index - 1] == ' ') return index
            }
            var boundary = end
            while (boundary > start + 1 && (text[boundary].isLowSurrogate() ||
                    text[boundary] == '\u200d' || text[boundary - 1] == '\u200d' ||
                    Character.getType(Character.codePointAt(text, boundary)) in COMBINING_MARKS)
            ) boundary--
            return if (text[boundary].isLowSurrogate()) boundary - 1 else boundary
        }
    }

    private companion object {
        val IGNORED = setOf("script", "style", "link", "iframe", "embed", "object", "form", "input",
            "button", "audio", "video", "canvas", "noscript", "template")
        val BLOCKS = setOf("body", "main", "section", "article", "aside", "nav", "header", "footer", "div", "p",
            "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "pre", "ul", "ol", "li", "dl", "dt", "dd",
            "figure", "figcaption", "table", "caption", "thead", "tbody", "tfoot", "tr", "td", "th", "hr", "address")
        val INLINE = setOf("a", "em", "i", "strong", "b", "u", "s", "strike", "del", "ins", "code", "kbd",
            "q", "cite", "ruby", "rb", "rt", "rp", "sup", "sub", "small", "mark", "abbr", "bdi", "bdo")
        val ATTRIBUTES = listOf("lang", "xml:lang", "dir", "role", "epub:type", "title", "start", "value",
            "type", "reversed", "colspan", "rowspan", "scope", "width", "height")
        val PRESERVE_SPACE = setOf("pre", "pre-wrap", "break-spaces")
        val BLOCK_DISPLAY = setOf("block", "list-item", "table", "table-row", "table-cell")
        val COMBINING_MARKS = setOf(Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt())
    }
}
