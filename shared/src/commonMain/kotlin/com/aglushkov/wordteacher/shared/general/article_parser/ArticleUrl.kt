package com.aglushkov.wordteacher.shared.general.article_parser

import io.ktor.http.URLProtocol
import io.ktor.http.Url

internal fun articleHttpUrl(value: String): Url? {
    if (value.any { it.isISOControl() || it == '\\' }) return null
    val url = runCatching { Url(value) }.getOrNull() ?: return null
    return url.takeIf {
        it.protocol in setOf(URLProtocol.HTTP, URLProtocol.HTTPS) &&
            value.startsWith("${it.protocol.name}://", ignoreCase = true) &&
            it.host.isNotBlank() && it.user == null && it.password == null
    }
}
