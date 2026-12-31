package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.BookMetadata
import com.aglushkov.wordteacher.shared.model.BookNavigationKind
import com.aglushkov.wordteacher.shared.model.BookNavigationProvenance
import com.aglushkov.wordteacher.shared.model.BookSection
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Buffer
import okio.Path
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.ext.DefaultHandler2
import java.io.IOException
import javax.xml.parsers.SAXParserFactory

internal const val FB2_RESOURCE = "book.fb2"
private const val MAX_FB2_DEPTH = 64
private const val MAX_FB2_ELEMENTS = 500_000
private const val MAX_FB2_STYLES = 256 * 1024

internal class Fb2BookParser : BookParser {
    override suspend fun parse(path: Path, options: BookParseOptions, sink: BookImportSink): String? {
        val job = currentCoroutineContext()[Job]
        val handler = Fb2Document(options.fallbackTitle, sink, job, Fb2Assets(path))
        try {
            readFb2Source(path, job) { input ->
                // Pass a Reader so Android also honors legacy encodings declared by the book.
                val reader = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().xmlReader
                reader.contentHandler = handler
                reader.errorHandler = handler
                reader.setFeature("http://xml.org/sax/features/external-general-entities", false)
                reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler)
                reader.parse(InputSource(fb2Reader(input)))
            }
            return handler.publish()
        } catch (error: SAXException) {
            corruptFb2("Invalid FictionBook XML", error)
        } catch (error: IOException) {
            corruptFb2("Could not read the FictionBook file", error)
        } finally {
            handler.close()
        }
    }
}

private class Fb2Document(
    private val fallbackTitle: String,
    private val sink: BookImportSink,
    private val job: Job?,
    private val assets: Fb2Assets,
) : DefaultHandler2() {
    private val tags = mutableListOf<String>()
    private val metadata = Fb2Metadata()
    private val sections = mutableListOf<BookSection>()
    private val stylesheets = mutableListOf<String>()
    private var stylesheet: StringBuilder? = null
    private var styleLength = 0
    private var body: Fb2Body? = null
    private var outline = emptyList<BookNavigationTarget>()
    private var elements = 0

    override fun startDTD(name: String?, publicId: String?, systemId: String?) {
        corruptFb2("FictionBook document type declarations are unsupported")
    }

    override fun error(exception: SAXParseException) = throw exception

    override fun startElement(uri: String, name: String, qName: String, attributes: Attributes) {
        job?.ensureActive()
        if (++elements > MAX_FB2_ELEMENTS || tags.size >= MAX_FB2_DEPTH) fb2Limit("FictionBook markup is too complex")
        if (tags.isEmpty() && (uri != FB2_NAMESPACE || name != "FictionBook")) corruptFb2("Invalid FictionBook root")
        tags.add(if (uri == FB2_NAMESPACE) name else "")

        val activeBody = body
        if (activeBody != null) {
            activeBody.start(tags.last(), attributes)
            return
        }
        when (tags.getOrNull(1)) {
            "description" -> metadata.start(tags, attributes)
            "stylesheet" -> if (tags.size == 2 &&
                attributes.getValue("type").orEmpty().lowercase() in setOf("", "text/css")
            ) {
                if (stylesheets.size >= 32) fb2Limit("Too many FictionBook stylesheets")
                stylesheet = StringBuilder()
            }
            "body" -> if (tags.size == 2) {
                val index = sections.size.toLong()
                if (index >= 256) fb2Limit("Too many FictionBook bodies")
                if (index == 0L) sink.begin(metadata.build(fallbackTitle))
                val section = BookSection(index, index, attributes.getValue("name").fb2Label(512),
                    if (index == 0L) FB2_RESOURCE else "body-$index.fb2",
                    attributes.getValue(FB2_XML, "lang").fb2Label(128) ?: metadata.language, index == 0L)
                sink.beginSection(section)
                body = Fb2Body(section, sink, stylesheets).apply { start(name, attributes) }
            }
            "binary" -> if (tags.size == 2) assets.start(attributes)
        }
    }

    override fun characters(chars: CharArray, start: Int, length: Int) {
        job?.ensureActive()
        when (tags.getOrNull(1)) {
            "description" -> metadata.text(chars, start, length)
            "body" -> body?.text(chars, start, length)
            "stylesheet" -> stylesheet?.let {
                styleLength += length
                if (styleLength > MAX_FB2_STYLES) fb2Limit("FictionBook stylesheets exceed the size limit")
                it.append(chars, start, length)
            }
            "binary" -> assets.text(chars, start, length)
        }
    }

    override fun endElement(uri: String, name: String, qName: String) {
        when (tags.getOrNull(1)) {
            "description" -> metadata.end(tags)
            "body" -> body?.let {
                it.end()
                if (tags.size == 2) {
                    if (sections.isEmpty()) {
                        if (!it.hasContent) corruptFb2("The FictionBook has no readable text or images")
                        outline = it.navigation()
                    }
                    sections.add(it.finish())
                    body = null
                }
            }
            "stylesheet" -> if (tags.size == 2) {
                stylesheet?.let { stylesheets.add(it.toString()) }
                stylesheet = null
            }
            "binary" -> if (tags.size == 2) assets.end()
        }
        tags.removeAt(tags.lastIndex)
    }

    suspend fun publish(): String? {
        if (sections.isEmpty()) corruptFb2("The FictionBook has no main body")
        sink.progress(0.75f)
        val styleIds = stylesheets.mapIndexed { index, css ->
            val id = "\u0000fb2-css:$index"
            sink.asset(id, null, "text/css") { Buffer().writeUtf8(css) }
            id
        }
        for (section in sections) sink.updateSection(section.copy(stylesheetAssetIds = styleIds))
        sink.navigation(BookNavigationKind.TOC, outline, BookNavigationProvenance.HEADING)
        return assets.publish(metadata.coverId, sink)
    }

    fun close() = assets.close()
}

