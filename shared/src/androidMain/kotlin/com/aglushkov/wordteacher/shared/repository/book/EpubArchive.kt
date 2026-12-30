package com.aglushkov.wordteacher.shared.repository.book

import android.net.Uri
import com.aglushkov.wordteacher.shared.model.BookFormat
import com.aglushkov.wordteacher.shared.model.BookLink
import com.aglushkov.wordteacher.shared.model.BookTarget
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import okio.FileSystem
import okio.Path
import okio.Source
import okio.buffer
import okio.source
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.data.Container
import org.readium.r2.shared.util.data.ReadError
import org.readium.r2.shared.util.resource.Resource
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile

private const val EPUB_MIME = "application/epub+zip"
private const val MAX_ENTRIES = 4096
private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
private const val MAX_ARCHIVE_BYTES = 512L * 1024 * 1024
private const val MAX_BYTES_READ = 1024L * 1024 * 1024
private const val MAX_XML_BYTES = 2L * 1024 * 1024
internal const val MAX_XHTML_BYTES = 8L * 1024 * 1024
internal const val MAX_MARKUP_DEPTH = 96

internal class EpubFormatDetector : BookFormatDetector {
    override fun detect(path: Path): BookFormat {
        if (!FileSystem.SYSTEM.source(path).buffer().use {
                it.request(2) && it.readByte() == 0x50.toByte() && it.readByte() == 0x4b.toByte()
            }
        ) {
            throw BookImportException(BookImportException.Reason.UNSUPPORTED_FORMAT, "Expected an EPUB archive")
        }
        try {
            ZipFile(path.toFile()).use { zip ->
                val mimetype = zip.getEntry("mimetype")
                val declaredEpub = mimetype?.size == EPUB_MIME.length.toLong() &&
                    zip.getInputStream(mimetype).use { it.source().buffer().readUtf8(EPUB_MIME.length.toLong()) } == EPUB_MIME
                if (declaredEpub || zip.getEntry("META-INF/container.xml") != null) return BookFormat.EPUB
            }
        } catch (error: ZipException) {
            throw BookImportException(BookImportException.Reason.CORRUPT, "Invalid EPUB archive", error)
        }
        throw BookImportException(BookImportException.Reason.UNSUPPORTED_FORMAT, "The ZIP is not an EPUB publication")
    }
}

internal class EpubArchive(private val zip: ZipFile, private val job: Job?) {
    private val files = mutableMapOf<String, ZipEntry>()
    private var bytesRead = 0L
    var packageInfo: EpubPackageInfo? = null
        private set

    init {
        var entryCount = 0
        var total = 0L
        for (entry in zip.entries()) {
            job?.ensureActive()
            if (++entryCount > MAX_ENTRIES) epubLimit("Too many EPUB resources")
            val name = entry.name.trimEnd('/')
            if (!validKey(name)) corruptEpub("Invalid EPUB archive path")
            if (entry.isDirectory) continue
            if (entry.size !in 0..MAX_ENTRY_BYTES) epubLimit("An EPUB resource exceeds the size limit")
            total += entry.size
            if (total > MAX_ARCHIVE_BYTES) epubLimit("The expanded EPUB exceeds the size limit")
            if (files.put(name, entry) != null) corruptEpub("Duplicate EPUB resource path")
        }
    }

    operator fun contains(key: String) = key in files

    fun source(key: String, limit: Long = MAX_ENTRY_BYTES): Source {
        val entry = files[key] ?: corruptEpub("A required EPUB resource is missing")
        if (entry.size > limit) epubLimit("An EPUB resource exceeds the size limit")
        val checked = object : FilterInputStream(zip.getInputStream(entry)) {
            private var size = 0L
            private val crc = CRC32()

            override fun read(): Int {
                val one = ByteArray(1)
                return if (read(one, 0, 1) == -1) -1 else one[0].toInt() and 0xff
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                job?.ensureActive()
                val count = super.read(buffer, offset, length)
                if (count < 0) {
                    if (size != entry.size || crc.value != entry.crc) corruptEpub("Damaged EPUB resource")
                } else {
                    size += count
                    bytesRead += count
                    if (size > limit || bytesRead > MAX_BYTES_READ) epubLimit("Too much expanded EPUB data")
                    if (size > entry.size) corruptEpub("Invalid EPUB resource size")
                    crc.update(buffer, offset, count)
                }
                return count
            }
        }
        return checked.source()
    }

