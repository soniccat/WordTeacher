package com.aglushkov.wordteacher.shared.repository.book

import com.benasher44.uuid.uuid4
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import okio.BufferedSink
import okio.FileSystem
import okio.HashingSink
import okio.Path
import okio.Source
import okio.buffer

internal const val MAX_BOOK_FILE_BYTES = 256L * 1024 * 1024

internal class BookFileStore(private val fs: FileSystem, root: Path) {
    private val staging = root / "staging"
    private val library = root / "library"
    private val keyPattern = Regex("[0-9a-f-]{36}")
    val mutationLock = Mutex()

    fun createStage(): String = uuid4().toString().also { fs.createDirectories(staging / it) }

    fun stagedSource(key: String) = staging / key / "source"

    fun original(key: String): Path {
        val directory = bookDirectory(key)
        val source = directory / "source"
        return if (fs.exists(source)) source else directory / "source.epub"
    }

    fun asset(bookKey: String, fileKey: String): Path {
        require(keyPattern.matches(fileKey))
        return bookDirectory(bookKey) / fileKey
    }

    private fun bookDirectory(key: String): Path {
        require(keyPattern.matches(key))
        return library / key
    }

    suspend fun stageFile(path: Path, source: Source): String {
        source.use { input ->
            return writeSource(path) { output ->
                var size = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(output.buffer, 64L * 1024)
                    if (count < 0L) break
                    size += count
                    checkFileSize(size)
                    output.emitCompleteSegments()
                }
            }
        }
    }

    suspend fun writeSource(path: Path, write: suspend (BufferedSink) -> Unit): String {
        val hash = HashingSink.sha256(fs.sink(path, mustCreate = true))
        hash.buffer().use { write(it) }
        return hash.hash.hex()
    }

    suspend fun stageAsset(bookKey: String, input: Source): Pair<Path, Long> {
        val path = staging / bookKey / uuid4().toString()
        var size = 0L
        input.use { source ->
            fs.sink(path, mustCreate = true).buffer().use { output ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = source.read(output.buffer, 64L * 1024)
                    if (count < 0L) break
                    size += count
                    checkFileSize(size)
                    output.emitCompleteSegments()
                }
            }
        }
        return path to size
    }

    fun promote(key: String) {
        fs.createDirectories(library)
        fs.atomicMove(staging / key, bookDirectory(key))
    }

    fun delete(key: String) {
        discardStage(key)
        fs.deleteRecursively(bookDirectory(key))
    }

    fun discardStage(key: String) {
        require(keyPattern.matches(key))
        fs.deleteRecursively(staging / key)
    }

    fun removeOrphans(referencedKeys: Set<String>, stagedPageKey: String?) {
        fs.listOrNull(staging).orEmpty().filter { keyPattern.matches(it.name) && it.name != stagedPageKey }
            .forEach { fs.deleteRecursively(it) }
        fs.listOrNull(library).orEmpty().filter { keyPattern.matches(it.name) && it.name !in referencedKeys }
            .forEach { fs.deleteRecursively(it) }
    }
}

internal fun checkFileSize(size: Long) {
    if (size > MAX_BOOK_FILE_BYTES) {
        throw BookImportException(BookImportException.Reason.LIMIT_EXCEEDED, "The book file is too large")
    }
}
