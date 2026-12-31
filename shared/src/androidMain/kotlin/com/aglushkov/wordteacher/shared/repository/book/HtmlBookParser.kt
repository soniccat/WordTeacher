package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.BookLink
import com.aglushkov.wordteacher.shared.model.BookMetadata
import com.aglushkov.wordteacher.shared.model.BookNavigationKind
import com.aglushkov.wordteacher.shared.model.BookNavigationProvenance
import com.aglushkov.wordteacher.shared.model.BookSection
import com.aglushkov.wordteacher.shared.model.BookTarget
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import okio.Buffer
import okio.ByteString.Companion.decodeBase64
import okio.Path
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI

internal class HtmlBookParser : BookParser {
    override suspend fun parse(path: Path, options: BookParseOptions, sink: BookImportSink): String? {
        val source = HtmlBookSource(path, options.charsetName)
        val metadata = HtmlMetadata()
        source.read(metadata) { sink.progress(it * 0.2f) }
        val title = metadata.title.toString().normalizedLabel(1024).ifBlank { options.fallbackTitle }
        val language = metadata.language
        val section = BookSection(0, 0, title, RESOURCE_KEY, language, isLinear = true)
        sink.begin(BookMetadata(title, metadata.authors.toList(), language, description = metadata.description))
        val styleKeys = metadata.styles.mapIndexed { index, css ->
            val key = "\u0000html-css:$index"
            sink.asset(key, null, "text/css") { Buffer().writeUtf8(css) }
            key
        }
        sink.beginSection(section.copy(stylesheetAssetIds = styleKeys))
        val sourceUri = options.sourceUrl?.let(::webUri)
        fun resolveLink(href: String): BookLink = htmlLink(href, sourceUri)
        val contents = HtmlBookContents { href -> resolveLink(href).target?.takeIf { it.fragmentId.isNotEmpty() } }
        val images = HtmlImages()
        val mapper = BookMarkupMapper(section, metadata.styles, emptySet(), sink, currentCoroutineContext()[Job],
            resolveLink = ::resolveLink, embeddedImage = images::record)
        val events = HtmlContent(mapper, contents, metadata)
        source.read(events) {
            images.stage(sink)
            sink.progress(0.2f + it * 0.75f)
        }

        val headings = events.finish()
        val authored = contents.navigation(sink)
        if (authored.isNotEmpty()) {
            sink.navigation(BookNavigationKind.TOC, authored)
        } else {
            sink.navigation(BookNavigationKind.TOC, headingNavigation(headings), BookNavigationProvenance.HEADING)
        }
        return null
    }

    private class HtmlMetadata : HtmlBookEvents {
        val title = StringBuilder()
        val styles = mutableListOf<String>()
        val authors = linkedSetOf<String>()
        var language: String? = null
        var description: String? = null
        val reversedLists = mutableMapOf<Int, Int>()
        private val elements = mutableListOf<String>()
        private val orderedLists = mutableListOf<Int?>()
        private var listIndex = 0
        private var stylesheet: StringBuilder? = null
        private var stylesheetBudget = 256 * 1024

        override fun open(element: Element) {
            val tag = element.normalName()
            if (tag == "html" || tag == "body") {
                if (language == null) language = element.attr("lang").ifBlank { element.attr("xml:lang") }
                    .take(128).takeIf(String::isNotBlank)
            }
            if (tag == "meta" && inMetadata()) {
                val content = element.attr("content").trim()
                when (element.attr("name").lowercase()) {
                    "author", "dc.creator", "dcterms.creator" -> if (content.isNotEmpty() && authors.size < 32) {
                        authors.add(content.take(512))
                    }
                    "description", "dc.description" -> if (description == null) {
                        description = content.take(8192).takeIf(String::isNotEmpty)
                    }
                }
            }
            if (tag == "style" && stylesheetBudget > 0 && styles.size < 32 && "template" !in elements) {
                stylesheet = StringBuilder()
            }
            if (tag == "ol") {
                val index = ++listIndex
                val reversed = element.hasAttr("reversed") && !element.hasAttr("start")
                if (reversed && reversedLists.size >= 25_000) htmlLimit("The HTML book has too many reversed lists")
                orderedLists.add(index.takeIf { reversed })
                if (reversed) reversedLists[index] = 0
            } else if (tag == "li" && elements.lastOrNull() == "ol") {
                orderedLists.last()?.let { reversedLists[it] = reversedLists.getValue(it) + 1 }
            }
            elements.add(tag)
        }

        override fun text(text: String) {
            if (elements.lastOrNull() == "title" && inMetadata() && title.length < 2048) {
                title.append(text, 0, minOf(text.length, 2048 - title.length))
            }
            stylesheet?.let {
                if (text.length <= stylesheetBudget - it.length) it.append(text)
                else stylesheet = null
            }
        }

        private fun inMetadata() = "head" in elements || ("body" !in elements && "svg" !in elements)

        override fun close(element: Element) {
            when (elements.removeAt(elements.lastIndex)) {
                "style" -> {
                    stylesheet?.let {
                        styles.add(it.toString())
                        stylesheetBudget -= it.length
                    }
                    stylesheet = null
                }
                "ol" -> orderedLists.removeAt(orderedLists.lastIndex)
            }
        }
    }

