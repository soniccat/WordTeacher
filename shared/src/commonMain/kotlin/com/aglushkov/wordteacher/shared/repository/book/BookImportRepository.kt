package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.general.Logger
import com.aglushkov.wordteacher.shared.general.e
import com.aglushkov.wordteacher.shared.general.TimeSource
import com.aglushkov.wordteacher.shared.general.resource.RESOURCE_UNDEFINED_PROGRESS
import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.model.*
import com.aglushkov.wordteacher.shared.repository.db.AppDatabase
import com.aglushkov.wordteacher.shared.repository.db.BookDatabase
import io.ktor.http.ContentType
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.IOException
import okio.Source

class BookImportRepository internal constructor(
    private val database: AppDatabase,
    private val files: BookFileStore,
    private val detector: BookFormatDetector,
    private val parsers: Map<BookFormat, BookParser>,
    private val urlLoader: BookUrlLoader,
    private val timeSource: TimeSource,
    private val downloadDiscovery: BookDownloadDiscovery,
) {
    private val books = database.books
    private var stagedPage: StagedPage? = null

    private data class StagedPage(
        val key: String, val url: String, val hash: String, val response: BookDownloadResponse,
    )

    suspend fun discardSharedPage(stagedId: String) = withContext(NonCancellable + Dispatchers.IO) {
        files.mutationLock.withLock {
            if (stagedPage?.key == stagedId) {
                stagedPage = null
                try {
                    files.discardStage(stagedId)
                } catch (_: IOException) {
                    Logger.e("Could not clean up the staged HTML page", "BookImportRepository")
                }
            }
        }
    }

    fun import(source: BookImportSource, encoding: BookTextEncoding? = null): Flow<Resource<Long>> = runImport { progress ->
        (importLocked(source, discoverDownloads = false, encoding, progress) as BookUrlImportResult.Imported).bookId
    }

    fun importSharedUrl(url: String, encoding: BookTextEncoding? = null): Flow<Resource<BookUrlImportResult>> = runImport { progress ->
        importLocked(BookImportSource.Url(url), discoverDownloads = true, encoding, progress)
    }

    private fun <T> runImport(load: suspend (suspend (Float) -> Unit) -> T): Flow<Resource<T>> = flow<Resource<T>> {
        emit(Resource.Loading(progress = RESOURCE_UNDEFINED_PROGRESS))
        database.awaitBooks()
        val result = files.mutationLock.withLock {
            reconcileLocked()
            var lastProgress = RESOURCE_UNDEFINED_PROGRESS
            load { progress ->
                if (progress - lastProgress >= 0.01f) {
                    emit(Resource.Loading(progress = progress))
                    lastProgress = progress
                }
            }
        }
        emit(Resource.Loaded(result))
    }.catch { error ->
        if (error is CancellationException || error !is Exception) throw error
        val reason = (error as? BookImportException)?.reason
        emit(Resource.Error(error, canTryAgain = reason == null ||
            reason == BookImportException.Reason.NETWORK || reason == BookImportException.Reason.FILE_ACCESS))
    }.flowOn(Dispatchers.IO)

    suspend fun reconcile() = withContext(Dispatchers.IO) {
        database.awaitBooks()
        files.mutationLock.withLock { reconcileLocked() }
    }

    private fun reconcileLocked() {
        for (row in books.pending()) {
            try {
                files.delete(row.fileKey)
                books.deleteRows(row.id)
            } catch (error: IOException) {
                Logger.e("Could not clean up book ${row.id}", "BookImportRepository")
            }
        }
        files.removeOrphans(books.fileKeys().toSet(), stagedPage?.key)
    }

    private suspend fun importLocked(
        source: BookImportSource, discoverDownloads: Boolean, encoding: BookTextEncoding?, progress: suspend (Float) -> Unit,
    ): BookUrlImportResult {
        val url = source as? BookImportSource.Url
        val preview = url?.let { stagedPage?.takeIf { page -> page.key == it.stagedId && page.url == it.url } }
        val key = preview?.key ?: files.createStage()
        if (preview != null) stagedPage = null
        var pendingId: Long? = null
        try {
            val path = files.stagedSource(key)
            val sourceHash: String
            val sourceKind: BookSourceKind
            val sourceLabel: String?
            var download: BookDownloadResponse? = null
            when (source) {
                is BookImportSource.File -> {
                    sourceKind = BookSourceKind.FILE
                    sourceLabel = source.displayName
                    sourceHash = try {
                        files.stageFile(path, source.open())
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: BookImportException) {
                        throw error
                    } catch (error: Exception) {
                        throw BookImportException(BookImportException.Reason.FILE_ACCESS, "Could not read the book file", error)
                    }
                }
                is BookImportSource.Url -> {
                    sourceKind = BookSourceKind.URL
                    sourceLabel = source.url
                    if (preview != null) {
                        sourceHash = preview.hash
                        download = preview.response
                    } else {
                        sourceHash = files.writeSource(path) { output ->
                            download = urlLoader.load(source.url, output) { fraction -> fraction?.let { progress(0.35f * it) } }
                        }
                    }
                }
            }
            val file = source as? BookImportSource.File
            val displayName = (file?.displayName ?: download?.attachmentName ?: url?.suggestedName ?: download?.displayName)
                ?.substringAfterLast('/')?.substringAfterLast('\\')
            val originalName = url?.url?.let { Url(it).segments.lastOrNull() }
            val hints = BookSourceHints(displayName, file?.contentType ?: download?.contentType,
                download != null, url?.suggestedContentType, originalName)
            val format = detector.detect(path, hints)
            val response = download
            if (discoverDownloads && format == BookFormat.HTML && response != null && url != null) {
                val links = downloadDiscovery.find(path, response.url, response.contentType)
                stagedPage?.let { files.discardStage(it.key) }
                stagedPage = StagedPage(key, url.url, sourceHash, response)
                return BookUrlImportResult.WebPage(links, key)
            }
            val isText = format == BookFormat.TXT || format == BookFormat.MARKDOWN
            val fingerprint = if (isText) "${format.name}:$sourceHash" else sourceHash
            val duplicate = books.existingBook(fingerprint)
            if (duplicate != null) {
                files.discardStage(key)
                return BookUrlImportResult.Imported(duplicate)
            }
            val parser = parsers[format]
                ?: throw BookImportException(BookImportException.Reason.UNSUPPORTED_FORMAT, "Unsupported book format")
            val sink = DatabaseBookImportSink(
                books, files, key, onBegin = { metadata ->
                    books.beginImport(metadata, format, sourceKind, sourceLabel, fingerprint, key)
                        .also { pendingId = it }
                }, onProgress = { fraction -> progress(0.35f + 0.64f * (fraction ?: 0f)) },
            )
            progress(0.35f)
            val fallbackTitle = displayName
                ?.let { if (it.endsWith(".fb2.zip", true)) it.dropLast(8) else it.substringBeforeLast('.') }
                ?.trim()?.takeIf { it.isNotBlank() }?.take(512) ?: "Untitled book"
            val charsetName = encoding?.charsetName ?: hints.contentType?.let {
                runCatching { ContentType.parse(it).parameter("charset") }.getOrNull()
            }
            val cover = parser.parse(path, BookParseOptions(fallbackTitle, charsetName, response?.url), sink)
            sink.finish()
            currentCoroutineContext().ensureActive()
            files.promote(key)
            val id = checkNotNull(pendingId)
            books.markReady(id, timeSource.timeInMilliseconds(), cover)
            return BookUrlImportResult.Imported(id)
        } catch (error: Throwable) {
            try {
                files.delete(key)
                pendingId?.let(books::deleteRows)
            } catch (cleanupError: Exception) {
                error.addSuppressed(cleanupError)
            }
            throw error
        }
    }
}

