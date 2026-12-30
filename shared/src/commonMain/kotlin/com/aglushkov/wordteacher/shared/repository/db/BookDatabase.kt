package com.aglushkov.wordteacher.shared.repository.db

import com.aglushkov.wordteacher.db.DBBookAnchor
import com.aglushkov.wordteacher.db.DBBookAsset
import com.aglushkov.wordteacher.db.DBBookChunk
import com.aglushkov.wordteacher.db.DBBookNavigationEntry
import com.aglushkov.wordteacher.db.DBBookProgress
import com.aglushkov.wordteacher.db.DBBookSection
import com.aglushkov.wordteacher.maindb.MainDB
import com.aglushkov.wordteacher.shared.general.extensions.asFlow
import com.aglushkov.wordteacher.shared.general.extensions.firstLong
import com.aglushkov.wordteacher.shared.model.*
import com.aglushkov.wordteacher.shared.repository.book.*
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class BookDatabase internal constructor(private val db: MainDB) {
    private val queries = db.dBBookQueries
    private val json = Json { ignoreUnknownKeys = true }

    internal fun summaries() = queries.selectSummaries { id, title, authors, language, format,
        addedAt, isComplete, coverAssetId, lastReadAt ->
        BookSummary(id, title, json.decodeFromString(authors), language, BookFormat.valueOf(format),
            checkNotNull(addedAt), isComplete != 0L, coverAssetId, lastReadAt)
    }.asFlow().map { it.executeAsList() }

    internal fun open(id: Long): Book? = db.transactionWithResult {
        val row = queries.selectReady(id).executeAsOneOrNull() ?: return@transactionWithResult null
        val metadata = BookMetadata(row.title, json.decodeFromString(row.authorsJson),
            row.language, row.publisher, row.identifier, row.description)
        val sections = queries.selectSections(id).executeAsList().map {
            BookSection(it.sectionId, it.orderIndex, it.label, it.resourceKey, it.language,
                it.isLinear != 0L, json.decodeFromString(it.stylesheetKeysJson), it.mediaOverlayKey,
                chunkCount = (it.lastChunkIndex ?: -1L) + 1L)
        }
        val navigation = queries.selectNavigation(id).executeAsList().map {
            BookNavigationEntry(
                it.entryId, it.parentId, it.siblingOrder, it.label, BookNavigationKind.valueOf(it.kind),
                BookNavigationProvenance.valueOf(it.provenance), it.originalHref,
                it.resourceKey?.let { key -> BookTarget(key, it.fragmentId.orEmpty()) },
                it.sectionId?.let { section ->
                    BookLocator(section, checkNotNull(it.chunkIndex), checkNotNull(it.utf16Offset).toInt())
                },
            )
        }
        Book(id, metadata, BookFormat.valueOf(row.format), BookSourceKind.valueOf(row.sourceKind),
            row.source, checkNotNull(row.addedAt), row.isComplete != 0L, row.coverAssetId,
            row.contentVersion, row.styleVersion, sections, navigation, progress(id))
    }

    internal fun chunks(bookId: Long, sectionId: Long, from: Long, count: Int) =
        queries.selectChunks(bookId, sectionId, from, count.toLong()).executeAsList().map {
            BookChunk(it.sectionId, it.chunkIndex, it.text, json.decodeFromString(it.styleJson))
        }

    internal fun anchor(bookId: Long, target: BookTarget): BookLocator? =
        queries.selectReadyAnchor(bookId, target.resourceKey, target.fragmentId) { section, chunk, offset ->
            BookLocator(section, chunk, offset.toInt())
        }.executeAsOneOrNull()

    internal fun hasAnchor(bookId: Long, target: BookTarget): Boolean =
        queries.selectAnchor(bookId, target.resourceKey, target.fragmentId).executeAsOneOrNull() != null

    internal fun asset(bookId: Long, assetId: String) = queries.selectReadyAsset(bookId, assetId).executeAsOneOrNull()

    internal fun originalFileKey(bookId: Long) = queries.selectReady(bookId).executeAsOneOrNull()?.fileKey

    private fun progress(bookId: Long): BookReadingProgress? =
        queries.selectProgress(bookId).executeAsOneOrNull()?.let {
            BookReadingProgress(BookLocator(it.sectionId, it.chunkIndex, it.utf16Offset.toInt()),
                it.contentVersion, it.updatedAt, it.resourceKey?.let { key -> BookTarget(key, it.fragmentId.orEmpty()) },
                it.textContext)
        }

    internal fun saveProgress(bookId: Long, progress: BookReadingProgress): Boolean = db.transactionWithResult {
        val book = queries.selectReady(bookId).executeAsOneOrNull() ?: return@transactionWithResult false
        if (progress.contentVersion != book.contentVersion) return@transactionWithResult false
        val (section, index, offset) = progress.locator
        val row = queries.selectChunks(bookId, section, index, 1).executeAsOneOrNull()
            ?: return@transactionWithResult false
        if (row.chunkIndex != index || offset !in 0..row.utf16Length.toInt() ||
            (offset < row.text.length && row.text[offset].isLowSurrogate())
        ) return@transactionWithResult false
        val previous = queries.selectProgress(bookId).executeAsOneOrNull()
        if (previous != null && previous.updatedAt > progress.updatedAt) return@transactionWithResult false
        queries.upsertProgress(DBBookProgress(bookId, section, index, offset.toLong(), progress.contentVersion,
            progress.sourceTarget?.resourceKey, progress.sourceTarget?.fragmentId,
            progress.textContext, progress.updatedAt))
        true
    }

    internal fun setComplete(id: Long, isComplete: Boolean) {
        queries.setComplete(if (isComplete) 1L else 0L, id)
    }

    internal fun existingBook(fingerprint: String) =
        queries.selectReadyIdByFingerprint(fingerprint).executeAsOneOrNull()

    internal fun beginImport(
        metadata: BookMetadata,
        format: BookFormat,
        sourceKind: BookSourceKind,
        source: String?,
        fingerprint: String,
        fileKey: String,
    ): Long = db.transactionWithResult {
        queries.insertBook(metadata.title, json.encodeToString(metadata.authors), metadata.language, format.name,
            metadata.publisher, metadata.identifier, metadata.description, sourceKind.name, source, fingerprint,
            fileKey, BOOK_CONTENT_VERSION, BOOK_STYLE_VERSION)
        checkNotNull(queries.lastInsertedBookId().firstLong().value)
    }

    internal fun addSection(id: Long, section: BookSection) {
        queries.insertSection(DBBookSection(id, section.id, section.orderIndex, section.label, section.resourceKey,
            section.language, if (section.isLinear) 1L else 0L, json.encodeToString(section.stylesheetAssetIds),
            section.mediaOverlayAssetId))
    }

    internal fun updateSection(id: Long, section: BookSection) = queries.updateSection(
        section.label, section.language, json.encodeToString(section.stylesheetAssetIds), id, section.id,
    )

    internal fun addChunks(bookId: Long, chunks: List<Pair<BookChunk, List<BookAnchor>>>) = db.transaction {
        for ((chunk, anchors) in chunks) {
            val style = json.encodeToString(chunk.style)
            if (style.length > 200_000) {
                throw BookImportException(BookImportException.Reason.LIMIT_EXCEEDED, "An EPUB chunk has too much styling")
            }
            queries.insertChunk(DBBookChunk(bookId, chunk.sectionId, chunk.index, chunk.text,
                chunk.text.length.toLong(), style))
            for ((target, locator) in anchors) {
                queries.insertAnchor(DBBookAnchor(bookId, target.resourceKey, target.fragmentId,
                    locator.sectionId, locator.chunkIndex, locator.utf16Offset.toLong()))
            }
        }
    }

    internal fun addNavigation(bookId: Long, entries: List<BookNavigationEntry>) = db.transaction {
        for (entry in entries) {
            queries.insertNavigation(DBBookNavigationEntry(bookId, entry.id, entry.parentId, entry.siblingOrder,
                entry.label, entry.kind.name, entry.provenance.name, entry.originalHref, entry.target?.resourceKey,
                entry.target?.fragmentId))
        }
    }

    internal fun addAsset(
        bookId: Long, id: String, resourceKey: String?, mimeType: String, fileKey: String, size: Long,
        width: Int?, height: Int?,
    ) = queries.insertAsset(DBBookAsset(bookId, id, resourceKey, mimeType, fileKey, size, width?.toLong(), height?.toLong()))

    internal fun markReady(id: Long, addedAt: Long, coverAssetId: String?) = queries.markReady(addedAt, coverAssetId, id)

    internal fun markDeleting(id: Long): String? = db.transactionWithResult {
        val key = originalFileKey(id)
            ?: return@transactionWithResult queries.selectDeletingFileKey(id).executeAsOneOrNull()
        queries.markDeleting(id)
        key
    }

    internal fun pending() = queries.selectPending().executeAsList()
    internal fun fileKeys() = queries.selectFileKeys().executeAsList()

    internal fun deleteRows(id: Long) = db.transaction {
        queries.deleteProgress(id)
        queries.deleteNavigation(id)
        queries.deleteAnchors(id)
        queries.deleteChunks(id)
        queries.deleteSections(id)
        queries.deleteAssets(id)
        queries.deleteBook(id)
    }
}
