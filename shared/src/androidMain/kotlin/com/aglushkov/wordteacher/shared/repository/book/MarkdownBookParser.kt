package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.BookBlockContext
import com.aglushkov.wordteacher.shared.model.BookMetadata
import com.aglushkov.wordteacher.shared.model.BookNavigationKind
import com.aglushkov.wordteacher.shared.model.BookNavigationProvenance
import com.aglushkov.wordteacher.shared.model.BookSection
import com.aglushkov.wordteacher.shared.model.BookTarget
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Path
import org.commonmark.node.*
import org.commonmark.parser.Parser
import java.io.FilterReader
import java.nio.charset.CharacterCodingException

internal class MarkdownBookParser : BookParser {
    override suspend fun parse(path: Path, options: BookParseOptions, sink: BookImportSink): String? {
        if (path.toFile().length() > MAX_MARKDOWN_BYTES) textBookLimit("The Markdown file exceeds the size limit")
        val job = currentCoroutineContext()[Job]
        val document = try {
            object : FilterReader(textBookReader(path, options.charsetName)) {
                override fun read(buffer: CharArray, offset: Int, length: Int): Int {
                    job?.ensureActive()
                    val count = super.read(buffer, offset, length)
                    for (i in offset until offset + count) checkTextBookCharacter(buffer[i])
                    return count
                }
            }.use { Parser.builder().build().parseReader(it) }
        } catch (error: CharacterCodingException) {
            textEncodingError(error)
        }
        val section = BookSection(0, 0, null, "book.md", null, true)
        sink.begin(BookMetadata(options.fallbackTitle))
        sink.beginSection(section)
        MarkdownContent(section, sink, job).map(document)
        return null
    }

    private companion object {
        const val MAX_MARKDOWN_BYTES = 2L * 1024 * 1024
    }
}

private class MarkdownContent(
    private val section: BookSection,
    private val sink: BookImportSink,
    private val job: Job?,
) {
    private val writer = BookChunkWriter(section, sink)
    private val pending = linkedSetOf("")
    private val headings = mutableListOf<BookHeading>()
    private val slugs = hashSetOf<String>()
    private val nextSuffix = mutableMapOf<String, Int>()
    private val renderedListItems = hashSetOf<Long>()
    private var elementId = 0L
    private var nodeCount = 0

    fun map(document: Node) {
        block(document, emptyList(), 0)
        writer.finish(pending)
        if (headings.isNotEmpty()) {
            sink.navigation(BookNavigationKind.TOC, headingNavigation(headings), BookNavigationProvenance.HEADING)
        }
    }

    private fun block(node: Node, ancestors: List<BookBlockContext>, depth: Int) {
        checkNode(depth)
        when (node) {
            is BulletList, is OrderedList -> {
                val start = (node as? OrderedList)?.markerStartNumber
                val list = BookBlockContext(++elementId, if (start == null) "ul" else "ol",
                    start?.let { mapOf("start" to it.toString()) }.orEmpty())
                var number = start
                for (item in node.children()) {
                    checkNode(depth + 1)
                    val attributes = number?.let { mapOf("listNumber" to it.toString()) }.orEmpty()
                    val itemAncestors = ancestors + list + BookBlockContext(++elementId, "li", attributes)
                    if (item.firstChild == null) writer.append(paragraph("p", itemAncestors))
                    for (child in item.children()) block(child, itemAncestors, depth + 2)
                    number = number?.plus(1)
                }
            }
            is BlockQuote -> {
                val quote = BookBlockContext(++elementId, "blockquote")
                for (child in node.children()) block(child, ancestors + quote, depth + 1)
            }
            is Heading, is Paragraph -> {
                val level = (node as? Heading)?.level
                val paragraph = paragraph(level?.let { "h$it" } ?: "p", ancestors)
                for (child in node.children()) inline(child, paragraph, emptyList(), depth + 1)
                if (level != null) {
                    val label = paragraph.text.trim().toString().replace(HEADING_WHITESPACE, " ").take(512)
                    if (label.isNotBlank()) {
                        val slug = uniqueSlug(label)
                        headings.add(BookHeading(level, label, BookTarget(section.resourceKey, slug)))
                        paragraph.anchors.add(slug to 0)
                    }
                }
                writer.append(paragraph)
            }
            is FencedCodeBlock -> literalBlock("pre", node.literal, ancestors,
                mapOf("info" to node.info.orEmpty().take(512)))
            is IndentedCodeBlock -> literalBlock("pre", node.literal, ancestors)
            is HtmlBlock -> literalBlock("p", node.literal, ancestors)
            is ThematicBreak -> writer.append(paragraph("hr", ancestors))
            else -> for (child in node.children()) block(child, ancestors, depth + 1)
        }
    }

    private fun inline(node: Node, paragraph: BookParagraph, frames: List<BookInline>, depth: Int) {
        checkNode(depth)
        val tag = when (node) {
            is Emphasis -> "em"
            is StrongEmphasis -> "strong"
            is Code -> "code"
            is Link -> "a"
            is Image -> "image-alt"
            else -> null
        }
        val link = (node as? Link)?.destination?.takeIf { it.length in 1..2048 }
            ?.let { bookLink(section.resourceKey, it) }
            ?.takeIf { it.externalUrl != null || it.target?.resourceKey == section.resourceKey }
        val attributes = (node as? Image)?.destination?.take(2048)?.let { mapOf("src" to it) }.orEmpty()
        val next = if (tag == null || (node is Link && link == null)) frames
            else frames + BookInline(++elementId, tag, attributes, emptyMap(), link)
        val text = when (node) {
            is Text -> node.literal
            is Code -> node.literal
            is HtmlInline -> node.literal
            is HardLineBreak, is SoftLineBreak -> "\n"
            else -> null
        }
        if (text != null) paragraph.append(text, next, "pre-wrap", pending)
        else for (child in node.children()) inline(child, paragraph, next, depth + 1)
    }

    private fun paragraph(
        tag: String, ancestors: List<BookBlockContext>, attributes: Map<String, String> = emptyMap(),
    ): BookParagraph {
        val listItem = ancestors.lastOrNull { it.tag == "li" }
        val blockAttributes = if (listItem != null && !renderedListItems.add(listItem.elementId))
            attributes + ("hideListMarker" to "true") else attributes
        return BookParagraph(BookBlockContext(++elementId, tag, blockAttributes), ancestors).also {
            it.acceptAnchors(pending)
        }
    }

    private fun literalBlock(
        tag: String, text: String, ancestors: List<BookBlockContext>,
        attributes: Map<String, String> = emptyMap(),
    ) {
        writer.append(paragraph(tag, ancestors, attributes).apply { this.text.append(text) })
    }

    private fun uniqueSlug(label: String): String {
        val base = SLUG_WHITESPACE.replace(SLUG_PUNCTUATION.replace(label.lowercase(), ""), "-")
            .trim('-').ifEmpty { "heading" }
        if (slugs.add(base)) return base
        var suffix = nextSuffix[base] ?: 1
        while (!slugs.add("$base-$suffix")) suffix++
        nextSuffix[base] = suffix + 1
        return "$base-$suffix"
    }

    private fun checkNode(depth: Int) {
        job?.ensureActive()
        if (depth > 64 || ++nodeCount > 65_000) textBookLimit("The Markdown document is too complex")
    }

    private fun Node.children() = generateSequence(firstChild) { it.next }
}

private val HEADING_WHITESPACE = Regex("""\s+""")
private val SLUG_WHITESPACE = Regex("""\s""")
private val SLUG_PUNCTUATION = Regex("""[^\p{L}\p{M}\p{N}\s_-]""")