    private class HtmlContent(
        private val mapper: BookMarkupMapper,
        private val contents: HtmlBookContents,
        private val metadata: HtmlMetadata,
    ) : HtmlBookEvents {
        private val shell = Document.createShell("")
        private enum class Scope { BOOK, DOCUMENT, METADATA }
        private val frames = mutableListOf<Scope>()
        private var metadataDepth = 0
        private var listIndex = 0
        private var started = false

        private fun start(body: Element = shell.body()) {
            if (started) return
            started = true
            mapper.start(body)
            mapper.open(body)
        }

        override fun open(element: Element) {
            val tag = element.normalName()
            val reversed = if (tag == "ol") metadata.reversedLists[++listIndex] else null
            val scope = when {
                metadataDepth > 0 || tag == "head" || (!started && tag in METADATA_TAGS) -> Scope.METADATA
                tag in DOCUMENT_TAGS -> Scope.DOCUMENT
                else -> Scope.BOOK
            }
            frames.add(scope)
            when (scope) {
                Scope.METADATA -> metadataDepth++
                Scope.DOCUMENT -> when (tag) {
                    "body" -> start(element)
                    "html" -> shell.body().parent()?.attributes()?.addAll(element.attributes())
                }
                Scope.BOOK -> {
                    start()
                    mapper.open(element, reversed)
                    contents.open(element)
                }
            }
        }

        override fun text(text: String) {
            if (metadataDepth > 0 || (!started && text.isBlank())) return
            start()
            mapper.text(text)
            contents.text(text)
        }

        override fun close(element: Element) {
            when (frames.removeAt(frames.lastIndex)) {
                Scope.BOOK -> {
                    mapper.close()
                    contents.close(element)
                }
                Scope.METADATA -> metadataDepth--
                Scope.DOCUMENT -> Unit
            }
        }

        fun finish() = run {
            start()
            mapper.close()
            mapper.finish()
        }
    }

    private class HtmlImages {
        private data class Image(val id: String, val mime: String, val payload: okio.ByteString)
        private val pending = mutableListOf<Image>()
        private var imageCount = 0
        private var imageBytes = 0L

        fun record(element: Element): String? {
            val src = element.attr("src").ifBlank { element.attr("href") }.ifBlank { element.attr("xlink:href") }
            if (!src.startsWith("data:", ignoreCase = true) || imageCount >= 256) return null
            val comma = src.indexOf(',')
            if (comma !in 6..80 || src.length - comma > 12 * 1024 * 1024) return null
            val header = src.substring(5, comma)
            val mime = header.substringBefore(';').lowercase()
            if (mime !in BOOK_BITMAP_TYPES && mime != "image/svg+xml") return null
            if (!header.substringAfterLast(';').equals("base64", ignoreCase = true)) return null
            val payload = src.substring(comma + 1).decodeBase64()?.takeIf {
                it.size in 1..8 * 1024 * 1024 && imageBytes + it.size <= 64L * 1024 * 1024
            } ?: return null
            imageBytes += payload.size
            val id = "\u0000html-image:${++imageCount}"
            pending.add(Image(id, mime, payload))
            return id
        }

        suspend fun stage(sink: BookImportSink) {
            for ((id, mime, payload) in pending) {
                sink.asset(id, null, mime) { Buffer().write(payload) }
            }
            pending.clear()
        }
    }

    private companion object {
        const val RESOURCE_KEY = "book.html"
        val DOCUMENT_TAGS = setOf("html", "body")
        val METADATA_TAGS = setOf("title", "meta", "style", "link", "base")
        val SPACE = Regex("[ \\t\\n\\r\\u000c]+")
        fun String.normalizedLabel(limit: Int) = replace(SPACE, " ").trim().take(limit)

        fun htmlLink(raw: String, source: URI?): BookLink {
            val parsed = runCatching { URI(raw.trim().replace(" ", "%20")) }.getOrNull() ?: return BookLink(raw)
            if (parsed.scheme == null && parsed.rawAuthority == null && parsed.rawPath.isNullOrEmpty() &&
                parsed.rawQuery == null
            ) return BookLink(raw, BookTarget(RESOURCE_KEY, parsed.fragment.orEmpty()))
            val resolved = source?.resolve(parsed)?.normalize() ?: parsed
            if (source != null && resolved.fragment != null &&
                resolved.toString().substringBefore('#') == source.toString().substringBefore('#')
            ) return BookLink(raw, BookTarget(RESOURCE_KEY, resolved.fragment))
            val url = resolved.toASCIIString().takeIf {
                resolved.scheme.equals("mailto", ignoreCase = true) || webUri(it) != null
            }
            return BookLink(raw, externalUrl = url)
        }

        fun webUri(raw: String): URI? = runCatching { URI(raw) }.getOrNull()?.takeIf {
            it.scheme?.lowercase() in setOf("http", "https") && it.host != null && it.userInfo == null
        }
    }
}
