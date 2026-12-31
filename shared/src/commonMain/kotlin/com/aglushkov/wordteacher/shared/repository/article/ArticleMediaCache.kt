package com.aglushkov.wordteacher.shared.repository.article

import com.aglushkov.wordteacher.shared.general.article_parser.articleHttpUrl
import com.benasher44.uuid.uuid4
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.time.Duration.Companion.seconds

fun interface ArticleMediaLoader<out T> {
    suspend fun load(url: String, retry: Boolean): T
}

class ArticleMediaException internal constructor(
    message: String,
    val networkUnavailable: Boolean = false,
    cause: Throwable? = null,
) : Exception(message, cause)

internal class ArticleMediaCache<T : Any>(
    private val fileSystem: FileSystem,
    private val directory: Path,
    private val downloader: ArticleImageDownloader,
    private val decode: (Path, ArticleImageFormat) -> T?,
    private val isNetworkUnavailable: (Throwable) -> Boolean = { false },
    private val maxDiskBytes: Long = 64L * 1024 * 1024,
    private val maxDownloadBytes: Long = 12L * 1024 * 1024,
    private val clock: TimeSource = TimeSource.Monotonic,
) : ArticleMediaLoader<T> {
    private class Request<T>(val result: Deferred<T>, var consumers: Int = 0)
    private data class Failure(val error: ArticleMediaException, val time: TimeMark)

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val requests = mutableMapOf<String, Request<T>>()
    private val failures = linkedMapOf<String, Failure>()
    private val requestsLock = Mutex()
    private val diskLock = Mutex()
    private val transferSlots = Semaphore(3)
    private var entries: LinkedHashMap<String, Long>? = null

    override suspend fun load(url: String, retry: Boolean): T {
        val target = articleHttpUrl(url.trim())?.let {
            URLBuilder(it).apply {
                host = host.lowercase()
                fragment = ""
            }.build()
        } ?: throw ArticleMediaException("Invalid article image URL")
        val key = target.toString().encodeUtf8().sha256().hex()
        val request = requestsLock.withLock {
            requests.getOrPut(key) {
                Request(scope.async(start = CoroutineStart.LAZY) { loadImage(key, target, retry) })
            }.also { it.consumers++ }
        }
        try {
            return request.result.await()
        } finally {
            withContext(NonCancellable) {
                requestsLock.withLock {
                    if (--request.consumers == 0) {
                        requests.remove(key)
                        request.result.cancel()
                    }
                }
            }
        }
    }

    private suspend fun loadImage(key: String, url: Url, retry: Boolean): T {
        val path = imagePath(key)
        diskLock.withLock {
            val index = diskIndex()
            val bytes = index[key]
            if (bytes != null) {
                val image = if (fileSystem.exists(path)) decodeImage(path, bytes) else null
                if (image != null) {
                    index.remove(key)
                    index[key] = bytes
                    writeIndex(index)
                    return image
                }
                fileSystem.delete(path)
                index.remove(key)
                writeIndex(index)
            }
        }

        requestsLock.withLock {
            val failure = failures[key]
            if (!retry && failure != null && failure.time.elapsedNow() < 5.seconds) throw failure.error
        }

        return transferSlots.withPermit {
            val temp = directory / "${uuid4()}.part"
            try {
                fileSystem.write(temp, mustCreate = true) { downloader.download(url, this, maxDownloadBytes) }
                val bytes = fileSystem.metadata(temp).size ?: throw ArticleMediaException("Empty article image")
                val image = decodeImage(temp, bytes) ?: throw ArticleMediaException("Invalid or unsupported article image")
                currentCoroutineContext().ensureActive()
                diskLock.withLock {
                    if (bytes <= maxDiskBytes) {
                        val index = diskIndex()
                        fileSystem.atomicMove(temp, path)
                        index[key] = bytes
                        evict(index)
                        writeIndex(index)
                    }
                }
                requestsLock.withLock { failures.remove(key) }
                image
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val failure = if (error is ArticleMediaException) error else {
                    ArticleMediaException("Could not load article image", isNetworkUnavailable(error), error)
                }
                requestsLock.withLock {
                    failures.remove(key)
                    failures[key] = Failure(failure, clock.markNow())
                    if (failures.size > MAX_ENTRIES) failures.remove(failures.keys.first())
                }
                throw failure
            } finally {
                removeTempFile(temp)
            }
        }
    }

    private fun decodeImage(path: Path, bytes: Long): T? {
        if (bytes !in 1..maxDownloadBytes) return null
        return try {
            fileSystem.completeImageFormat(path, bytes)?.let { decode(path, it) }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }

    private fun diskIndex(): LinkedHashMap<String, Long> {
        entries?.takeIf { fileSystem.exists(directory) }?.let { return it }
        fileSystem.createDirectories(directory)
        val indexPath = directory / INDEX_NAME
        val paths = fileSystem.list(directory)
        for (path in paths) if (path.name.endsWith(".part")) fileSystem.delete(path)
        val images = paths.mapNotNull { path ->
            val key = path.name.removeSuffix(IMAGE_SUFFIX)
            if (path.name.endsWith(IMAGE_SUFFIX) && cacheKey.matches(key)) {
                fileSystem.metadata(path).size?.let { key to it }
            } else {
                null
            }
        }.toMap()
        val index = LinkedHashMap(images)
        if (fileSystem.exists(indexPath) && (fileSystem.metadata(indexPath).size ?: 0L) <= MAX_ENTRIES * 65L) {
            fileSystem.read(indexPath) { readUtf8() }.lineSequence().forEach { key ->
                index.remove(key)?.let { index[key] = it }
            }
        }
        evict(index)
        entries = index
        return index
    }

    private fun evict(index: LinkedHashMap<String, Long>) {
        var bytes = index.values.sum()
        while (bytes > maxDiskBytes || index.size > MAX_ENTRIES) {
            val oldest = index.entries.first()
            fileSystem.delete(imagePath(oldest.key))
            bytes -= oldest.value
            index.remove(oldest.key)
        }
    }

    private fun writeIndex(index: LinkedHashMap<String, Long>) {
        // The image files remain usable if the optional on-disk recency data cannot be written.
        try {
            val temp = directory / "$INDEX_NAME.part"
            fileSystem.write(temp) { index.keys.forEach { writeUtf8(it).writeByte('\n'.code) } }
            fileSystem.atomicMove(temp, directory / INDEX_NAME)
        } catch (error: okio.IOException) {
            removeTempFile(directory / "$INDEX_NAME.part")
        }
    }

    private fun removeTempFile(path: Path) {
        try {
            fileSystem.delete(path)
        } catch (_: okio.IOException) {
            // Startup removes any temporary files left behind by a filesystem failure.
        }
    }

    private fun imagePath(key: String) = directory / "$key$IMAGE_SUFFIX"

    private companion object {
        const val INDEX_NAME = "recency"
        const val IMAGE_SUFFIX = ".image"
        const val MAX_ENTRIES = 256
        val cacheKey = Regex("[0-9a-f]{64}")
    }
}
