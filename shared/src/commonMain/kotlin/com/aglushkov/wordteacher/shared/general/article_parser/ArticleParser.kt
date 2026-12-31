package com.aglushkov.wordteacher.shared.general.article_parser

expect class ArticleParser() {
    fun parse(html: String, pageUrl: String? = null, checkCancelled: () -> Unit = {}): ParsedArticle
    fun parseFragment(html: String, baseUrl: String? = null, checkCancelled: () -> Unit = {}): ArticleDraft
    fun largerArticle(): ParsedArticle
    fun smallerArticle(): ParsedArticle
}

data class ParsedArticle(
    val title: String?,
    val draft: ArticleDraft,
    val pageUrl: String? = null,
) {
    val text: String get() = draft.text
}
