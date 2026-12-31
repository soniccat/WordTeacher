package com.aglushkov.wordteacher.shared.repository.article

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.takeFrom
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okio.ByteString.Companion.decodeBase64
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.TestTimeSource
import kotlin.time.Duration.Companion.seconds

class ArticleMediaCacheTest {
    @Test
    fun articleImportOnlyFetchesThePageAndUsesTheFinalUrl() = runTest {
        val requested = mutableListOf<String>()
        val engine = FakeEngine { request ->
            requested += request.url.toString()
            if (request.url.encodedPath == "/article") {
                response(status = HttpStatusCode.Found, headers = Headers.build {
                    append(HttpHeaders.Location, "https://example.com/final/page")
                })
            } else {
                response("""<article>Text <img src="preview.png?q=1"></article>""".encodeToByteArray())
            }
        }
        HttpClient(engine).use { client ->
            val repository = ArticleParserRepository(client)
            val parsed = repository.load("https://example.com/article").last().data()
            assertEquals("Text", parsed?.draft?.text)
            assertEquals("https://example.com/final/preview.png?q=1", parsed?.draft?.anchors?.single()?.image?.url)
            assertEquals(listOf("https://example.com/article", "https://example.com/final/page"), requested)
        }
    }

    @Test
    fun deduplicatesRequestsAndWorksOfflineFromTheSameDisk() = runTest {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var count = 0
        val engine = FakeEngine {
            count++
            started.complete(Unit)
            finish.await()
            response(png)
        }
        val disk = FakeFileSystem()
        HttpClient(engine) { followRedirects = false }.use { client ->
            val cache = cache(disk, client)
            val first = async { cache.load("$url?size=1#fragment", false) }
            started.await()
            val second = async(start = CoroutineStart.UNDISPATCHED) { cache.load("$url?size=1", false) }
            finish.complete(Unit)
            assertEquals(first.await(), second.await())
            assertEquals(1, count)
        }
        HttpClient(FakeEngine { error("Disk hits must work offline") }).use { offline ->
            assertEquals(ArticleImageFormat.PNG, cache(disk, offline).load("$url?size=1", false))
        }
    }

    @Test
    fun preservesQueryStringsAndEvictsLeastRecentlyUsedImages() = runTest {
        val requests = mutableListOf<String>()
        val engine = FakeEngine {
            requests += it.url.toString()
            response(png)
        }
        val disk = FakeFileSystem()
        HttpClient(engine) { followRedirects = false }.use { client ->
            val cache = cache(disk, client, maxDisk = 2L * png.size)
            for (query in listOf("a", "b", "a", "c", "a")) cache.load("$url?$query", false)
            val reopened = cache(disk, client, maxDisk = 2L * png.size)
            reopened.load("$url?b", false)
            assertEquals(listOf("a", "b", "c", "b").map { "$url?$it" }, requests)
        }
    }

    @Test
    fun retriesOnDemandOrAfterCooldownAndDoesNotSaveInvalidResponses() = runTest {
        val clock = TestTimeSource()
        val disk = FakeFileSystem()
        var count = 0
        val engine = FakeEngine {
            when (++count) {
                1 -> response(png, headers = Headers.build { append(HttpHeaders.ContentLength, (png.size + 10).toString()) })
                2 -> response(png.copyOf(png.size - 12))
                3 -> response(png, status = HttpStatusCode.PartialContent)
                else -> response(png)
            }
        }
        HttpClient(engine) { followRedirects = false }.use { client ->
            val cache = cache(disk, client, clock = clock)
            assertFailsWith<ArticleMediaException> { cache.load(url, false) }
            assertFailsWith<ArticleMediaException> { cache.load(url, false) }
            assertEquals(1, count)
            assertFailsWith<ArticleMediaException> { cache.load(url, true) }
            assertTrue(disk.list(directory).isEmpty())
            clock += 6.seconds
            assertFailsWith<ArticleMediaException> { cache.load(url, false) }
            assertTrue(disk.list(directory).isEmpty())
            assertEquals(ArticleImageFormat.PNG, cache.load(url, true))
            assertEquals(4, count)
        }
    }