private class Fb2Metadata {
    private var capture: StringBuilder? = null
    private var captureDepth = 0
    private var limit = 0
    private val authors = mutableListOf<String>()
    private val names = mutableMapOf<String, String>()
    private var title: String? = null
    var language: String? = null
        private set
    private var identifier: String? = null
    private var publisher: String? = null
    private var description: String? = null
    var coverId: String? = null
        private set

    fun start(tags: List<String>, attributes: Attributes) {
        val tag = tags.last()
        val group = tags.getOrNull(2)
        if (capture != null) {
            if (tag in setOf("p", "empty-line", "subtitle", "v")) capture?.appendBounded(" ", limit)
            return
        }
        when {
            group == "title-info" && tags.size == 4 && tag == "author" -> names.clear()
            group == "title-info" && tags.size == 5 && tags[3] == "author" && tag in AUTHOR_PARTS -> read(tags, 512)
            group == "title-info" && tags.size == 5 && tags[3] == "coverpage" && tag == "image" ->
                coverId = coverId ?: fb2ImageId(attributes.fb2Href())
            group == "title-info" && tags.size == 4 && tag == "annotation" -> read(tags, 8192)
            group == "title-info" && tags.size == 4 && tag in setOf("book-title", "lang") -> read(tags, 1024)
            group == "document-info" && tags.size == 4 && tag == "id" -> read(tags, 1024)
            group == "publish-info" && tags.size == 4 && tag == "publisher" -> read(tags, 1024)
        }
    }

    private fun read(tags: List<String>, max: Int) {
        capture = StringBuilder()
        captureDepth = tags.size
        limit = max
    }

    fun text(chars: CharArray, start: Int, length: Int) {
        capture?.let { it.append(chars, start, minOf(length, limit - it.length)) }
    }

    fun end(tags: List<String>) {
        if (tags.size == captureDepth) {
            val value = capture?.toString().fb2Label(limit)
            when (val tag = tags.last()) {
                "book-title" -> title = title ?: value
                "lang" -> language = language ?: value?.take(128)
                "annotation" -> description = description ?: value
                "id" -> identifier = identifier ?: value
                "publisher" -> publisher = publisher ?: value
                in AUTHOR_PARTS -> if (value != null) names[tag] = value
            }
            capture = null
            captureDepth = 0
        }
        if (tags.size == 4 && tags[2] == "title-info" && tags.last() == "author" && authors.size < 256) {
            val name = AUTHOR_PARTS.take(3).mapNotNull(names::get).joinToString(" ")
                .ifBlank { names["nickname"].orEmpty() }
            if (name.isNotBlank()) authors.add(name.take(512))
        }
    }

    fun build(fallbackTitle: String) = BookMetadata(title ?: fallbackTitle.take(1024),
        authors.toList(), language, publisher, identifier, description)

    private companion object {
        val AUTHOR_PARTS = listOf("first-name", "middle-name", "last-name", "nickname")
    }
}

internal fun Attributes.fb2Href(): String? = getValue(FB2_XLINK, "href") ?: getValue("href")

internal fun fb2ImageId(href: String?): String? =
    fb2Link(href)?.target?.fragmentId?.takeIf { it.isNotEmpty() }?.let(::fb2AssetId)

internal fun fb2Link(href: String?) = href?.takeIf { it.length in 1..2048 }?.let {
    val link = bookLink(FB2_RESOURCE, it)
    if (it.trimStart().startsWith('#')) link else link.copy(target = null)
}

internal fun fb2AssetId(id: String) = "\u0000fb2-image:$id"

internal fun StringBuilder.appendBounded(text: CharSequence, limit: Int) {
    append(text, 0, minOf(text.length, (limit - length).coerceAtLeast(0)))
}

internal fun String?.fb2Label(limit: Int): String? =
    this?.take(limit)?.replace(FB2_SPACE, " ")?.trim()?.takeIf(String::isNotEmpty)

private val FB2_SPACE = Regex("[\\t\\r\\n ]+")
