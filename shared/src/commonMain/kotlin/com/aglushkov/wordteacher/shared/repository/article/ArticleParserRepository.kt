package com.aglushkov.wordteacher.shared.repository.article

import com.aglushkov.wordteacher.shared.general.article_parser.ArticleParser
import com.aglushkov.wordteacher.shared.general.article_parser.ParsedArticle
import com.aglushkov.wordteacher.shared.general.resource.SimpleResourceRepository
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.charset
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.charsets.Charsets
import io.ktor.utils.io.core.String
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray

class ArticleParserRepository(
    private val httpClient: HttpClient = HttpClient {
        install(HttpTimeout) {
            requestTimeoutMillis = 10_000
            connectTimeoutMillis = 5_000
            socketTimeoutMillis = 5_000
        }
    },
) : SimpleResourceRepository<ParsedArticle, String>() {
    private val parser = ArticleParser()

    override suspend fun loadInternal(arg: String): ParsedArticle {
        val (html, finalUrl) = httpClient.prepareGet(arg).execute { response ->
            check(response.status.isSuccess()) { "Article download returned HTTP ${response.status.value}" }
            require((response.contentLength() ?: 0L) <= MAX_PAGE_BYTES) { "Article HTML is too large" }
            val bytes = response.bodyAsChannel().readRemaining(MAX_PAGE_BYTES + 1).readByteArray()
            require(bytes.size <= MAX_PAGE_BYTES) { "Article HTML is too large" }
            String(bytes, charset = response.charset() ?: Charsets.UTF_8) to response.call.request.url.toString()
        }
        return withContext(Dispatchers.Default) {
            val context = currentCoroutineContext()
            parser.parse(html, finalUrl, context::ensureActive)
        }
    }

    suspend fun requestLargerArticle() {
        val parsedArticle = withContext(Dispatchers.Default) {
            parser.largerArticle()
        }

        stateFlow.value = stateFlow.value.bumpVersion().toLoaded(parsedArticle)
    }

    suspend fun requestSmallerArticle() {
        val parsedArticle = withContext(Dispatchers.Default) {
            parser.smallerArticle()
        }

        stateFlow.value = stateFlow.value.bumpVersion().toLoaded(parsedArticle)
    }
}

private const val MAX_PAGE_BYTES = 16L * 1024 * 1024
