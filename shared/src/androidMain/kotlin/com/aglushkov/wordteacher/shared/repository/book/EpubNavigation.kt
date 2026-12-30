package com.aglushkov.wordteacher.shared.repository.book

import com.aglushkov.wordteacher.shared.model.BookNavigationKind
import com.aglushkov.wordteacher.shared.model.BookTarget
import org.jsoup.nodes.Element
import org.readium.r2.shared.publication.Link

internal fun epubNav(document: Element, key: String, kind: BookNavigationKind): List<BookNavigationTarget> {
    val type = when (kind) {
        BookNavigationKind.TOC -> "toc"
        BookNavigationKind.LANDMARK -> "landmarks"
        BookNavigationKind.PAGE_LABEL -> "page-list"
    }
    val nav = document.getElementsByTag("nav").firstOrNull {
        type in it.attr("epub:type").split(Regex("\\s+"))
    }
    fun entries(list: Element?, depth: Int): List<BookNavigationTarget> {
        if (depth > 48) epubLimit("EPUB navigation is nested too deeply")
        return list?.children()?.filter { it.normalName() == "li" }?.mapNotNull { item ->
            val label = item.children().firstOrNull { it.normalName() in NAV_LABELS }
            val nested = entries(item.childNamed("ol"), depth + 1)
            val text = label?.text().orEmpty().take(1024)
            val href = label?.attr("href")?.takeIf { it.isNotBlank() }
            if (text.isEmpty() && nested.isEmpty()) null else
                BookNavigationTarget(text, href, href?.let { bookLink(key, it).target }, nested)
        }.orEmpty()
    }
    return entries(nav?.childNamed("ol"), 0)
}

internal fun epubNcx(document: Element, key: String, kind: BookNavigationKind): List<BookNavigationTarget> {
    val root = document.childNamed("ncx") ?: return emptyList()
    val container = when (kind) {
        BookNavigationKind.TOC -> root.childNamed("navmap")
        BookNavigationKind.PAGE_LABEL -> root.childNamed("pagelist")
        BookNavigationKind.LANDMARK -> null
    }
    fun entries(node: Element?, depth: Int): List<BookNavigationTarget> {
        if (depth > 48) epubLimit("EPUB navigation is nested too deeply")
        return node?.children()?.filter { it.localName() in NCX_ENTRIES }?.mapNotNull { item ->
            val label = item.childNamed("navlabel")?.text().orEmpty().take(1024)
            val href = item.childNamed("content")?.attr("src")?.takeIf { it.isNotBlank() }
            val nested = entries(item, depth + 1)
            if (label.isEmpty() && nested.isEmpty()) null else
                BookNavigationTarget(label, href, href?.let { bookLink(key, it).target }, nested)
        }.orEmpty()
    }
    return entries(container, 0)
}

internal fun readiumNavigation(links: List<Link>, depth: Int = 0): List<BookNavigationTarget> {
    if (depth > 48) epubLimit("EPUB navigation is nested too deeply")
    return links.map { link ->
        val url = link.url()
        BookNavigationTarget(
            link.title.orEmpty().take(1024),
            url.toString().takeUnless { it == "#" },
            url.localKey()?.let { BookTarget(it, url.fragment.orEmpty()) },
            readiumNavigation(link.children, depth + 1),
        )
    }
}

internal fun hasUsableNavigation(entries: List<BookNavigationTarget>, sink: BookImportSink): Boolean =
    entries.any { (it.target?.let(sink::hasAnchor) == true) || hasUsableNavigation(it.children, sink) }

internal fun headingNavigation(headings: List<BookHeading>): List<BookNavigationTarget> {
    class Entry(val heading: BookHeading, val children: MutableList<Entry> = mutableListOf())
    val outline = mutableListOf<Entry>()
    val parents = mutableListOf<Entry>()
    for (heading in headings) {
        while (parents.lastOrNull()?.let { it.heading.level >= heading.level } == true) {
            parents.removeAt(parents.lastIndex)
        }
        val entry = Entry(heading)
        (parents.lastOrNull()?.children ?: outline).add(entry)
        parents.add(entry)
    }
    fun List<Entry>.toTargets(): List<BookNavigationTarget> = map {
        BookNavigationTarget(it.heading.label, target = it.heading.target, children = it.children.toTargets())
    }
    return outline.toTargets()
}

private fun Element.localName() = normalName().substringAfter(':').lowercase()
private fun Element.childNamed(name: String) = children().firstOrNull { it.localName() == name }

private val NAV_LABELS = setOf("a", "span")
private val NCX_ENTRIES = setOf("navpoint", "pagetarget")
