package com.aglushkov.wordteacher.shared.repository.book

import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentDisposition
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import okio.BufferedSink

internal data class BookDownloadResponse(
    val url: String,
    val contentType: String?,
    val displayName: String?,
    val attachmentName: String?,
)

internal class BookUrlLoader(private val client: HttpClient) {
    suspend fun load(url: String, output: BufferedSink, progress: suspend (Float?) -> Unit): BookDownloadResponse {
        val parsed = try {
            Url(url)
        } catch (error: IllegalArgumentException) {
            throw BookImportException(BookImportException.Reason.NETWORK, "Invalid book URL", error)
        }
        if (parsed.protocol !in listOf(URLProtocol.HTTP, URLProtocol.HTTPS) ||
            parsed.host.isBlank() || parsed.user != null || parsed.password != null ||
            !url.startsWith("${parsed.protocol.name}://", ignoreCase = true)
        ) {
            throw BookImportException(BookImportException.Reason.NETWORK, "Expected a public HTTP(S) book URL")
        }

        try {
            return client.prepareGet(parsed).execute { response ->
                if (!response.status.isSuccess()) {
                    throw BookImportException(BookImportException.Reason.NETWORK,
                        "Book download returned HTTP ${response.status.value}")
                }
                val expected = response.contentLength()?.takeIf { it > 0 }
                expected?.let(::checkFileSize)
                val channel = response.bodyAsChannel()
                val bytes = ByteArray(64 * 1024)
                var size = 0L
                while (true) {
                    val count = channel.readAvailable(bytes, 0, bytes.size)
                    if (count == -1) break
                    size += count
                    checkFileSize(size)
                    output.write(bytes, 0, count)
                    progress(expected?.let { (size.toDouble() / it).toFloat().coerceAtMost(1f) })
                }
                if (expected != null && size != expected) {
                    throw BookImportException(BookImportException.Reason.NETWORK, "Incomplete book download")
                }
                val finalUrl = response.call.request.url
                val filename = response.headers[HttpHeaders.ContentDisposition]?.let {
                    runCatching { ContentDisposition.parse(it).parameter(ContentDisposition.Parameters.FileName) }.getOrNull()
                }
                BookDownloadResponse(finalUrl.toString(), response.contentType()?.toString(),
                    finalUrl.segments.lastOrNull(), filename?.takeIf { it.isNotBlank() })
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: BookImportException) {
            throw error
        } catch (error: Exception) {
            throw BookImportException(BookImportException.Reason.NETWORK, "Could not download the book", error)
        }
    }
}
