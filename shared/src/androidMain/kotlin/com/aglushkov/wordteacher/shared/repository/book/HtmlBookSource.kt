package com.aglushkov.wordteacher.shared.repository.book

import com.mohamedrejeb.ksoup.html.parser.KsoupHtmlHandler
import com.mohamedrejeb.ksoup.html.parser.KsoupHtmlOptions
import com.mohamedrejeb.ksoup.html.parser.KsoupHtmlParser
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Path
import org.jsoup.Jsoup
import org.jsoup.nodes.DataNode
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

internal interface HtmlBookEvents {
    fun open(element: Element)
    fun text(text: String)
    fun close(element: Element)
}

internal class HtmlBookSource(private val path: Path, charsetName: String?) {
    private val prefix = decodeHtml { htmlPrefix(path) }
    private val prefixedXhtml = PREFIXED_XHTML.containsMatchIn(prefix)
    private val xhtml = prefixedXhtml || XHTML_NAMESPACE.containsMatchIn(prefix)
    private val encoding = charsetName ?: XML_ENCODING.find(prefix)?.groupValues?.get(1)
        ?: htmlEncoding(prefix)
    private val size = path.toFile().length()
    private val document = if (size <= HTML_TREE_BYTES && !prefixedXhtml) decodeHtml {
        textBookReader(path, encoding).use {
            val parser = if (xhtml) Parser.xmlParser() else Parser.htmlParser()
            parser.setMaxDepth(MAX_MARKUP_DEPTH).parseInput(it, "")
        }
    } else null

    suspend fun read(events: HtmlBookEvents, checkpoint: suspend (Float) -> Unit = {}) {
        val context = currentCoroutineContext()
        if (document != null) {
            fun visit(node: Node) {
                context.ensureActive()
                when (node) {
                    is Element -> {
                        events.open(node)
                        node.childNodes().forEach(::visit)
                        events.close(node)
                    }
                    is TextNode -> events.text(node.wholeText)
                    is DataNode -> events.text(node.wholeData)
                }
            }
            document.childNodes().forEach(::visit)
            checkpoint(1f)
            return
        }

        val root = Document("")
        val stack = mutableListOf<Element>()
        var buffered = 0
        val handler = object : KsoupHtmlHandler {
            override fun onOpenTagName(name: String) {
                if (stack.size >= MAX_MARKUP_DEPTH) htmlLimit("HTML markup is nested too deeply")
            }

            override fun onOpenTag(name: String, attributes: Map<String, String>, isImplied: Boolean) {
                buffered = 0
                val element = Element(name.substringAfter(':'))
                for ((key, value) in attributes) {
                    if (value.length <= 2048 || (key in IMAGE_ATTRIBUTES && value.startsWith("data:", ignoreCase = true))) {
                        element.attr(key, value)
                    }
                }
                (stack.lastOrNull() ?: root).appendChild(element)
                stack.add(element)
                events.open(element)
            }

            override fun onText(text: String) {
                buffered = 0
                events.text(text)
            }

            override fun onCloseTag(name: String, isImplied: Boolean) {
                buffered = 0
                val element = stack.removeAt(stack.lastIndex)
                events.close(element)
                element.remove()
            }

            override fun onComment(comment: String) { buffered = 0 }
            override fun onProcessingInstruction(name: String, data: String) { buffered = 0 }
            override fun onError(error: Exception) { throw error }
        }
        val parser = KsoupHtmlParser(handler, KsoupHtmlOptions(xmlMode = xhtml,
            lowerCaseTags = true, lowerCaseAttributeNames = true, recognizeCDATA = true, recognizeSelfClosing = true))
        decodeHtml {
            textBookReader(path, encoding).use { reader ->
                val chars = CharArray(64 * 1024)
                var read = 0L
                var carry = 0
                while (true) {
                    context.ensureActive()
                    val count = reader.read(chars, carry, chars.size - carry)
                    if (count < 0) break
                    val length = carry + count
                    carry = if (length > 0 && chars[length - 1].isHighSurrogate()) 1 else 0
                    val chunk = String(chars, 0, length - carry)
                    if (carry != 0) chars[0] = chars[length - 1]
                    // Ksoup may retain input until a tag or comment closes.
                    buffered += chunk.length
                    if (buffered > MAX_HTML_TOKEN_CHARS) htmlLimit("An HTML tag or comment exceeds the size limit")
                    parser.write(chunk)
                    read += count
                    checkpoint((read.toDouble() / size).toFloat().coerceAtMost(0.99f))
                }
            }
            parser.end()
        }
        checkpoint(1f)
    }
}

internal fun hasHtmlStart(path: Path): Boolean = try {
    HTML_START.containsMatchIn(htmlPrefix(path))
} catch (_: CharacterCodingException) {
    false
}

private fun htmlPrefix(path: Path): String = textBookReader(path, "ISO-8859-1").use {
    val chars = CharArray(8192)
    val size = it.read(chars)
    if (size < 0) "" else String(chars, 0, size)
}

private fun htmlEncoding(prefix: String): String? =
    Jsoup.parse(prefix).select("meta[charset], meta[http-equiv=content-type]").firstNotNullOfOrNull {
        it.attr("charset").ifBlank { META_ENCODING.find(it.attr("content"))?.groupValues?.get(1).orEmpty() }
            .takeIf(String::isNotBlank)?.let { name -> runCatching { Charset.forName(name).name() }.getOrNull() }
    }

private inline fun <T> decodeHtml(read: () -> T): T = try {
    read()
} catch (error: CharacterCodingException) {
    textEncodingError(error)
} catch (error: java.io.UncheckedIOException) {
    val cause = error.cause
    if (cause is CharacterCodingException) textEncodingError(cause)
    throw error
}

internal fun htmlLimit(message: String): Nothing =
    throw BookImportException(BookImportException.Reason.LIMIT_EXCEEDED, message)

internal const val HTML_TREE_BYTES = 2L * 1024 * 1024
private const val MAX_HTML_TOKEN_CHARS = 12 * 1024 * 1024
private val IMAGE_ATTRIBUTES = setOf("src", "href", "xlink:href")
private val HTML_START = Regex(
    """^\s*(?:(?:<\?xml\b.*?\?>|<!--.*?-->)\s*)*(?:<!doctype\s+html\b|<(?:[\w-]+:)?(?:html|head|body)\b)""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val XHTML_NAMESPACE = Regex(
    """<html\b[^>]*\sxmlns\s*=\s*["']http://www\.w3\.org/1999/xhtml["']""", RegexOption.IGNORE_CASE,
)
private val PREFIXED_XHTML = Regex("""<[\w-]+:html\b""", RegexOption.IGNORE_CASE)
private val XML_ENCODING = Regex("""^\s*<\?xml\s+[^?]*?\bencoding\s*=\s*["']([^"']+)""", RegexOption.IGNORE_CASE)
private val META_ENCODING = Regex("""\bcharset\s*=\s*['"]?([\w.-]+)""", RegexOption.IGNORE_CASE)
