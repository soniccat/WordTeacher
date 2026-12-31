package com.aglushkov.wordteacher.shared.repository.article

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.http.Url
import okhttp3.Dns
import okio.Path
import java.net.Proxy
import java.net.UnknownHostException

internal actual fun articleMediaHttpClient(): HttpClient = HttpClient(OkHttp) {
    configureArticleMediaClient()
    engine {
        config {
            proxy(Proxy.NO_PROXY)
            followRedirects(false)
            followSslRedirects(false)
            dns(Dns { host ->
                try {
                    publicArticleImageAddresses(host)
                } catch (error: ArticleMediaException) {
                    throw UnknownHostException(error.message).apply { initCause(error) }
                }
            })
        }
    }
}

internal actual fun checkArticleImageTarget(url: Url) {
    val host = url.host.removeSurrounding("[", "]")
    if (':' in host || host.all { it.isDigit() || it == '.' }) publicArticleImageAddresses(host)
    // Hostnames are resolved and checked by OkHttp's DNS implementation before connecting.
}

internal actual fun decodeArticleImage(path: Path, format: ArticleImageFormat): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path.toString(), bounds)
    if (!validArticleImageDimensions(bounds.outWidth, bounds.outHeight)) return null
    val expectedMime = when (format) {
        ArticleImageFormat.PNG -> "image/png"
        ArticleImageFormat.JPEG -> "image/jpeg"
        ArticleImageFormat.GIF -> "image/gif"
        ArticleImageFormat.WEBP -> "image/webp"
    }
    if (bounds.outMimeType != expectedMime) return null

    val largest = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (largest > ARTICLE_IMAGE_DECODE_SIZE * sample) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(path.toString(), options)?.asImageBitmap()
}
