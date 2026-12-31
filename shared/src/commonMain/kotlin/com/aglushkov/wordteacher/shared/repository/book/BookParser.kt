package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.BookChunk
import com.aglushkov.wordteacher.shared.model.BookFormat
import com.aglushkov.wordteacher.shared.model.BookLocator
import com.aglushkov.wordteacher.shared.model.BookMetadata
import com.aglushkov.wordteacher.shared.model.BookNavigationProvenance
import com.aglushkov.wordteacher.shared.model.BookNavigationKind
import com.aglushkov.wordteacher.shared.model.BookSection
import com.aglushkov.wordteacher.shared.model.BookTarget
import okio.Path
import okio.Source

sealed interface BookImportSource {
    class File(
        val displayName: String?,
        val contentType: String? = null,
        val open: suspend () -> Source,
    ) : BookImportSource

    data class Url(
        val url: String,
        val suggestedName: String? = null,
        val suggestedContentType: String? = null,
        val stagedId: String? = null,
    ) : BookImportSource
}

sealed interface BookUrlImportResult {
    data class Imported(val bookId: Long) : BookUrlImportResult
    data class WebPage(val downloads: List<BookDownloadLink>, val stagedId: String) : BookUrlImportResult
}

data class BookDownloadLink(
    val url: String,
    val label: String,
    val suggestedName: String? = null,
    val suggestedContentType: String? = null,
)

enum class BookTextEncoding(val charsetName: String) {
    WINDOWS_1251("windows-1251"),
    WINDOWS_1252("windows-1252"),
}

internal fun interface BookDownloadDiscovery {
    fun find(path: Path, url: String, contentType: String?): List<BookDownloadLink>
}

class BookImportException(
    val reason: Reason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    enum class Reason {
        UNSUPPORTED_FORMAT, FIXED_LAYOUT, PROTECTED, CORRUPT, TEXT_ENCODING, LIMIT_EXCEEDED, NETWORK, FILE_ACCESS
    }
}

internal const val BOOK_CONTENT_VERSION = 1L
internal const val BOOK_STYLE_VERSION = 1L
internal const val MAX_BOOK_CHUNK_LENGTH = 8 * 1024

internal fun interface BookFormatDetector {
    fun detect(path: Path, hints: BookSourceHints): BookFormat
}

internal data class BookSourceHints(
    val displayName: String?,
    val contentType: String?,
    val isDownload: Boolean,
    val suggestedContentType: String? = null,
    val originalName: String? = null,
)

internal data class BookParseOptions(
    val fallbackTitle: String,
    val charsetName: String?,
    val sourceUrl: String? = null,
)

internal interface BookParser {
    suspend fun parse(path: Path, options: BookParseOptions, sink: BookImportSink): String?
}

internal interface BookImportSink {
    fun begin(metadata: BookMetadata)
    fun beginSection(section: BookSection)
    fun updateSection(section: BookSection)
    fun chunk(chunk: BookChunk, anchors: List<BookAnchor>)
    fun hasAnchor(target: BookTarget): Boolean
    fun navigation(
        kind: BookNavigationKind,
        entries: List<BookNavigationTarget>,
        provenance: BookNavigationProvenance = BookNavigationProvenance.AUTHORED,
    )
    suspend fun asset(
        id: String,
        resourceKey: String?,
        mimeType: String,
        width: Int? = null,
        height: Int? = null,
        open: () -> Source,
    ): Path
    suspend fun progress(fraction: Float?)
}

internal data class BookAnchor(val target: BookTarget, val locator: BookLocator)

internal data class BookNavigationTarget(
    val label: String,
    val originalHref: String? = null,
    val target: BookTarget? = null,
    val children: List<BookNavigationTarget> = emptyList(),
)

internal data class BookHeading(val level: Int, val label: String, val target: BookTarget)
