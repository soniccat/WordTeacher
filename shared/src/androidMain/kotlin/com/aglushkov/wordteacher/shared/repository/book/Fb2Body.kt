package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.BookBlockContext
import com.aglushkov.wordteacher.shared.model.BookSection
import com.aglushkov.wordteacher.shared.model.BookTarget
import org.jsoup.nodes.Element
import org.xml.sax.Attributes
import java.nio.CharBuffer

internal class Fb2Body(
    private val section: BookSection,
    sink: BookImportSink,
    stylesheets: List<String>,
) {
    // Keep only the open ancestors so the shared CSS mapper can evaluate source element names.
    private val root = Element("FictionBook")
    private val css = BookCss(stylesheets, namedStyles = true)
    private val frames = mutableListOf<Frame>()
    private val pendingAnchors = linkedSetOf("")
    private val writer = BookChunkWriter(section, sink, FB2_RESOURCE)
    private val outline = mutableListOf<OutlineItem>()
    private val bodyTitle = StringBuilder()
    private var elementId = 0L
    private var sectionCount = 0
    private var paragraph: BookParagraph? = null
    private var continued = false

    var hasContent = false
        private set

    fun start(tag: String, attributes: Attributes) {
        val parent = frames.lastOrNull()
        if (tag in IGNORED || (parent != null && parent.element == null)) {
            frames.add(Frame())
            return
        }

        val id = ++elementId
        val sourceId = attributes.getValue("id") ?: attributes.getValue(FB2_XML, "id")
        val fragment = sourceId?.takeIf { it.length in 1..2048 }
        val name = attributes.getValue("name").fb2Label(512)
        val className = attributes.getValue("style").fb2Label(512)
        val language = attributes.getValue(FB2_XML, "lang").fb2Label(128)
        val element = Element(tag)
        fragment?.let { element.attr("id", it) }
        name?.let { element.attr("name", it) }
        (className ?: name?.takeIf { tag == "style" })?.let { element.attr("class", it) }
        (parent?.element ?: root).appendChild(element)
        val styles = defaultStyles(tag, attributes) + css.style(element, root)
        if (styles["display"].equals("none", true) || styles["visibility"].equals("hidden", true)) {
            element.remove()
            frames.add(Frame())
            return
        }

        val depth = (parent?.sectionDepth ?: 0) + if (tag == "section") 1 else 0
        val contextTag = when (tag) {
            "body", "section", "poem", "stanza", "p", "v", "table", "tr", "td", "th", "empty-line" ->
                if (tag == "p" && parent?.tag == "title") heading(depth) else tag
            "title" -> heading(if (parent?.tag in setOf("poem", "stanza")) depth + 1 else depth)
            "subtitle" -> heading(depth + 1)
            "text-author", "date" -> "p"
            "cite", "epigraph" -> "blockquote"
            "image" -> "figure".takeUnless { parent?.tag in INLINE_IMAGE_PARENTS }
            else -> null
        }
        val isBlock = contextTag != null || styles["display"] in BLOCK_DISPLAY
        if (isBlock) flushParagraph()
        if (fragment != null) queueAnchor(fragment)

        val outlineParent = parent?.outlineItem
        val outlineItem = if (tag == "section" && section.isLinear) {
            if (++sectionCount > 25_000) fb2Limit("Too many FictionBook sections")
            val target = fragment ?: "\u0000fb2-section-$id".also(::queueAnchor)
            OutlineItem(target, fragment?.let { "#$it" }).also {
                (outlineParent?.children ?: outline).add(it)
            }
        } else outlineParent
        val title = when {
            tag == "title" && parent?.tag == "section" -> outlineItem?.label
            tag == "title" && parent?.tag == "body" -> bodyTitle
            else -> parent?.title
        }
        if (tag == "p" || tag == "empty-line") title?.appendBounded(" ", TITLE_LIMIT)

        val properties = buildMap {
            language?.let { put("xml:lang", it) }
            name?.let { put("name", it) }
            className?.let { put("class", it) }
            when (tag) {
                "a" -> attributes.getValue("type").fb2Label(128)?.let { put("type", it) }
                "td", "th" -> for (key in CELL_ATTRIBUTES) {
                    attributes.getValue(key)?.takeIf { it.length in 1..32 }?.let { put(key, it) }
                }
            }
        }
        val contexts = parent?.contexts.orEmpty()
        val inline = parent?.inline.orEmpty()
        val frame = Frame(element, tag, depth, isBlock,
            if (isBlock) contexts + BookBlockContext(id, contextTag ?: "div", properties, styles) else contexts,
            if (!isBlock && tag != "image") inline + BookInline(id, INLINE_TAGS[tag] ?: tag, properties, styles,
                if (tag == "a") fb2Link(attributes.fb2Href()) else null) else inline,
            styles["white-space"]?.lowercase() ?: parent?.whiteSpace, outlineItem, title)
        frames.add(frame)

        when (tag) {
            "empty-line" -> append("\u00a0", frame)
            "image" -> {
                val alt = attributes.getValue("alt").fb2Label(1024)
                val imageTitle = attributes.getValue("title").fb2Label(1024)
                val imageAttributes = buildMap {
                    (alt ?: imageTitle)?.let { put("alt", it) }
                    imageTitle?.let { put("title", it) }
                    fb2ImageId(attributes.fb2Href())?.let { put("assetId", it) }
                }
                append("\uFFFC", frame.copy(inline = inline + BookInline(id, "img", imageAttributes, styles)))
                hasContent = true
            }
        }
    }

    fun text(chars: CharArray, start: Int, length: Int) {
        val frame = frames.lastOrNull()?.takeIf { it.element != null } ?: return
        if (frame.tag in setOf("image", "empty-line")) return
        val text = CharBuffer.wrap(chars, start, length)
        val containsText = text.any { !it.isWhitespace() }
        frame.title?.appendBounded(text, TITLE_LIMIT)
        if (!containsText && paragraph == null && frame.whiteSpace !in BOOK_PRESERVED_WHITESPACE) return
        append(text, frame)
        if (containsText) hasContent = true
    }

    private fun append(text: CharSequence, frame: Frame) {
        val context = frame.contexts.last()
        var active = paragraph ?: BookParagraph(context, frame.contexts.dropLast(1)).also { paragraph = it }
        if ((active.text.length >= MAX_BOOK_CHUNK_LENGTH * 2 || active.spans.size >= 256) &&
            !active.text.last().isHighSurrogate() && text.firstOrNull()?.isLowSurrogate() != true &&
            (frame.whiteSpace in BOOK_PRESERVED_WHITESPACE || text.any { !it.isWhitespace() })
        ) {
            writer.append(active, continued = continued, continues = true)
            continued = true
            val pendingSpace = active.spacePending
            active = BookParagraph(active.context, active.ancestors, active.text.last())
            active.spacePending = pendingSpace
            paragraph = active
        }
        active.append(text, frame.inline, frame.whiteSpace, pendingAnchors)
    }

    private fun queueAnchor(fragment: String) {
        if (pendingAnchors.size >= 4096) fb2Limit("Too many FictionBook anchors at one position")
        pendingAnchors.add(fragment)
    }

    fun end() {
        val frame = frames.removeAt(frames.lastIndex)
        if (frame.block) flushParagraph()
        frame.element?.remove()
    }

    private fun flushParagraph() {
        val active = paragraph ?: return
        if (active.text.isNotEmpty()) writer.append(active, continued = continued)
        continued = false
        paragraph = null
    }

    fun finish(): BookSection {
        writer.finish(pendingAnchors)
        return section.copy(label = bodyTitle.toString().fb2Label(TITLE_LIMIT) ?: section.label)
    }

    fun navigation(): List<BookNavigationTarget> {
        fun convert(items: List<OutlineItem>): List<BookNavigationTarget> = buildList {
            for (item in items) {
                val children = convert(item.children)
                val label = item.label.toString().fb2Label(TITLE_LIMIT)
                if (label == null) addAll(children)
                else add(BookNavigationTarget(label, item.href, BookTarget(FB2_RESOURCE, item.fragment), children))
            }
        }
        return convert(outline)
    }

    private data class Frame(
        val element: Element? = null,
        val tag: String = "",
        val sectionDepth: Int = 0,
        val block: Boolean = false,
        val contexts: List<BookBlockContext> = emptyList(),
        val inline: List<BookInline> = emptyList(),
        val whiteSpace: String? = null,
        val outlineItem: OutlineItem? = null,
        val title: StringBuilder? = null,
    )

    private class OutlineItem(val fragment: String, val href: String?) {
        val label = StringBuilder()
        val children = mutableListOf<OutlineItem>()
    }

    private companion object {
        const val TITLE_LIMIT = 512
        val IGNORED = setOf("", "script", "iframe", "embed", "object", "audio", "video")
        val INLINE_TAGS = mapOf("emphasis" to "em", "strikethrough" to "s", "style" to "span")
        val INLINE_IMAGE_PARENTS = setOf("p", "v", "a", "emphasis", "strong", "strikethrough", "style",
            "code", "sub", "sup", "subtitle", "text-author", "td", "th")
        val CELL_ATTRIBUTES = listOf("colspan", "rowspan", "align", "valign")
        val BLOCK_DISPLAY = setOf("block", "table", "table-row", "table-cell")

        fun heading(depth: Int) = "h${depth.coerceIn(1, 6)}"

        fun defaultStyles(tag: String, attributes: Attributes): Map<String, String> = when (tag) {
            "v" -> mapOf("white-space" to "pre-wrap")
            "text-author", "date" -> mapOf("text-align" to "end", "font-style" to "italic")
            "td", "th" -> buildMap {
                attributes.getValue("align")?.lowercase()?.takeIf { it in setOf("left", "center", "right", "justify") }
                    ?.let { put("text-align", it) }
                attributes.getValue("valign")?.lowercase()?.takeIf { it in setOf("top", "middle", "bottom") }
                    ?.let { put("vertical-align", it) }
            }
            else -> emptyMap()
        }
    }
}
