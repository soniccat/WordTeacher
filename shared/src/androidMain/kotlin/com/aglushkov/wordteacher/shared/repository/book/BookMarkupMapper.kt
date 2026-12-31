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
    private var paragraph: BookParagraph? = null
    private val pendingAnchors = linkedSetOf("")
    private val seenAnchors = hashSetOf("")
    private val headings = mutableListOf<BookHeading>()
    private val listNumbers = IdentityHashMap<Element, Int>()
    private val writer = BookChunkWriter(section, sink)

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
        node: Node, root: Element, contexts: List<BookBlockContext>, inline: List<BookInline>,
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
                block.acceptAnchors(pendingAnchors)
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
                val image = BookInline(elementId, "img", attributes + mapOf("alt" to alt) +
                    (resourceKey?.let { mapOf("assetId" to it) } ?: emptyMap()), styles)
                append("\uFFFC", nextContexts, inline + image, mode)
            }
            else -> {
                val link = node.attr("href").takeIf { tag == "a" && it.isNotBlank() && it.length <= 2048 }
                    ?.let { bookLink(section.resourceKey, it) }
                val nextInline = if (!isBlock && (tag in INLINE || link != null || styles.isNotEmpty() || attributes.isNotEmpty())) {
                    inline + BookInline(elementId, tag, attributes, styles, link)
                } else inline
                for (child in node.childNodes()) visit(child, root, nextContexts, nextInline, mode, depth + 1)
            }
        }
        if (isBlock) flushParagraph()
    }

    private fun append(raw: String, contexts: List<BookBlockContext>, inline: List<BookInline>, whiteSpace: String?) {
        val block = obtain(contexts)
        block.append(raw, inline, whiteSpace, pendingAnchors)
    }

    private fun obtain(contexts: List<BookBlockContext>): BookParagraph {
        paragraph?.let { return it }
        val context = contexts.lastOrNull() ?: BookBlockContext(++elementId, "p")
        return BookParagraph(context, contexts.dropLast(1)).also { paragraph = it }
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
        val BLOCK_DISPLAY = setOf("block", "list-item", "table", "table-row", "table-cell")
    }
}
