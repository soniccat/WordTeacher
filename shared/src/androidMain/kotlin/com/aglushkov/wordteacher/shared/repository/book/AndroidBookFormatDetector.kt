package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.BookFormat
import okio.Path
import java.util.zip.ZipException
import java.util.zip.ZipFile

internal class AndroidBookFormatDetector : BookFormatDetector {
    override fun detect(path: Path, hints: BookSourceHints): BookFormat {
        if (isBookZip(path)) return detectArchive(path)
        if (path.toFile().inputStream().use(::hasFb2Root)) return BookFormat.FB2
        val mime = bookMime(hints.contentType)
        val format = textBookFormat(hints.displayName, null) ?: textBookFormat(hints.originalName, null)
            ?: textBookFormat(null, mime.takeIf { it in MARKDOWN_MIME_TYPES })
            ?: textBookFormat(null, hints.suggestedContentType) ?: textBookFormat(null, mime)
        if (format != null) {
            val isWebPage = hints.isDownload && (mime in BOOK_HTML_MIME_TYPES ||
                (mime !in MARKDOWN_MIME_TYPES && hasHtmlStart(path)))
            if (!isWebPage) return format
        }
        unsupportedBook("Expected an EPUB, FictionBook 2, plain text, or Markdown book")
    }

    private fun detectArchive(path: Path): BookFormat {
        try {
            ZipFile(path.toFile()).use { zip ->
                if (zip.isEpub()) return BookFormat.EPUB
                val entry = zip.fb2Entry()
                if (entry != null && zip.getInputStream(entry).use(::hasFb2Root)) return BookFormat.FB2
            }
        } catch (error: ZipException) {
            throw BookImportException(BookImportException.Reason.CORRUPT, "Invalid book archive", error)
        }
        unsupportedBook("The ZIP does not contain a FictionBook 2 or EPUB publication")
    }
}

internal fun isBookZip(path: Path): Boolean = path.toFile().inputStream().buffered().use {
    if (it.read() != 0x50 || it.read() != 0x4b) return@use false
    val signature = it.read() shl 8 or it.read()
    signature == 0x0304 || signature == 0x0506 || signature == 0x0708
}

internal fun textBookFormat(name: String?, mime: String?): BookFormat? =
    when (name?.substringAfterLast('.', "")?.lowercase()) {
        "md", "markdown" -> BookFormat.MARKDOWN
        "txt" -> BookFormat.TXT
        else -> when {
            mime in MARKDOWN_MIME_TYPES -> BookFormat.MARKDOWN
            mime == "text/plain" -> BookFormat.TXT
            else -> null
        }
    }

internal fun bookMime(contentType: String?) = contentType?.substringBefore(';')?.trim()?.lowercase()

internal val BOOK_HTML_MIME_TYPES = setOf("text/html", "application/xhtml+xml")
private val MARKDOWN_MIME_TYPES = setOf("text/markdown", "text/x-markdown")

internal fun hasHtmlStart(path: Path): Boolean = try {
    textBookReader(path, null).use {
        val prefix = CharArray(4096)
        val count = it.read(prefix)
        count > 0 && HTML_START.containsMatchIn(String(prefix, 0, count).trimStart())
    }
} catch (_: java.nio.charset.CharacterCodingException) {
    false
}

private val HTML_START = Regex("""^(?:<!doctype\s+html\b|<html\b|<head\b|<body\b)""", RegexOption.IGNORE_CASE)
