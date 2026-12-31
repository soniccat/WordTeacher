package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.BookFormat
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import okio.Path
import okio.buffer
import okio.source
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile

internal const val FB2_NAMESPACE = "http://www.gribuser.ru/xml/fictionbook/2.0"
internal const val FB2_XLINK = "http://www.w3.org/1999/xlink"
internal const val FB2_XML = "http://www.w3.org/XML/1998/namespace"

internal class AndroidBookFormatDetector : BookFormatDetector {
    override fun detect(path: Path): BookFormat {
        if (!isBookZip(path)) {
            if (path.toFile().inputStream().use(::hasFb2Root)) return BookFormat.FB2
            unsupportedBook("Expected an EPUB or FictionBook 2 file")
        }
        try {
            ZipFile(path.toFile()).use { zip ->
                if (zip.isEpub()) return BookFormat.EPUB
                val entry = zip.fb2Entry()
                if (entry != null && zip.getInputStream(entry).use(::hasFb2Root)) return BookFormat.FB2
            }
        } catch (error: ZipException) {
            throw BookImportException(BookImportException.Reason.CORRUPT, "Invalid book archive", error)
        }
        unsupportedBook("The ZIP does not contain a FictionBook 2 or EPUB publication")
    }
}

internal fun isBookZip(path: Path): Boolean = path.toFile().inputStream().use {
    it.read() == 0x50 && it.read() == 0x4b
}

private fun ZipFile.fb2Entry(): ZipEntry? {
    val entries = entries().asSequence().take(4097).toList()
    if (entries.size > 4096) fb2Limit("Too many files in the FictionBook ZIP")
    val files = entries.filterNot { it.isDirectory }
    val books = files.filter { it.name.endsWith(".fb2", ignoreCase = true) }
    if (books.size > 1) unsupportedBook("The ZIP contains multiple FictionBook files")

    val entry = books.singleOrNull() ?: files.singleOrNull() ?: return null
    if (entries.any { !isBookArchivePath(it.name.trimEnd('/')) }) corruptFb2("Invalid FictionBook ZIP path")
    if (entry.size !in 0..MAX_BOOK_FILE_BYTES) fb2Limit("The expanded FictionBook file exceeds the size limit")
    return entry
}

internal fun readFb2Source(path: Path, job: Job?, consume: (InputStream) -> Unit) {
    if (!isBookZip(path)) {
        path.toFile().inputStream().buffered().use(consume)
        return
    }
    ZipFile(path.toFile()).use { zip ->
        val entry = zip.fb2Entry() ?: corruptFb2("The FictionBook file is missing from the ZIP")
        val checked = object : FilterInputStream(zip.getInputStream(entry)) {
            var size = 0L
            val crc = CRC32()
            private val one = ByteArray(1)

            override fun read(): Int =
                if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff

            override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                job?.ensureActive()
                val count = super.read(bytes, offset, length)
                if (count > 0) {
                    size += count
                    if (size > MAX_BOOK_FILE_BYTES) fb2Limit("The expanded FictionBook file exceeds the size limit")
                    if (size > entry.size) corruptFb2("Incorrect FictionBook ZIP entry size")
                    crc.update(bytes, offset, count)
                }
                return count
            }
        }
        checked.use {
            consume(it.buffered())
            if (it.size != entry.size || it.crc.value != entry.crc) corruptFb2("Damaged FictionBook ZIP entry")
        }
    }
}

private fun hasFb2Root(input: InputStream): Boolean {
    // Limit identification to the document prologue, including when input is an HTML landing page.
    val prefix = input.source().buffer().use {
        it.request(64L * 1024)
        it.readByteArray(minOf(it.buffer.size, 64L * 1024))
    }
    return try {
        fb2Reader(prefix.inputStream()).use { reader ->
            val parser = XmlPullParserFactory.newInstance().newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            parser.setInput(reader)
            var event = parser.nextToken()
            while (event != XmlPullParser.START_TAG && event != XmlPullParser.END_DOCUMENT) {
                event = parser.nextToken()
            }
            event == XmlPullParser.START_TAG && parser.name == "FictionBook" && parser.namespace == FB2_NAMESPACE
        }
    } catch (_: XmlPullParserException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    } catch (_: IOException) {
        false
    }
}

internal fun fb2Reader(input: InputStream): InputStreamReader {
    val stream = PushbackInputStream(input, 1024)
    val prefix = ByteArray(1024)
    var size = 0
    while (size < prefix.size) {
        val count = stream.read(prefix, size, prefix.size - size)
        if (count < 0) break
        size += count
    }
    fun startsWith(vararg signature: Int) = size >= signature.size &&
        signature.indices.all { (prefix[it].toInt() and 0xff) == signature[it] }

    val (charset, bomSize) = when {
        startsWith(0xef, 0xbb, 0xbf) -> "UTF-8" to 3
        startsWith(0xfe, 0xff) -> "UTF-16BE" to 2
        startsWith(0xff, 0xfe) -> "UTF-16LE" to 2
        startsWith(0, 0x3c) -> "UTF-16BE" to 0
        startsWith(0x3c, 0) -> "UTF-16LE" to 0
        else -> {
            val declaration = String(prefix, 0, size, Charsets.ISO_8859_1)
                .takeIf { it.startsWith("<?xml") }?.substringBefore("?>").orEmpty()
            (XML_ENCODING.find(declaration)?.groupValues?.get(1) ?: "UTF-8") to 0
        }
    }
    stream.unread(prefix, bomSize, size - bomSize)
    val decoder = Charset.forName(charset).newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return InputStreamReader(stream, decoder)
}

private val XML_ENCODING = Regex("""\bencoding\s*=\s*["']([A-Za-z0-9._-]+)["']""")

internal fun corruptFb2(message: String, cause: Throwable? = null): Nothing =
    throw BookImportException(BookImportException.Reason.CORRUPT, message, cause)

internal fun fb2Limit(message: String): Nothing =
    throw BookImportException(BookImportException.Reason.LIMIT_EXCEEDED, message)

private fun unsupportedBook(message: String): Nothing =
    throw BookImportException(BookImportException.Reason.UNSUPPORTED_FORMAT, message)
