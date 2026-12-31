package com.aglushkov.wordteacher.shared.repository.article

import androidx.compose.ui.graphics.ImageBitmap
import com.aglushkov.wordteacher.shared.general.article_parser.resolveArticleUrl
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.Url
import okio.FileSystem
import okio.Path
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.UnknownHostException

fun createArticleMediaLoader(fileSystem: FileSystem, cacheDirectory: Path): ArticleMediaLoader<ImageBitmap> =
    ArticleMediaCache(
        fileSystem,
        cacheDirectory,
        ArticleImageDownloader(articleMediaHttpClient(), ::resolveArticleUrl, ::checkArticleImageTarget),
        ::decodeArticleImage,
        isNetworkUnavailable = { error ->
            generateSequence(error) { it.cause }.any { it is UnknownHostException || it is NoRouteToHostException }
        },
    )

internal expect fun articleMediaHttpClient(): HttpClient
internal expect fun checkArticleImageTarget(url: Url)
internal expect fun decodeArticleImage(path: Path, format: ArticleImageFormat): ImageBitmap?

internal fun HttpClientConfig<*>.configureArticleMediaClient() {
    followRedirects = false
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = 15_000
        connectTimeoutMillis = 5_000
        socketTimeoutMillis = 8_000
    }
}

internal fun publicArticleImageAddresses(host: String): List<InetAddress> {
    val hostname = host.removeSurrounding("[", "]")
    val name = hostname.trimEnd('.').lowercase()
    if (name == "localhost" || name.endsWith(".localhost") || name.endsWith(".local")) {
        throw ArticleMediaException("Article images require a public host")
    }
    val addresses = InetAddress.getAllByName(hostname).toList()
    if (addresses.isEmpty() || addresses.any { !it.isPublicAddress() }) {
        throw ArticleMediaException("Article images require a public address")
    }
    return addresses
}

private fun InetAddress.isPublicAddress(): Boolean {
    if (isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress || isSiteLocalAddress || isMulticastAddress) {
        return false
    }
    val bytes = address
    val first = bytes[0].toInt() and 0xff
    val second = bytes[1].toInt() and 0xff
    if (bytes.size == 4) {
        return first in 1..223 &&
            !(first == 100 && second in 64..127) &&
            !(first == 192 && second == 0) &&
            !(first == 198 && second in 18..19)
    }
    // IPv6 global unicast, excluding transition addresses that embed IPv4.
    return first in 0x20..0x3f && !(first == 0x20 && second == 0x02) &&
        !(first == 0x20 && second == 0x01 && bytes[2] == 0.toByte() && bytes[3] == 0.toByte())
}
