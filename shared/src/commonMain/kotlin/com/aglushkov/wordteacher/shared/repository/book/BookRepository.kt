package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.general.resource.Resource
import com.aglushkov.wordteacher.shared.general.resource.isLoadedOrError
import com.aglushkov.wordteacher.shared.model.BookAsset
import com.aglushkov.wordteacher.shared.model.BookReadingProgress
import com.aglushkov.wordteacher.shared.model.BookTarget
import com.aglushkov.wordteacher.shared.repository.db.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class BookRepository internal constructor(
    private val database: AppDatabase,
    private val files: BookFileStore,
) {
    private val books = database.books

    val summaries = flow {
        emit(Resource.Loading())
        database.awaitBooks()
        emitAll(books.summaries().map { Resource.Loaded(it) })
    }.catch {
        emit(Resource.Error(it, canTryAgain = true))
    }.flowOn(Dispatchers.IO)

    suspend fun open(bookId: Long) = read { books.open(bookId) }

    suspend fun loadChunks(bookId: Long, sectionId: Long, fromChunk: Long, count: Int) = read {
        require(fromChunk >= 0 && count in 1..32)
        books.chunks(bookId, sectionId, fromChunk, count)
    }

    suspend fun resolve(bookId: Long, target: BookTarget) = read { books.anchor(bookId, target) }

    suspend fun asset(bookId: Long, assetId: String): BookAsset? = read {
        books.asset(bookId, assetId)?.let {
            BookAsset(it.assetId, it.resourceKey, it.mimeType, files.asset(it.bookFileKey, it.fileKey),
                it.byteCount, it.width?.toInt(), it.height?.toInt())
        }
    }

    suspend fun originalFile(bookId: Long) = read { books.originalFileKey(bookId)?.let(files::original) }

    suspend fun saveProgress(bookId: Long, progress: BookReadingProgress) = read {
        books.saveProgress(bookId, progress)
    }

    suspend fun setComplete(bookId: Long, isComplete: Boolean) = read {
        books.setComplete(bookId, isComplete)
    }

    suspend fun delete(bookId: Long) = read {
        files.mutationLock.withLock {
            val key = books.markDeleting(bookId) ?: return@withLock
            files.delete(key)
            books.deleteRows(bookId)
        }
    }

    private suspend fun <T> read(block: suspend () -> T) = withContext(Dispatchers.IO) {
        database.awaitBooks()
        block()
    }
}

internal suspend fun AppDatabase.awaitBooks() {
    val result = state.first { it.isLoadedOrError() }
    result.throwable()?.let { throw it }
}
