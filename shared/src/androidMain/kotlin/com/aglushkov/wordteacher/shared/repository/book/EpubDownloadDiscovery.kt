package com.aglushkov.wordteacher.shared.repository.book

import okio.FileSystem
import okio.Path
import okio.buffer
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.net.URI
import java.nio.charset.Charset

internal class EpubDownloadDiscovery(private val fileSystem: FileSystem) : BookDownloadDiscovery {
    override fun find(path: Path, url: String, contentType: String?): List<BookDownloadLink>? {
        val markup = fileSystem.source(path).buffer().use {
            it.readByteArray(minOf(fileSystem.metadata(path).size ?: 0L, 512L * 1024))
        }
        val mime = contentType?.substringBefore(';')?.trim()?.lowercase()
        val signature = markup.copyOfRange(0, minOf(markup.size, 4096)).decodeToString().trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (mime !in setOf("text/html", "application/xhtml+xml") && !HTML_START.containsMatchIn(signature)) return null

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
            val isEpub = element.attr("type").substringBefore(';').trim().equals("application/epub+zip", true) ||
                element.attr("download").endsWith(".epub", true) || uri.path?.endsWith(".epub", true) == true
            if (!isEpub) return@mapNotNull null
            val label = element.text().ifBlank { element.attr("title") }.ifBlank {
                uri.path?.substringAfterLast('/').orEmpty()
            }.take(200).ifBlank { checkNotNull(uri.host) }
            BookDownloadLink(uri.toASCIIString(), label)
        }.distinctBy { it.url }.take(24).toList()
    }

    private companion object {
        val HTML_START = Regex("""^(?:<!doctype\s+html\b|<html\b|<head\b|<body\b)""", RegexOption.IGNORE_CASE)
    }
}
