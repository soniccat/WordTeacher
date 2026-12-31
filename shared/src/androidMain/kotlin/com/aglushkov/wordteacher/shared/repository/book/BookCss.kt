package com.aglushkov.wordteacher.shared.repository.book

import org.jsoup.nodes.Element
import org.jsoup.select.Evaluator
import org.jsoup.select.QueryParser

/** Maps a bounded subset of author styles into inert presentation values. */
internal class BookCss(stylesheets: List<String>, namedStyles: Boolean = false) {
    private data class Rule(val selector: Evaluator, val specificity: Int, val values: List<Declaration>)
    private data class Declaration(val name: String, val value: String, val important: Boolean)

    private val rules = buildList {
        val allowedSelector = if (namedStyles) FB2_SELECTOR else SELECTOR
        for (stylesheet in stylesheets) {
            val css = COMMENTS.replace(stylesheet, "")
            for (group in RULE.findAll(css)) {
                if (size >= MAX_RULES) return@buildList
                val values = declarations(group.groupValues[2])
                if (values.isEmpty()) continue
                for (rawSelector in group.groupValues[1].split(',')) {
                    if (size >= MAX_RULES) return@buildList
                    val selector = rawSelector.trim()
                    if (selector.length > 128 || !allowedSelector.matches(selector)) continue
                    val evaluator = try {
                        QueryParser.parse(selector)
                    } catch (_: IllegalArgumentException) {
                        continue
                    }
                    val specificity = selector.count { it == '#' } * 10_000 +
                        selector.count { it == '.' || it == '[' } * 100 +
                        selector.split(SELECTOR_SEPARATOR).count { it.firstOrNull()?.isLetter() == true }
                    add(Rule(evaluator, specificity, values))
                }
            }
        }
    }

    fun style(element: Element, root: Element): Map<String, String> {
        val winners = mutableMapOf<String, Pair<Int, String>>()
        fun apply(declarations: List<Declaration>, specificity: Int) {
            for ((name, value, important) in declarations) {
                val priority = specificity + if (important) IMPORTANT_WEIGHT else 0
                if (priority >= (winners[name]?.first ?: -1)) winners[name] = priority to value
            }
        }
        for (rule in rules) {
            if (rule.selector.matches(root, element)) apply(rule.values, rule.specificity)
        }
        apply(declarations(element.attr("style").take(MAX_INLINE_BYTES)), INLINE_WEIGHT)
        return winners.mapValues { it.value.second }
    }

    private fun declarations(css: String): List<Declaration> =
        css.split(';').mapNotNull { declaration ->
            val colon = declaration.indexOf(':')
            if (colon < 1) return@mapNotNull null
            val name = declaration.substring(0, colon).trim().lowercase()
            if (name !in SUPPORTED) return@mapNotNull null
            val rawValue = declaration.substring(colon + 1).trim()
            val important = IMPORTANT.containsMatchIn(rawValue)
            val value = IMPORTANT.replace(rawValue, "").trim()
            // The mapped subset carries plain values. Source CSS is kept independently.
            if (value.isEmpty() || value.length > 96 || !VALUE.matches(value) ||
                ('(' in value && !COLOR_FUNCTION.matches(value))
            ) return@mapNotNull null
            Declaration(name, value, important)
        }

    private companion object {
        const val MAX_RULES = 192
        const val MAX_INLINE_BYTES = 2048
        const val INLINE_WEIGHT = 10_000_000
        const val IMPORTANT_WEIGHT = 20_000_000
        val COMMENTS = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
        val RULE = Regex("""(?:^|(?<=\}))\s*([^{}]+)\{([^{}]*)\}""")
        const val COMPOUND = """(?:[a-zA-Z][\w-]*|\*)?(?:[.#][\w-]+)*"""
        val SELECTOR = Regex("""(?=.+)$COMPOUND(?:(?:\s*>\s*|\s+)$COMPOUND){0,3}""")
        const val FB2_COMPOUND = """$COMPOUND(?:\[name\s*=\s*(?:"[\w -]+"|'[\w -]+'|[\w-]+)\])?"""
        val FB2_SELECTOR = Regex("""(?=.+)$FB2_COMPOUND(?:(?:\s*>\s*|\s+)$FB2_COMPOUND){0,3}""")
        val SELECTOR_SEPARATOR = Regex("""[\s>]+""")
        val IMPORTANT = Regex("""!\s*important\s*$""", RegexOption.IGNORE_CASE)
        val VALUE = Regex("""[\p{L}\p{N}\s._%#,'"+()/\-]+""")
        val COLOR_FUNCTION = Regex("""(?:rgba?|hsla?)\([0-9.,% +/\-]+\)""", RegexOption.IGNORE_CASE)
        val SUPPORTED = setOf(
            "display", "white-space", "font", "font-family", "font-size", "font-style", "font-weight",
            "font-variant", "font-variant-caps", "text-decoration", "text-decoration-line", "color",
            "background", "background-color", "letter-spacing", "word-spacing", "line-height",
            "text-align", "text-indent", "vertical-align", "direction", "unicode-bidi", "visibility",
            "margin", "margin-top", "margin-bottom", "margin-left", "margin-right", "padding",
            "padding-top", "padding-bottom", "padding-left", "padding-right", "border", "border-width",
            "border-color", "border-style", "border-collapse", "break-before", "break-after",
            "break-inside", "page-break-before", "page-break-after", "page-break-inside", "list-style-type",
        )
    }
}