    fun bytes(key: String, limit: Long) = source(key, limit).buffer().use { it.readByteArray() }

    // Readium requests only package and navigation XML through this container during parsing.
    fun metadataContainer(): Container<Resource> = object : Container<Resource> {
        override val entries = files.keys.mapNotNull(Url::fromDecodedPath).toSet()
        override fun close() = Unit

        override fun get(url: Url): Resource? {
            val key = url.localKey()?.takeIf { it in files } ?: return null
            return object : Resource {
                override val sourceUrl: AbsoluteUrl? = null
                override suspend fun properties(): Try<Resource.Properties, ReadError> = Try.success(Resource.Properties())
                override suspend fun length(): Try<Long, ReadError> = Try.success(files.getValue(key).size)
                override suspend fun read(range: LongRange?): Try<ByteArray, ReadError> {
                    check(range == null)
                    val content = bytes(key, MAX_XML_BYTES)
                    val info = validateXml(content, key)
                    if (info != null) packageInfo = info
                    return Try.success(content)
                }

                override fun close() = Unit
            }
        }
    }

    private fun validateXml(content: ByteArray, key: String): EpubPackageInfo? {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        val items = mutableMapOf<String, PackageItem>()
        val spine = mutableListOf<String>()
        val encryptedKeys = mutableSetOf<String>()
        var packageDocument = false
        var inManifest = false
        var inSpine = false
        var tocId: String? = null
        var hasExternalEncryption = false
        var nodeCount = 0
        fun attribute(name: String) = parser.getAttributeValue(null, name)
        try {
            parser.setInput(ByteArrayInputStream(content), null)
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                job?.ensureActive()
                when (parser.eventType) {
                    XmlPullParser.DOCDECL -> {
                        if (parser.text.orEmpty().contains('[')) corruptEpub("Unsupported EPUB XML entity declarations")
                    }
                    XmlPullParser.START_TAG -> {
                        if (parser.depth > MAX_MARKUP_DEPTH || ++nodeCount > 25_000 || parser.attributeCount > 128) {
                            epubLimit("EPUB package or navigation markup is too complex")
                        }
                        if (parser.depth == 1) packageDocument = parser.name == "package"
                        if (packageDocument) {
                            when (parser.depth) {
                                2 -> {
                                    inManifest = parser.name == "manifest"
                                    inSpine = parser.name == "spine"
                                    if (inSpine) tocId = attribute("toc")
                                }
                                3 -> {
                                    if (inManifest && parser.name == "item") {
                                        val id = attribute("id")
                                        val href = attribute("href")?.let { bookLink(key, it).target?.resourceKey }
                                        if (id != null && items.put(id, PackageItem(
                                                href, attribute("fallback"), attribute("media-overlay"), attribute("media-type"),
                                                attribute("properties").orEmpty().split(Regex("\\s+")).toSet(),
                                            )) != null
                                        ) corruptEpub("Duplicate EPUB manifest item")
                                    }
                                    if (inSpine && parser.name == "itemref") {
                                        attribute("idref")?.let(spine::add)
                                    }
                                }
                            }
                        }
                        if (key == "META-INF/encryption.xml") {
                            if (parser.name == "EncryptionMethod" && attribute("Algorithm") !in FONT_OBFUSCATION) {
                                hasExternalEncryption = true
                            }
                            if (parser.name == "CipherReference") {
                                attribute("URI")?.let { bookLink("", it).target?.resourceKey?.let(encryptedKeys::add) }
                            }
                        }
                    }
                }
                parser.nextToken()
            }
        } catch (error: XmlPullParserException) {
            // Let Readium handle malformed optional navigation. Package errors remain fatal.
            if (packageDocument || key == "META-INF/container.xml" || key == "META-INF/encryption.xml") {
                corruptEpub("Invalid EPUB XML", error)
            }
        }
        if (hasExternalEncryption) protectedEpub()
        if (encryptedKeys.isNotEmpty()) unavailableResources.addAll(encryptedKeys)
        if (!packageDocument) return null

