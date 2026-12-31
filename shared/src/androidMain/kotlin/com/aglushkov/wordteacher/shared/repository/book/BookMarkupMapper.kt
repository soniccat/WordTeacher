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
    private val resolveLink: (String) -> BookLink = { bookLink(section.resourceKey, it) },
    private val embeddedImage: (Element) -> String? = { null },
) {
    private val css = BookCss(stylesheets)
    private var elementId = 0L
    private var nodeCount = 0
    private var paragraph: BookParagraph? = null
    private val pendingAnchors = linkedSetOf("")
    private val seenAnchors = hashSetOf("")
    private val headings = mutableListOf<BookHeading>()
    private val frames = mutableListOf<Frame?>()
    private var continued = false
    private val listNumbers = IdentityHashMap<Element, Int>()
    private val writer = BookChunkWriter(section, sink)

    private class Frame(
        val contexts: List<BookBlockContext>,
        val inline: List<BookInline> = emptyList(),
        val whiteSpace: String? = null,
        val block: Boolean = false,
        val skipChildren: Boolean = false,
        val headingLevel: Int? = null,
        val headingTarget: BookTarget? = null,
        val headingText: StringBuilder? = null,
        var listNumber: Int? = null,
        val listStep: Int = 1,
    )

    fun map(body: Element): List<BookHeading> {
        start(body)
        visit(body)
        return finish()
    }

    fun start(body: Element) {
        val html = body.parent()
        val outerStyles = html?.let { css.style(it, it.ownerDocument() ?: it) }.orEmpty()
        val context = html?.let { listOf(BookBlockContext(++elementId, "html", attributes(it), outerStyles)) }.orEmpty()
        frames.add(Frame(context, whiteSpace = outerStyles["white-space"]))
    }

    fun finish(): List<BookHeading> {
        flushParagraph()
        writer.finish(pendingAnchors)
        return headings
    }

    private fun visit(node: Node) {
        checkNode(65_000)
        if (node is TextNode) {
            text(node.wholeText)
            return
        }
        if (node !is Element) return
        open(node, tree = true)
        val frame = frames.last()
        if (frame != null && !frame.skipChildren) for (child in node.childNodes()) visit(child)
        close()
    }

    private fun checkNode(limit: Int) {
        job?.ensureActive()
        if (++nodeCount > limit || frames.size > MAX_MARKUP_DEPTH) {
            throw BookImportException(BookImportException.Reason.LIMIT_EXCEEDED, "Book markup is too complex")
        }
    }

    fun open(node: Element, reversedCount: Int? = null, tree: Boolean = false) {
        if (!tree) checkNode(2_000_000)
        val parent = frames.last()
        val tag = node.normalName()
        if (parent == null || parent.skipChildren || tag in IGNORED || node.hasAttr("hidden")) {
            frames.add(null)
            return
        }
        if (!tree && tag == "li") {
            parent.listNumber?.let { number ->
                val current = node.attr("value").toIntOrNull() ?: number
                listNumbers[node] = current
                parent.listNumber = advanceListNumber(current, parent.listStep)
            }
        }
        val contexts = parent.contexts
        val inline = parent.inline
        val styles = css.style(node, node.ownerDocument() ?: node)
        if (styles["display"].equals("none", ignoreCase = true) ||
            styles["visibility"].equals("hidden", ignoreCase = true)
        ) {
            frames.add(null)
            return
        }

        val isBlock = tag in BLOCKS || styles["display"] in BLOCK_DISPLAY
        if (isBlock) flushParagraph()
        val elementId = ++elementId
        if (tree && tag == "ol") assignListNumbers(node)
        val attributes = attributes(node)
        listNumbers.remove(node)
        val headingLevel = tag.takeIf { it.length == 2 && it[0] == 'h' }?.get(1)?.digitToIntOrNull()
            ?.takeIf { it in 1..6 }
        for (anchor in listOf(node.id(), node.attr("xml:id"), node.attr("name").takeIf { tag == "a" }.orEmpty())) {
            if (anchor.length in 1..2048 && seenAnchors.add(anchor)) pendingAnchors.add(anchor)
        }
        if (seenAnchors.size > 100_000) {
            throw BookImportException(BookImportException.Reason.LIMIT_EXCEEDED, "Book has too many anchors")
        }
        val headingTarget = headingLevel?.let {
            BookTarget(section.resourceKey, "\u0000heading-$elementId").also { pendingAnchors.add(it.fragmentId) }
        }
        val mode = styles["white-space"]?.lowercase() ?: if (tag == "pre") "pre" else parent.whiteSpace
        val nextContexts = if (isBlock) contexts + BookBlockContext(elementId, tag, attributes, styles) else contexts
        var childInline = inline
        when (tag) {
            "br" -> append("\n", contexts, inline, "pre")
            "hr" -> {
                val block = obtain(nextContexts)
                block.acceptAnchors(pendingAnchors)
                flushParagraph()
            }
            "img", "image", "svg" -> {
                val referencedImage = if (tag == "svg") node.selectFirst("image") ?: node else node
                val href = referencedImage.attr("src").ifBlank { referencedImage.attr("href") }
                    .ifBlank { referencedImage.attr("xlink:href") }
                val resourceKey = bookLink(section.resourceKey, href).target?.resourceKey?.takeIf { it in assets }
                    ?: inlineSvgs[node] ?: embeddedImage(referencedImage)
                val alt = node.attr("alt").ifBlank { node.attr("aria-label") }.ifBlank {
                    if (tag == "svg") node.selectFirst("title")?.text().orEmpty() else ""
                }.take(1024)
                val image = BookInline(elementId, "img", attributes + mapOf("alt" to alt) +
                    (resourceKey?.let { mapOf("assetId" to it) } ?: emptyMap()), styles)
                append("\uFFFC", nextContexts, inline + image, mode)
            }
            else -> {
                val link = node.attr("href").takeIf { tag == "a" && it.isNotBlank() && it.length <= 2048 }
                    ?.let(resolveLink)
                childInline = if (!isBlock && (tag in INLINE || link != null || styles.isNotEmpty() || attributes.isNotEmpty())) {
                    inline + BookInline(elementId, tag, attributes, styles, link)
                } else inline
            }
        }
        val step = if (node.hasAttr("reversed")) -1 else 1
        val listNumber = if (!tree && tag == "ol") {
            node.attr("start").toIntOrNull() ?: if (step < 0) reversedCount ?: 1 else 1
        } else null
        frames.add(Frame(nextContexts, childInline, mode, isBlock, tag in LEAF_TAGS,
            headingLevel, headingTarget, headingTarget?.let { StringBuilder() }, listNumber, step))
    }

    fun text(raw: String) {
        val frame = frames.last() ?: return
        if (!frame.skipChildren) append(raw, frame.contexts, frame.inline, frame.whiteSpace)
    }

    fun close() {
        val frame = frames.removeAt(frames.lastIndex) ?: return
        if (frame.headingTarget != null) {
            val label = checkNotNull(frame.headingText).toString().replace(HEADING_SPACE, " ").trim().take(512)
            if (label.isNotEmpty()) {
                headings.add(BookHeading(checkNotNull(frame.headingLevel), label, frame.headingTarget))
                if (headings.size > 25_000) {
                    throw BookImportException(BookImportException.Reason.LIMIT_EXCEEDED, "Book has too many headings")
                }
            }
        }
        if (frame.block) flushParagraph()
    }

    private fun append(raw: String, contexts: List<BookBlockContext>, inline: List<BookInline>, whiteSpace: String?) {
        for (frame in frames) {
            frame?.headingText?.let { it.append(raw, 0, minOf(raw.length, 1024 - it.length)) }
        }
        var start = 0
        while (start < raw.length) {
            job?.ensureActive()
            var end = minOf(raw.length, start + MAX_BOOK_CHUNK_LENGTH / 2)
            if (end < raw.length && raw[end].isLowSurrogate() && raw[end - 1].isHighSurrogate()) end--
            val block = obtain(contexts)
            if (block.text.length >= MAX_BOOK_CHUNK_LENGTH || block.spans.size >= 512) {
                val next = BookParagraph(block.context, block.ancestors, block.text.lastOrNull())
                next.spacePending = block.spacePending
                next.append(raw.subSequence(start, end), inline, whiteSpace, pendingAnchors)
                if (next.text.isEmpty()) {
                    block.spacePending = next.spacePending
                } else {
                    writer.append(block, continued, continues = true)
                    continued = true
                    paragraph = next
                }
            } else {
                block.append(raw.subSequence(start, end), inline, whiteSpace, pendingAnchors)
            }
            start = end
        }
    }

    private fun obtain(contexts: List<BookBlockContext>): BookParagraph {
        paragraph?.let { return it }
        val context = contexts.lastOrNull() ?: BookBlockContext(++elementId, "p")
        return BookParagraph(context, contexts.dropLast(1)).also { paragraph = it }
    }

    private fun flushParagraph() {
        val block = paragraph ?: return
        if (block.text.isNotEmpty() || block.context.tag == "hr") writer.append(block, continued)
        paragraph = null
        continued = false
    }

    private fun assignListNumbers(list: Element) {
        val items = list.children().filter { it.normalName() == "li" }
        val step = if (list.hasAttr("reversed")) -1 else 1
        var number = list.attr("start").toIntOrNull() ?: if (step < 0) items.size else 1
        for (item in items) {
            number = item.attr("value").toIntOrNull() ?: number
            listNumbers[item] = number
            number = advanceListNumber(number, step)
        }
    }

    private fun advanceListNumber(number: Int, step: Int) =
        (number.toLong() + step).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

    private fun attributes(element: Element): Map<String, String> = buildMap {
        listNumbers[element]?.let { put("listNumber", it.toString()) }
        for (name in ATTRIBUTES) {
            element.attr(name).takeIf { it.isNotEmpty() }?.let { put(name, it.take(512)) }
        }
    }

    private companion object {
        val HEADING_SPACE = Regex("[ \t\n\r\u000c]+")
        val LEAF_TAGS = setOf("br", "hr", "img", "image", "svg")
        val IGNORED = setOf("script", "style", "link", "iframe", "embed", "object", "form", "input",
            "button", "audio", "video", "canvas", "noscript", "template")
        val BLOCKS = setOf("body", "main", "section", "article", "aside", "nav", "header", "footer", "div", "p",
            "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "pre", "ul", "ol", "li", "dl", "dt", "dd",
            "figure", "figcaption", "table", "caption", "thead", "tbody", "tfoot", "tr", "td", "th", "hr", "address")
        val INLINE = setOf("a", "em", "i", "strong", "b", "u", "s", "strike", "del", "ins", "code", "kbd",
            "q", "cite", "ruby", "rb", "rt", "rp", "sup", "sub", "small", "mark", "abbr", "bdi", "bdo")
        val ATTRIBUTES = listOf("lang", "xml:lang", "dir", "role", "epub:type", "title", "start", "value",
            "type", "reversed", "colspan", "rowspan", "scope", "width", "height")
        val BLOCK_DISPLAY = setOf("block", "list-item", "table", "table-row", "table-cell")
    }
}
