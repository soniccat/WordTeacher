package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.BookBlock
import com.aglushkov.wordteacher.shared.model.BookBlockContext
import com.aglushkov.wordteacher.shared.model.BookChunk
import com.aglushkov.wordteacher.shared.model.BookLink
import com.aglushkov.wordteacher.shared.model.BookLocator
import com.aglushkov.wordteacher.shared.model.BookSection
import com.aglushkov.wordteacher.shared.model.BookSpan
import com.aglushkov.wordteacher.shared.model.BookStyle
import com.aglushkov.wordteacher.shared.model.BookTarget

internal data class BookInline(
    val id: Long, val tag: String, val attributes: Map<String, String>, val styles: Map<String, String>,
    val link: BookLink? = null,
)

internal class BookParagraph(
    val context: BookBlockContext,
    val ancestors: List<BookBlockContext>,
    private val priorCharacter: Char? = null,
) {
    val text = StringBuilder()
    val anchors = mutableListOf<Pair<String, Int>>()
    val spans = mutableMapOf<Long, MutableList<BookSpan>>()
    var spacePending = false

    fun acceptAnchors(pending: MutableSet<String>) {
        if (pending.isEmpty()) return
        pending.forEach { anchors.add(it to text.length) }
        pending.clear()
    }

    fun append(raw: CharSequence, inline: List<BookInline>, whiteSpace: String?, pendingAnchors: MutableSet<String>) {
        val preserve = whiteSpace in BOOK_PRESERVED_WHITESPACE
        var spanStart = -1
        for (character in raw) {
            if (!preserve && (character == ' ' || character == '\t' || character == '\n' ||
                    character == '\r' || character == '\u000c')
            ) {
                if (whiteSpace == "pre-line" && character == '\n') {
                    spacePending = false
                } else {
                    val previous = text.lastOrNull() ?: priorCharacter
                    spacePending = previous != null && previous != '\n'
                    continue
                }
            }
            if (spacePending && character != '\n') text.append(' ')
            spacePending = false
            acceptAnchors(pendingAnchors)
            if (spanStart < 0) spanStart = text.length
            text.append(character)
        }
        if (spanStart >= 0) addSpans(inline, spanStart, text.length)
    }

    private fun addSpans(inline: List<BookInline>, start: Int, end: Int) {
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

internal class BookChunkWriter(
    private val section: BookSection,
    private val sink: BookImportSink,
    private val fragmentResourceKey: String = section.resourceKey,
) {
    private var index = 0L
    private val text = StringBuilder()
    private val blocks = mutableListOf<BookBlock>()
    private val spans = mutableListOf<BookSpan>()
    private val anchors = mutableListOf<BookAnchor>()

    fun append(paragraph: BookParagraph, continued: Boolean = false, continues: Boolean = false) {
        val content = paragraph.text
        if (blocks.size >= 24 || spans.size >= 512 ||
            (blocks.isNotEmpty() && text.length + 1 + content.length > MAX_BOOK_CHUNK_LENGTH)
        ) flush()

        val orderedSpans = paragraph.spans.values.flatten().sortedBy { it.start }
        var nextSpan = 0
        var nextAnchor = 0
        val activeSpans = mutableListOf<BookSpan>()
        var start = 0
        do {
            val end = chunkEnd(content, start, minOf(content.length, start + MAX_BOOK_CHUNK_LENGTH))
            if (blocks.isNotEmpty()) text.append('\n')
            val destination = text.length
            text.append(content, start, end)
            val context = paragraph.context
            blocks.add(BookBlock(destination, text.length, context.tag, context.elementId, context.attributes,
                context.styles, paragraph.ancestors, continued || start > 0, continues || end < content.length))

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
        if (continues) flush()
    }

    fun finish(pending: Set<String>) {
        pending.forEach { anchor(it, text.length) }
        if (blocks.isNotEmpty() || anchors.isNotEmpty() || index == 0L) flush()
    }

    private fun anchor(fragmentId: String, offset: Int) {
        val resourceKey = if (fragmentId.isEmpty()) section.resourceKey else fragmentResourceKey
        anchors.add(BookAnchor(BookTarget(resourceKey, fragmentId), BookLocator(section.id, index, offset)))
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

internal val BOOK_PRESERVED_WHITESPACE = setOf("pre", "pre-wrap", "break-spaces")
private val COMBINING_MARKS = setOf(Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(),
    Character.ENCLOSING_MARK.toInt())
