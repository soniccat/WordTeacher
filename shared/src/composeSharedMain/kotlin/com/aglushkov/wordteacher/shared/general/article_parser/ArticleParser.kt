package com.aglushkov.wordteacher.shared.general.article_parser

import org.jsoup.Jsoup
import org.jsoup.internal.StringUtil
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeFilter
import org.jsoup.select.NodeTraversor

actual class ArticleParser actual constructor() {
    private data class Selection(
        val document: Document,
        val element: Element,
        val pageUrl: String?,
        val sizes: Map<Element, Int>,
    ) {
        fun toArticle(checkCancelled: () -> Unit = {}) =
            ParsedArticle(document.title(), mapMarkup(element, document.baseFor(pageUrl), checkCancelled), pageUrl)
    }

    private var selection: Selection? = null

    actual fun parse(html: String, pageUrl: String?, checkCancelled: () -> Unit): ParsedArticle {
        checkInput(html, checkCancelled)
        val document = Jsoup.parse(html)
        val body = document.body()
        val sizes = measureContent(body, document.baseFor(pageUrl), checkCancelled)
        val selected = Selection(document, findMainContent(body, sizes), pageUrl, sizes)
        val result = selected.toArticle(checkCancelled)
        selection = selected
        return result
    }

    actual fun parseFragment(html: String, baseUrl: String?, checkCancelled: () -> Unit): ArticleDraft {
        checkInput(html, checkCancelled)
        val document = Jsoup.parseBodyFragment(html)
        return mapMarkup(document.body(), document.baseFor(baseUrl), checkCancelled)
    }

    actual fun largerArticle(): ParsedArticle = updateSelection { current ->
        current.element.parent()?.takeUnless { current.element == current.document.body() }
    }

    actual fun smallerArticle(): ParsedArticle = updateSelection { current ->
        current.element.children().filter { current.sizes.getOrElse(it) { 0 } > 0 }
            .maxByOrNull { current.sizes.getValue(it) }
    }

    private fun updateSelection(select: (Selection) -> Element?): ParsedArticle {
        val current = checkNotNull(selection)
        val updated = select(current)?.let { current.copy(element = it) } ?: current
        return updated.toArticle().also { selection = updated }
    }

    private fun findMainContent(body: Element, sizes: Map<Element, Int>): Element {
        val total = sizes[body] ?: return body
        var element = body
        while (element.normalName() !in contentRoots) {
            val children = element.children()
            // Keep runs of article blocks and standalone figures together.
            if (children.count { it.normalName() in contentBlocks && sizes.getOrElse(it) { 0 } > 0 } >= 2) break
            val largest = children.maxByOrNull { sizes.getOrElse(it) { 0 } } ?: break
            val size = sizes.getOrElse(largest) { 0 }
            if (size <= total / 2 || largest.normalName() !in selectableTags) break
            element = largest
        }
        return element
    }
}

private fun measureContent(body: Element, base: String?, checkCancelled: () -> Unit): Map<Element, Int> {
    val result = mutableMapOf<Element, Int>()
    var nodes = 0
    NodeTraversor.filter(object : NodeFilter {
        override fun head(node: Node, depth: Int): NodeFilter.FilterResult {
            checkNode(depth, ++nodes, checkCancelled)
            if (node is TextNode) {
                val parent = node.parent()
                if (parent != null) {
                    result[parent] = result.getOrElse(parent) { 0 } + node.wholeText.count { !it.isArticleWhitespace() }
                }
            } else if (node is Element) {
                if (isHiddenArticleElement(node.normalName(), node.articleAttributes())) {
                    return NodeFilter.FilterResult.SKIP_ENTIRELY
                }
                if (node.normalName() == "img" && node.attr("src").isNotBlank()) result[node] = 32
                if (node.normalName() == "video" && node.videoReferences().any { resolveArticleUrl(base, it) != null }) {
                    result[node] = 32
                    return NodeFilter.FilterResult.SKIP_CHILDREN
                }
            }
            return NodeFilter.FilterResult.CONTINUE
        }

        override fun tail(node: Node, depth: Int): NodeFilter.FilterResult {
            val parent = node.parent() as? Element
            if (node is Element && parent != null && depth > 0) {
                result[parent] = result.getOrElse(parent) { 0 } + result.getOrElse(node) { 0 }
            }
            return NodeFilter.FilterResult.CONTINUE
        }
    }, body)
    return result
}

private fun mapMarkup(root: Element, base: String?, checkCancelled: () -> Unit): ArticleDraft {
    val mapper = ArticleMarkupMapper { resolveArticleUrl(base, it) }
    var nodes = 0
    NodeTraversor.filter(object : NodeFilter {
        override fun head(node: Node, depth: Int): NodeFilter.FilterResult {
            checkNode(depth, ++nodes, checkCancelled)
            when (node) {
                is Element -> {
                    val tag = node.normalName()
                    val attributes = node.articleAttributes()
                    if (isHiddenArticleElement(tag, attributes)) return NodeFilter.FilterResult.SKIP_ENTIRELY
                    if (tag == "video" && mapper.addVideo(attributes, node.videoReferences())) {
                        return NodeFilter.FilterResult.SKIP_ENTIRELY
                    }
                    val itemCount = if (tag == "ol" && "reversed" in attributes && "start" !in attributes) {
                        node.children().count { it.normalName() == "li" && !isHiddenArticleElement("li", it.articleAttributes()) }
                    } else {
                        0
                    }
                    mapper.open(tag, attributes, itemCount)
                }
                is TextNode -> mapper.text(node.wholeText)
            }
            return NodeFilter.FilterResult.CONTINUE
        }

        override fun tail(node: Node, depth: Int): NodeFilter.FilterResult {
            if (node is Element) mapper.close(node.normalName())
            return NodeFilter.FilterResult.CONTINUE
        }
    }, root)
    return mapper.finish()
}

private fun Element.articleAttributes(): Map<String, String> =
    attributes().associate { it.key.lowercase() to it.value }

private fun Element.videoReferences(): Sequence<String> = sequence {
    yield(attr("src"))
    for (child in children()) {
        if (child.normalName() == "source") yield(child.attr("src"))
    }
}

private fun Document.baseFor(pageUrl: String?): String? =
    select("base[href]").firstNotNullOfOrNull { resolveArticleUrl(pageUrl, it.attr("href")) } ?: pageUrl

internal fun resolveArticleUrl(base: String?, reference: String): String? {
    val value = reference.trim()
    if (value.isEmpty() || value.startsWith('#')) return null
    if (base == null) return articleHttpUrl(value)?.toString()
    return articleHttpUrl(StringUtil.resolve(base, value))?.toString()
}

private fun checkInput(html: String, checkCancelled: () -> Unit) {
    checkCancelled()
    require(html.length <= 8 * 1024 * 1024) { "Article HTML is too large" }
}

private fun checkNode(depth: Int, nodes: Int, checkCancelled: () -> Unit) {
    if (nodes % 256 == 0) checkCancelled()
    require(depth <= 256 && nodes <= 300_000) { "Article HTML is too complex" }
}

private val contentRoots = setOf(
    "main", "article", "p", "h1", "h2", "h3", "h4", "h5", "h6", "pre",
    "figure", "blockquote", "ul", "ol", "table",
)
private val contentBlocks = contentRoots + setOf("figcaption", "img", "video")
private val selectableTags = contentRoots + setOf("div", "section", "address")
