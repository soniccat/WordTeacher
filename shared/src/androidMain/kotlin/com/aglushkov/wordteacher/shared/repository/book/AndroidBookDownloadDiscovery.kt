package com.aglushkov.wordteacher.shared.repository.book

import okio.FileSystem
import okio.Path
import okio.buffer
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.net.URI
import java.nio.charset.Charset

internal class AndroidBookDownloadDiscovery(private val fileSystem: FileSystem) : BookDownloadDiscovery {
    override fun find(path: Path, url: String, contentType: String?): List<BookDownloadLink> {
        val markup = fileSystem.source(path).buffer().use {
            it.readByteArray(minOf(fileSystem.metadata(path).size ?: 0L, 512L * 1024))
        }
        val charset = contentType?.substringAfter("charset=", "")?.substringBefore(';')?.trim()?.trim('"')
            ?.takeIf { it.isNotBlank() }?.let { runCatching { Charset.forName(it).name() }.getOrNull() }
        val document = Jsoup.parse(markup.inputStream(), charset, url, Parser.htmlParser().setMaxDepth(64))
        return document.select("a[href], link[href][type]").asSequence().mapNotNull { element ->
            val href = element.absUrl("href").takeIf { it.length in 1..8192 } ?: return@mapNotNull null
            val uri = try {
                URI(href)
            } catch (_: IllegalArgumentException) {
                return@mapNotNull null
            } catch (_: java.net.URISyntaxException) {
                return@mapNotNull null
            }
            if (uri.scheme?.lowercase() !in setOf("https", "http") || uri.host == null || uri.userInfo != null) return@mapNotNull null
            val mimeType = bookMime(element.attr("type"))
            val offeredDownload = element.hasAttr("download") || element.normalName() == "link"
            fun supportedName(name: String) = textBookFormat(name, null) != null || (offeredDownload && htmlBookName(name))
            val textName = element.attr("download").takeIf(::supportedName)
                ?: uri.path?.substringAfterLast('/')?.takeIf(::supportedName)
            val textType = mimeType?.takeIf {
                textBookFormat(null, it) != null || (offeredDownload && it in BOOK_HTML_MIME_TYPES)
            }
            if (mimeType !in BOOK_MIME_TYPES && textType == null && textName == null && !isBookName(element.attr("download")) &&
                !isBookName(uri.path.orEmpty())
            ) return@mapNotNull null
            val label = element.text().ifBlank { element.attr("title") }.ifBlank {
                uri.path?.substringAfterLast('/').orEmpty()
            }.take(200).ifBlank { checkNotNull(uri.host) }
            BookDownloadLink(uri.toASCIIString(), label, textName?.take(512), textType)
        }.distinctBy { it.url }.take(24).toList()
    }

    private companion object {
        val BOOK_MIME_TYPES = setOf(
            "application/epub+zip", "application/x-fictionbook+xml", "application/fb2+xml", "application/x-fb2",
            "application/x-fictionbook",
        )
        val BOOK_EXTENSIONS = listOf(".epub", ".fb2", ".fb2.zip")
        fun isBookName(name: String) = BOOK_EXTENSIONS.any { name.endsWith(it, ignoreCase = true) }

    }
}