private class DatabaseBookImportSink(
    private val books: BookDatabase,
    private val files: BookFileStore,
    private val key: String,
    private val onBegin: (BookMetadata) -> Long,
    private val onProgress: suspend (Float?) -> Unit,
) : BookImportSink {
    private var bookId: Long? = null
    private val id: Long get() = checkNotNull(bookId)
    private var entryId = 0L
    private val chunks = mutableListOf<Pair<BookChunk, List<BookAnchor>>>()

    override fun begin(metadata: BookMetadata) {
        check(bookId == null)
        bookId = onBegin(metadata)
    }

    override fun beginSection(section: BookSection) {
        flushChunks()
        books.addSection(id, section)
    }

    override fun updateSection(section: BookSection) {
        books.updateSection(id, section)
    }

    override fun chunk(chunk: BookChunk, anchors: List<BookAnchor>) {
        check(chunk.text.length <= MAX_BOOK_CHUNK_LENGTH)
        chunks.add(chunk to anchors)
        if (chunks.size >= 16) flushChunks()
    }

    override fun hasAnchor(target: BookTarget): Boolean {
        flushChunks()
        return books.hasAnchor(id, target)
    }

    override fun navigation(
        kind: BookNavigationKind,
        entries: List<BookNavigationTarget>,
        provenance: BookNavigationProvenance,
    ) {
        flushChunks()
        val published = mutableListOf<BookNavigationEntry>()
        fun add(list: List<BookNavigationTarget>, parent: Long?) {
            for ((order, entry) in list.withIndex()) {
                val entryId = ++this.entryId
                published.add(BookNavigationEntry(entryId, parent, order.toLong(), entry.label, kind,
                    provenance, entry.originalHref, entry.target, null))
                add(entry.children, entryId)
            }
        }
        add(entries, null)
        books.addNavigation(id, published)
    }

    override suspend fun asset(
        id: String, resourceKey: String?, mimeType: String, width: Int?, height: Int?, open: () -> Source,
    ): okio.Path {
        val (path, size) = files.stageAsset(key, open())
        books.addAsset(this.id, id, resourceKey, mimeType, path.name, size, width, height)
        return path
    }

    override suspend fun progress(fraction: Float?) = onProgress(fraction)

    fun finish() = flushChunks()

    private fun flushChunks() {
        if (chunks.isEmpty()) return
        books.addChunks(id, chunks)
        chunks.clear()
    }
}
