package com.aglushkov.wordteacher.shared.repository.book

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.aglushkov.wordteacher.shared.model.BookMetadata
import com.aglushkov.wordteacher.shared.model.BookNavigationKind
import com.aglushkov.wordteacher.shared.model.BookNavigationProvenance
import com.aglushkov.wordteacher.shared.model.BookSection
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Buffer
import okio.Path
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import org.readium.r2.shared.publication.Layout
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.epub.landmarks
import org.readium.r2.shared.publication.epub.pageList
import org.readium.r2.shared.util.FileExtension
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.asset.ContainerAsset
import org.readium.r2.shared.util.format.Format
import org.readium.r2.shared.util.format.FormatSpecification
import org.readium.r2.shared.util.format.Specification
import org.readium.r2.shared.util.http.HttpClient
import org.readium.r2.shared.util.http.HttpError
import org.readium.r2.shared.util.http.HttpRequest
import org.readium.r2.shared.util.http.HttpStreamResponse
import org.readium.r2.shared.util.http.HttpTry
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.streamer.parser.epub.EpubParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipException
import java.util.zip.ZipFile

internal class EpubBookParser : BookParser {
    private val reader = EpubParser(httpClient = object : HttpClient {
        override suspend fun stream(request: HttpRequest): HttpTry<HttpStreamResponse> =
            Try.failure(HttpError.IO(IOException("Remote EPUB resources are disabled")))
    })

    override suspend fun parse(path: Path, fallbackTitle: String, sink: BookImportSink): String? {
        val job = currentCoroutineContext()[Job]
        try {
            return ZipFile(path.toFile()).use { zip ->
                parseArchive(EpubArchive(zip, job), fallbackTitle, sink, job)
            }
        } catch (error: ZipException) {
            corruptEpub("Invalid EPUB archive", error)
        }
    }

