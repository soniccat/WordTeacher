package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.BookTarget
import org.jsoup.nodes.Element

/** Retains only potential contents lists while the rest of the document streams past. */
internal class HtmlBookContents(private val resolveFragment: (String) -> BookTarget?) : HtmlBookEvents {
    private val candidates = mutableListOf<Candidate>()
    private val frames = mutableListOf<Element?>()
    private var capture: Capture? = null
    private var heading: StringBuilder? = null
    private var followsContentsHeading = false

    private class Capture(val root: Element, val authored: Boolean, var nodes: Int = 0, var text: Int = 0)
    private data class Candidate(val authored: Boolean, val entries: List<BookNavigationTarget>)

    override fun open(element: Element) {
        val tag = element.normalName()
        val active = capture
        val copy = if (active == null) {
            val isContainer = tag in LIST_CONTAINERS
            val authored = element.isContents() || tag == "nav" || (isContainer && followsContentsHeading)
            if (tag in HEADINGS) heading = StringBuilder()
            if (authored || isContainer) {
                followsContentsHeading = false
                Element(tag).also { capture = Capture(it, authored) }
            } else null
        } else {
            val parent = frames.lastOrNull()
            if (parent == null || active.nodes++ >= 4096 || element.normalName() in IGNORED) null
            else parent.appendElement(element.normalName()).also {
                if (element.normalName() == "a") it.attr("href", element.attr("href").take(2048))
            }
        }
        frames.add(copy)
    }

    override fun text(text: String) {
        heading?.let { it.append(text, 0, minOf(text.length, 256 - it.length)) }
        val active = capture ?: return
        val parent = frames.lastOrNull() ?: return
        val length = minOf(text.length, 64 * 1024 - active.text)
        if (length > 0) {
            parent.appendText(text.take(length))
            active.text += length
        }
    }

    override fun close(element: Element) {
        val copy = frames.removeAt(frames.lastIndex)
        if (element.normalName() in HEADINGS) {
            followsContentsHeading = heading?.toString()?.trim()?.let(CONTENTS_NAME::containsMatchIn) == true
            heading = null
        }
        val active = capture ?: return
        if (copy !== active.root) return
        capture = null
        val entries = readEntries(active.root)
        if (entries.isEmpty() || (!active.authored && entries.sumOf(::countLinks) < 2)) return
        if (candidates.size < 64) candidates.add(Candidate(active.authored, entries))
        else if (active.authored) {
            val index = candidates.indexOfLast { !it.authored }
            if (index >= 0) candidates[index] = Candidate(true, entries)
        }
    }

    fun navigation(sink: BookImportSink): List<BookNavigationTarget> {
        val authored = candidates.filter { it.authored }.flatMap { it.entries }
        if (hasUsableNavigation(authored, sink)) return authored
        return candidates.asSequence().filterNot { it.authored }.map { it.entries }
            .firstOrNull { hasUsableNavigation(it, sink) }.orEmpty()
    }

    private fun readEntries(container: Element): List<BookNavigationTarget> = container.children().flatMap { child ->
        when (child.normalName()) {
            "li" -> {
                val nested = child.children().filter { it.normalName() in LIST_CONTAINERS }
                val label = child.clone().also { it.children().filter { node -> node.normalName() in LIST_CONTAINERS }
                    .forEach { node -> node.remove() } }
                val link = label.selectFirst("a[href]")
                val descendants = nested.flatMap(::readEntries)
                val entry = link?.let(::linkEntry) ?: if (descendants.isNotEmpty()) {
                    BookNavigationTarget(label.text().take(1024))
                } else null
                if (entry == null) descendants else listOf(entry.copy(children = descendants))
            }
            "a" -> listOfNotNull(linkEntry(child))
            else -> readEntries(child)
        }
    }

    private fun linkEntry(link: Element): BookNavigationTarget? {
        val href = link.attr("href").trim()
        val target = resolveFragment(href) ?: return null
        val label = link.text().take(1024).ifBlank { target.fragmentId }
        return BookNavigationTarget(label, href, target)
    }

    private fun countLinks(entry: BookNavigationTarget): Int =
        (if (entry.target != null) 1 else 0) + entry.children.sumOf(::countLinks)

    private fun Element.isContents(): Boolean =
        attr("role").equals("doc-toc", ignoreCase = true) ||
            attr("epub:type").split(' ').any { it.equals("toc", ignoreCase = true) } ||
            (listOf(id(), attr("class"), attr("aria-label")).any {
                CONTENTS_NAME.containsMatchIn(it)
            })

    private companion object {
        val HEADINGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")
        val LIST_CONTAINERS = setOf("ul", "ol", "table", "nav", "menu", "dl")
        val IGNORED = setOf("script", "style", "template", "iframe", "object")
        val CONTENTS_NAME = Regex("""(?:^|[\s_-])(?:toc|contents|table[-_\s]+of[-_\s]+contents)(?:$|[\s_-])""",
            RegexOption.IGNORE_CASE)
    }
}
