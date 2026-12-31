package com.aglushkov.wordteacher.shared.general.article_parser

actual class ArticleParser actual constructor() {
    actual fun parse(html: String, pageUrl: String?, checkCancelled: () -> Unit) =
        ParsedArticle(null, ArticleDraft(""), pageUrl)

    actual fun parseFragment(html: String, baseUrl: String?, checkCancelled: () -> Unit) = ArticleDraft("")
    actual fun largerArticle() = ParsedArticle(null, ArticleDraft(""))
    actual fun smallerArticle() = ParsedArticle(null, ArticleDraft(""))
}
