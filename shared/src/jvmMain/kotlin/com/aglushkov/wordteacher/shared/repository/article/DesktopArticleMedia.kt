package com.aglushkov.wordteacher.shared.repository.article

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.http.Url
import okio.Path
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.net.ProxySelector
import java.net.http.HttpClient.Redirect

internal actual fun articleMediaHttpClient(): HttpClient = HttpClient(Java) {
    configureArticleMediaClient()
    engine {
        config {
            followRedirects(Redirect.NEVER)
            proxy(ProxySelector.of(null))
        }
    }
}

internal actual fun checkArticleImageTarget(url: Url) {
    publicArticleImageAddresses(url.host)
}

internal actual fun decodeArticleImage(path: Path, format: ArticleImageFormat): ImageBitmap? =
    Data.makeFromBytes(path.toFile().readBytes()).use { data ->
        Codec.makeFromData(data).use { codec ->
            val expected = when (format) {
                ArticleImageFormat.PNG -> EncodedImageFormat.PNG
                ArticleImageFormat.JPEG -> EncodedImageFormat.JPEG
                ArticleImageFormat.GIF -> EncodedImageFormat.GIF
                ArticleImageFormat.WEBP -> EncodedImageFormat.WEBP
            }
            if (codec.encodedImageFormat != expected || !validArticleImageDimensions(codec.width, codec.height)) {
                return null
            }
            val bitmap = codec.readPixels()
            val largest = maxOf(bitmap.width, bitmap.height)
            if (largest <= ARTICLE_IMAGE_DECODE_SIZE) return bitmap.asComposeImageBitmap()

            bitmap.use {
                val scale = ARTICLE_IMAGE_DECODE_SIZE.toFloat() / largest
                val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
                val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
                Surface.makeRasterN32Premul(width, height).use { surface ->
                    Image.makeFromBitmap(bitmap).use { image ->
                        surface.canvas.drawImageRect(image, Rect.makeWH(width.toFloat(), height.toFloat()))
                    }
                    surface.makeImageSnapshot().use { Bitmap.makeFromImage(it).asComposeImageBitmap() }
                }
            }
        }
    }