        // Verify the manifest reference graph before handing it to the package parser.
        val chains = mutableMapOf<String, Pair<Int, Int>>()
        val visiting = mutableSetOf<String>()
        fun validate(id: String): Pair<Int, Int> {
            chains[id]?.let { return it }
            if (!visiting.add(id) || visiting.size > 24) corruptEpub("Invalid EPUB manifest reference chain")
            val item = items[id]
            val fallback = item?.fallback?.let(::validate)
            val overlay = item?.overlay?.let(::validate)
            val depth = 1 + maxOf(fallback?.first ?: 0, overlay?.first ?: 0)
            val size = 1 + (fallback?.second ?: 0) + (overlay?.second ?: 0)
            if (depth > 24 || size > 4096) epubLimit("EPUB manifest reference chain is too large")
            visiting.remove(id)
            return (depth to size).also { chains[id] = it }
        }
        if (items.keys.sumOf { validate(it).second } > 24_000) epubLimit("Too many EPUB manifest references")

        return EpubPackageInfo(
            spine.mapNotNull { items[it]?.key },
            items.values.firstOrNull { "nav" in it.properties }?.key,
            (items[tocId] ?: items.values.firstOrNull { it.mimeType == "application/x-dtbncx+xml" })?.key,
            items.values.firstOrNull { "cover-image" in it.properties }?.key,
        )
    }

    val unavailableResources = mutableSetOf<String>()

    private data class PackageItem(
        val key: String?,
        val fallback: String?,
        val overlay: String?,
        val mimeType: String?,
        val properties: Set<String>,
    )
}

internal data class EpubPackageInfo(
    val spineKeys: List<String>,
    val navKey: String?,
    val ncxKey: String?,
    val coverKey: String?,
)

private val FONT_OBFUSCATION = setOf("http://www.idpf.org/2008/embedding", "http://ns.adobe.com/pdf/enc#RC")

internal fun bookLink(base: String, rawHref: String): BookLink {
    val href = rawHref.trim()
    val url = Url(href) ?: Url(Uri.encode(href, ":/?#@!$&'()*+,;=%"))
    if (url == null || href.startsWith("//")) return BookLink(rawHref)
    if (url is AbsoluteUrl) {
        val external = href.takeIf {
            href.substringBefore(':').lowercase() in setOf("https", "http", "mailto")
        }
        return BookLink(rawHref, externalUrl = external)
    }
    val suffix = url.path
    if (suffix == null) {
        return BookLink(rawHref, base.takeIf { it.isNotEmpty() }?.let { BookTarget(it, url.fragment.orEmpty()) })
    }
    val key = normalizeKey(base.substringBeforeLast('/', ""), suffix) ?: return BookLink(rawHref)
    return BookLink(rawHref, BookTarget(key, url.fragment.orEmpty()))
}

internal fun Url.localKey(): String? =
    path?.takeUnless { this is AbsoluteUrl }?.let { normalizeKey("", it) }

private fun normalizeKey(directory: String, path: String): String? {
    if (path.startsWith('/') || path.contains('\\')) return null
    val parts = if (directory.isEmpty()) mutableListOf() else directory.split('/').toMutableList()
    for (segment in path.split('/')) {
        when (segment) {
            "", "." -> Unit
            ".." -> if (parts.isEmpty()) return null else parts.removeAt(parts.lastIndex)
            else -> parts.add(segment)
        }
    }
    return parts.joinToString("/").takeIf(::validKey)
}

private fun validKey(path: String): Boolean =
    path.length in 1..1024 && path.none { it == '\\' || it == ':' || it.isISOControl() } &&
        path.split('/').none { it.isEmpty() || it == "." || it == ".." }

internal fun epubLimit(message: String): Nothing =
    throw BookImportException(BookImportException.Reason.LIMIT_EXCEEDED, message)

internal fun corruptEpub(message: String, cause: Throwable? = null): Nothing =
    throw BookImportException(BookImportException.Reason.CORRUPT, message, cause)

internal fun protectedEpub(): Nothing =
    throw BookImportException(BookImportException.Reason.PROTECTED, "This EPUB is protected")