    @Test
    fun validatesEachRedirectBeforeFetching() = runTest {
        val requests = mutableListOf<String>()
        val checked = mutableListOf<String>()
        val engine = FakeEngine {
            requests += it.url.toString()
            when (it.url.encodedPath) {
                "/photo" -> response(status = HttpStatusCode.Found, headers = Headers.build {
                    append(HttpHeaders.Location, "/new.png")
                })
                "/blocked" -> response(status = HttpStatusCode.Found, headers = Headers.build {
                    append(HttpHeaders.Location, "http://127.0.0.1/private")
                })
                else -> response(png)
            }
        }
        HttpClient(engine) { followRedirects = false }.use { client ->
            val cache = cache(FakeFileSystem(), client, checkHost = {
                checked += it
                if (it == "127.0.0.1") throw ArticleMediaException("Local host")
            })
            assertEquals(ArticleImageFormat.PNG, cache.load(url, false))
            assertFailsWith<ArticleMediaException> { cache.load("https://example.com/blocked", false) }
            assertEquals(listOf(url, "https://example.com/new.png", "https://example.com/blocked"), requests)
            assertEquals(listOf("example.com", "example.com", "example.com", "127.0.0.1"), checked)
        }
    }

    @Test
    fun cancelsTheTransferWhenTheLastReaderLeaves() = runTest {
        val disk = FakeFileSystem()
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        var count = 0
        val engine = FakeEngine {
            if (++count == 1) {
                started.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            }
            response(png)
        }
        HttpClient(engine) { followRedirects = false }.use { client ->
            val cache = cache(disk, client)
            val first = async { cache.load(url, false) }
            started.await()
            val second = async(start = CoroutineStart.UNDISPATCHED) { cache.load(url, false) }
            first.cancelAndJoin()
            assertTrue(!cancelled.isCompleted)
            second.cancelAndJoin()
            cancelled.await()
            withContext(Dispatchers.IO) {
                withTimeout(3_000) {
                    while (disk.list(directory).any { it.name.endsWith(".part") }) delay(10)
                }
            }
            assertEquals(ArticleImageFormat.PNG, cache.load(url, false))
            assertEquals(2, count)
        }
    }

    private fun cache(
        disk: FakeFileSystem,
        client: HttpClient,
        maxDisk: Long = 1024,
        clock: TestTimeSource = TestTimeSource(),
        checkHost: (String) -> Unit = {},
    ) = ArticleMediaCache(
        disk,
        directory,
        ArticleImageDownloader(client, { base, relative ->
            URLBuilder().takeFrom(base).takeFrom(relative).buildString()
        }, { checkHost(it.host) }),
        { _, format -> format },
        maxDiskBytes = maxDisk,
        clock = clock,
    )

    private class FakeEngine(
        private val handler: suspend (HttpRequestData) -> HttpResponseData,
    ) : HttpClientEngineBase("article-test") {
        override val config = HttpClientEngineConfig()
        @OptIn(InternalAPI::class)
        override suspend fun execute(data: HttpRequestData) = handler(data)
    }

    private companion object {
        const val url = "https://example.com/photo"
        val directory = "/article-images".toPath()
        val png = checkNotNull(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aWHQAAAAASUVORK5CYII=".decodeBase64()
        ).toByteArray()

        @OptIn(InternalAPI::class)
        suspend fun response(
            bytes: ByteArray = byteArrayOf(),
            status: HttpStatusCode = HttpStatusCode.OK,
            headers: Headers = Headers.Empty,
        ) = HttpResponseData(
            status, GMTDate(), headers, HttpProtocolVersion.HTTP_1_1, ByteReadChannel(bytes), callContext(),
        )
    }
}