    private suspend fun parseArchive(
        archive: EpubArchive, fallbackTitle: String, sink: BookImportSink, job: Job?,
    ): String? {
        if ("META-INF/license.lcpl" in archive || "META-INF/rights.xml" in archive) protectedEpub()
        val asset = ContainerAsset(FORMAT, archive.metadataContainer())
        val builder = reader.parse(asset, warnings = null).getOrNull()
            ?: corruptEpub("Could not read the EPUB package")
        val publication = builder.build()
        try {
            val metadata = publication.metadata
            val publicationLinks = publication.readingOrder + publication.resources
            val byKey = publicationLinks.mapNotNull { link -> link.key()?.let { it to link } }.toMap()
            val packageInfo = archive.packageInfo
            val mergedSpine = packageInfo?.spineKeys.orEmpty().mapNotNull(byKey::get)
            val spine = mergedSpine.ifEmpty { publication.readingOrder }
            val spineKeys = spine.mapNotNull { it.key() }.toSet()
            val linearKeys = publication.readingOrder.mapNotNull { it.key() }.toSet()
            val supplemental = publication.resources.filter {
                it.isHtml() && "contents" !in it.rels && it.key() !in spineKeys && it.key() != packageInfo?.navKey
            }
            if (spine.any { it.properties["layout"] == "fixed" ||
                    (it.properties["layout"] == null && metadata.layout == Layout.FIXED) }
            ) {
                throw BookImportException(BookImportException.Reason.FIXED_LAYOUT, "Fixed-layout EPUB is unsupported")
            }

            val sections = (spine + supplemental).mapNotNull { link ->
                val key = link.key()
                val isLinear = key in linearKeys
                val content = link.localContent(archive)
                if (content == null) {
                    if (isLinear) corruptEpub("An EPUB spine item has no local XHTML or image")
                    return@mapNotNull null
                }
                Triple(link, content, isLinear)
            }
            if (sections.none { it.third }) corruptEpub("The EPUB has no readable spine")
            val title = metadata.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
            sink.begin(BookMetadata(title.take(1024), metadata.authors.take(256).map { it.name.take(512) },
                metadata.languages.firstOrNull(), metadata.publishers.firstOrNull()?.name, metadata.identifier,
                metadata.description?.let { Jsoup.parseBodyFragment(it).text().take(8192) }))

            val resources = linkedMapOf<String, Link>()
            fun collect(link: Link) {
                val key = link.key() ?: return
                if (resources.putIfAbsent(key, link) != null) return
                link.alternates.forEach(::collect)
            }
            publicationLinks.forEach(::collect)
            val assetResources = resources.filter { (key, link) ->
                key in archive && key !in archive.unavailableResources && link.isAsset()
            }
            val coverKey = packageInfo?.coverKey?.takeIf { it in assetResources }
                ?: assetResources.entries.firstOrNull { "cover" in it.value.rels }?.key
            var coverId = coverKey
            for ((index, entry) in assetResources.entries.withIndex()) {
                val (key, link) = entry
                val mime = checkNotNull(link.mediaType).toString()
                val staged = sink.asset(key, key, mime) { archive.source(key) }
                if (key == coverKey && mime.substringBefore(';') in BITMAP_COVER_TYPES) {
                    coverId = makeThumbnail(staged, sink) ?: key
                }
                sink.progress(0.25f * (index + 1) / assetResources.size)
            }

            val headings = mutableListOf<BookHeading>()
            for ((index, item) in sections.withIndex()) {
                job?.ensureActive()
                val (spineLink, content, isLinear) = item
                val key = checkNotNull(content.key())
                val section = BookSection(index.toLong(), index.toLong(), content.title, key,
                    content.languages.firstOrNull() ?: metadata.languages.firstOrNull(), isLinear,
                    mediaOverlayAssetId = spineLink.alternates.firstOrNull { MediaType.SMIL.contains(it.mediaType) }
                        ?.key()?.takeIf { it in assetResources })
                sink.beginSection(section)
                if (content.isHtml()) {
                    val document = parseMarkup(archive, key, MAX_XHTML_BYTES)
                    val styles = collectStyles(document, key, archive, assetResources.keys, sink)
                    val vectors = stageInlineVectors(document, key, sink)
                    val sectionHeadings = BookMarkupMapper(section, styles.css, assetResources.keys, sink, job, vectors)
                        .map(document.body())
                    sink.updateSection(section.copy(
                        label = document.title().takeIf { it.isNotBlank() }?.take(1024)
                            ?: sectionHeadings.firstOrNull()?.label ?: section.label,
                        language = document.selectFirst("html")?.let {
                            it.attr("lang").ifBlank { it.attr("xml:lang") }.takeIf(String::isNotBlank)?.take(128)
                        } ?: section.language,
                        stylesheetAssetIds = styles.keys,
                    ))
                    if (isLinear) headings.addAll(sectionHeadings)
                } else {
                    val imageDocument = Document.createShell("")
                    imageDocument.body().appendElement("img").attr("src", Url.fromDecodedPath(key.substringAfterLast('/'))?.toString().orEmpty())
                    BookMarkupMapper(section, emptyList(), assetResources.keys, sink, job).map(imageDocument.body())
                }
                if (headings.size > 25_000) epubLimit("The EPUB has too many headings")
                sink.progress(0.25f + 0.70f * (index + 1) / sections.size)
            }

            val navKey = packageInfo?.navKey?.takeIf { it in archive }
                ?: publication.resources.firstNotNullOfOrNull { link ->
                    link.key()?.takeIf { "contents" in link.rels && it in archive }
                }
            val ncxKey = packageInfo?.ncxKey?.takeIf { it in archive }
                ?: publication.resources.firstNotNullOfOrNull { link ->
                    link.key()?.takeIf { MediaType.NCX.contains(link.mediaType) && it in archive }
                }
            val nav = navKey?.let { parseMarkup(archive, it, MAX_NAV_BYTES) }
            val ncx = ncxKey?.let { parseMarkup(archive, it, MAX_NAV_BYTES, xml = true) }
            for (kind in BookNavigationKind.entries) {
                val readiumLinks = when (kind) {
                    BookNavigationKind.TOC -> publication.tableOfContents
                    BookNavigationKind.LANDMARK -> publication.landmarks
                    BookNavigationKind.PAGE_LABEL -> publication.pageList
                }
                val entries = (if (nav != null) epubNav(nav, checkNotNull(navKey), kind) else emptyList())
                    .ifEmpty { if (ncx != null) epubNcx(ncx, checkNotNull(ncxKey), kind) else emptyList() }
                    .ifEmpty { readiumNavigation(readiumLinks) }
                sink.navigation(kind, entries)
                if (kind == BookNavigationKind.TOC && !hasUsableNavigation(entries, sink)) {
                    sink.navigation(kind, headingNavigation(headings), BookNavigationProvenance.HEADING)
                }
            }
            return coverId
        } finally {
            publication.close()
        }
    }

    private fun parseMarkup(archive: EpubArchive, key: String, limit: Long, xml: Boolean = false): Document =
        ByteArrayInputStream(archive.bytes(key, limit)).use {
            val parser = (if (xml) Parser.xmlParser() else Parser.htmlParser()).setMaxDepth(MAX_MARKUP_DEPTH)
            Jsoup.parse(it, null, "", parser)
        }

