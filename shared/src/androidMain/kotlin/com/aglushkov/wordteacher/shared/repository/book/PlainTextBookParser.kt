package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.BookBlockContext
import com.aglushkov.wordteacher.shared.model.BookMetadata
import com.aglushkov.wordteacher.shared.model.BookNavigationKind
import com.aglushkov.wordteacher.shared.model.BookNavigationProvenance
import com.aglushkov.wordteacher.shared.model.BookSection
import com.aglushkov.wordteacher.shared.model.BookTarget
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Path
import java.nio.charset.CharacterCodingException

internal class PlainTextBookParser : BookParser {
    override suspend fun parse(path: Path, options: BookParseOptions, sink: BookImportSink): String? {
        val section = BookSection(0, 0, null, "book.txt", null, true)
        sink.begin(BookMetadata(options.fallbackTitle))
        sink.beginSection(section)
        val content = PlainTextContent(section, sink)
        val buffer = CharArray(MAX_BOOK_CHUNK_LENGTH)
        try {
            textBookReader(path, options.charsetName).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = reader.read(buffer)
                    if (count < 0) break
                    for (i in 0 until count) content.accept(buffer[i])
                }
            }
        } catch (error: CharacterCodingException) {
            textEncodingError(error)
        }
        content.finish()
        return null
    }
}

private class PlainTextContent(private val section: BookSection, private val sink: BookImportSink) {
    private val writer = BookChunkWriter(section, sink)
    private val pending = linkedSetOf("")
    private val headings = mutableListOf<BookHeading>()
    private val line = StringBuilder()
    private var elementId = 0L
    private var paragraph: BookParagraph? = null
    private var continued = false
    private var longLine = false
    private var afterCarriageReturn = false

    fun accept(character: Char) {
        checkTextBookCharacter(character)
        if (afterCarriageReturn && character == '\n') {
            afterCarriageReturn = false
            return
        }
        afterCarriageReturn = character == '\r'
        when (character) {
            '\n', '\r' -> endLine()
            '\u000c' -> {
                if (line.isNotEmpty() || longLine) endLine()
                flushParagraph()
                writer.append(block(BookBlockContext(++elementId, "hr", mapOf("pageBreak" to "true")), "\u000c"))
            }
            else -> {
                line.append(character)
                if (line.length >= MAX_BOOK_CHUNK_LENGTH && !character.isHighSurrogate()) {
                    appendLinePart()
                    longLine = true
                }
            }
        }
    }

    fun finish() {
        if (line.isNotEmpty() || longLine) endLine()
        flushParagraph()
        writer.finish(pending)
        if (headings.isNotEmpty()) {
            sink.navigation(BookNavigationKind.TOC, headingNavigation(headings), BookNavigationProvenance.HEADING)
        }
    }

    private fun endLine() {
        val heading = if (!longLine && line.length <= 512) CHAPTER.matchEntire(line.trim()) else null
        when {
            heading != null -> {
                flushParagraph()
                if (headings.size >= 16_384) textBookLimit("Too many plain text chapter markers")
                val level = if (heading.groupValues[1].equals("chapter", true) ||
                    heading.groupValues[1].equals("глава", true)
                ) 2 else 1
                val fragment = "chapter-${headings.size + 1}"
                headings.add(BookHeading(level, line.trim().toString(), BookTarget(section.resourceKey, fragment)))
                pending.add(fragment)
                writer.append(block(BookBlockContext(++elementId, "h$level"), line))
            }
            !longLine && line.isBlank() -> {
                flushParagraph()
                writer.append(block(BookBlockContext(++elementId, "p"), line))
            }
            else -> appendLinePart()
        }
        line.clear()
        longLine = false
    }

    private fun appendLinePart() {
        val existing = paragraph
        val current = existing ?: block(BookBlockContext(++elementId, "p")).also { paragraph = it }
        if (!longLine && existing != null) current.text.append('\n')
        current.text.append(line)
        line.clear()
        if (current.text.length > MAX_BOOK_CHUNK_LENGTH * 2) {
            writer.append(current, continued = continued, continues = true)
            paragraph = BookParagraph(current.context, emptyList())
            continued = true
        }
    }

    private fun flushParagraph() {
        paragraph?.takeIf { it.text.isNotEmpty() }?.let { writer.append(it, continued = continued) }
        paragraph = null
        continued = false
    }

    private fun block(context: BookBlockContext, text: CharSequence = "") =
        BookParagraph(context, emptyList()).apply {
            acceptAnchors(pending)
            this.text.append(text)
        }
}

private val CHAPTER = Regex(
    """(chapter|part|book|глава|часть|книга)\s+(?:\d+|(?-i:[IVXLCDM]+))(?:\s*[:.\-–—]\s*.*|\s+.+)?""",
    RegexOption.IGNORE_CASE,
)
