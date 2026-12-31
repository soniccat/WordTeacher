package com.aglushkov.wordteacher.shared.repository.article

import com.aglushkov.wordteacher.shared.general.article_parser.articleHttpUrl
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.contentLength
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.withTimeoutOrNull
import okio.BufferedSink

internal class ArticleImageDownloader(
    private val client: HttpClient,
    private val resolveRedirect: (base: String, reference: String) -> String?,
    private val checkTarget: (Url) -> Unit,
) {
    suspend fun download(initialUrl: Url, output: BufferedSink, maxBytes: Long) {
        val completed = withTimeoutOrNull(25_000) {
            var url = initialUrl
            repeat(6) {
                checkTarget(url)
                val redirect = client.prepareGet(url) {
                    header(HttpHeaders.Accept, "image/png, image/jpeg, image/gif, image/webp")
                    header(HttpHeaders.AcceptEncoding, "identity")
                }.execute { response ->
                    if (response.status.value in redirectStatusCodes) {
                        val location = response.headers[HttpHeaders.Location]
                        val target = location?.let { resolveRedirect(url.toString(), it) }?.let(::articleHttpUrl)
                        target ?: throw ArticleMediaException("Invalid article image redirect")
                    } else {
                        if (response.status != HttpStatusCode.OK || response.headers[HttpHeaders.ContentRange] != null) {
                            throw ArticleMediaException("Article image returned HTTP ${response.status.value}")
                        }
                        val size = response.contentLength()
                        if (size != null && size !in 1..maxBytes) {
                            throw ArticleMediaException("Article image exceeds the download limit")
                        }
                        val channel = response.bodyAsChannel()
                        val buffer = ByteArray(64 * 1024)
                        var received = 0L
                        while (true) {
                            val count = channel.readAvailable(buffer, 0, buffer.size)
                            if (count < 0) break
                            received += count
                            if (received > maxBytes) throw ArticleMediaException("Article image exceeds the download limit")
                            output.write(buffer, 0, count)
                        }
                        if (received == 0L || (size != null && received != size)) {
                            throw ArticleMediaException("Incomplete article image")
                        }
                        null
                    }
                }
                if (redirect == null) return@withTimeoutOrNull true
                url = redirect
            }
            throw ArticleMediaException("Too many article image redirects")
        }
        if (completed == null) throw ArticleMediaException("Article image download timed out")
    }
}

private val redirectStatusCodes = setOf(301, 302, 303, 307, 308)