    private suspend fun stageInlineVectors(document: Document, key: String, sink: BookImportSink): Map<Element, String> {
        val vectors = mutableMapOf<Element, String>()
        for ((index, svg) in document.select("svg").take(64).withIndex()) {
            val markup = svg.clone().attr("xmlns", "http://www.w3.org/2000/svg")
                .attr("xmlns:xlink", "http://www.w3.org/1999/xlink").outerHtml()
            if (markup.length > 256 * 1024) continue
            val id = "\u0000svg:$key:$index"
            sink.asset(id, null, "image/svg+xml") { Buffer().writeUtf8(markup) }
            vectors[svg] = id
        }
        return vectors
    }

    private data class Styles(val keys: List<String>, val css: List<String>)

    private suspend fun collectStyles(
        document: Document, key: String, archive: EpubArchive, assetKeys: Set<String>, sink: BookImportSink,
    ): Styles {
        val keys = mutableListOf<String>()
        val css = mutableListOf<String>()
        var budget = 256 * 1024
        for (element in document.select("style, link[rel~=stylesheet]").take(32)) {
            if (element.normalName() == "style") {
                val sheet = element.data()
                if (sheet.length > MAX_NAV_BYTES) epubLimit("An EPUB stylesheet is too large")
                val id = "\u0000css:$key:${keys.size}"
                sink.asset(id, null, "text/css") { Buffer().writeUtf8(sheet) }
                keys.add(id)
                if (sheet.length <= budget) {
                    css.add(sheet)
                    budget -= sheet.length
                }
            } else {
                val href = bookLink(key, element.attr("href")).target?.resourceKey?.takeIf { it in assetKeys } ?: continue
                keys.add(href)
                if (budget > 0) {
                    val sheet = archive.source(href).use { source ->
                        val buffer = Buffer()
                        while (buffer.size <= budget) {
                            if (source.read(buffer, (budget + 1L - buffer.size)) == -1L) break
                        }
                        if (buffer.size <= budget) buffer.readUtf8() else null
                    }
                    if (sheet != null) {
                        css.add(sheet)
                        budget -= sheet.length
                    }
                }
            }
        }
        return Styles(keys, css)
    }

    private suspend fun makeThumbnail(path: Path, sink: BookImportSink): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path.toString(), bounds)
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        if (minOf(bounds.outWidth, bounds.outHeight) < 1 || largest > 65_536) return null
        var sample = 1
        while (largest / sample > 768) sample *= 2
        val bitmap = BitmapFactory.decodeFile(path.toString(), BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        try {
            val scale = minOf(1f, 256f / maxOf(bitmap.width, bitmap.height))
            val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
            val thumbnail = Bitmap.createScaledBitmap(bitmap, width, height, true)
            try {
                val bytes = ByteArrayOutputStream()
                if (!thumbnail.compress(Bitmap.CompressFormat.PNG, 100, bytes)) return null
                sink.asset(THUMBNAIL_ID, null, "image/png", width, height) { Buffer().write(bytes.toByteArray()) }
                return THUMBNAIL_ID
            } finally {
                if (thumbnail != bitmap) thumbnail.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val MAX_NAV_BYTES = 2L * 1024 * 1024
        const val THUMBNAIL_ID = "\u0000cover"
        val BITMAP_COVER_TYPES = setOf("image/png", "image/jpeg", "image/webp", "image/gif", "image/bmp")
        val FORMAT = Format(FormatSpecification(Specification.Zip, Specification.Epub), MediaType.EPUB, FileExtension("epub"))

        fun Link.key() = url().localKey()
        fun Link.isHtml() = MediaType.XHTML.contains(mediaType) || MediaType.HTML.contains(mediaType)
        fun Link.isContent() = isHtml() || mediaType?.type == "image"
        fun Link.isAsset() = mediaType?.let {
            it.type in setOf("image", "font", "audio", "video") ||
                "${it.type}/${it.subtype}" in setOf("text/css", "application/vnd.ms-opentype", "application/font-woff",
                    "application/font-woff2", "application/x-font-ttf", "application/smil+xml")
        } == true
        fun Link.localContent(archive: EpubArchive): Link? {
            val key = key()
            if (isContent() && key != null && key in archive && key !in archive.unavailableResources) return this
            return alternates.firstNotNullOfOrNull { it.localContent(archive) }
        }
    }
}
