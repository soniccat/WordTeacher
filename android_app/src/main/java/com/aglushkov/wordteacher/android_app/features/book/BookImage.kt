package com.aglushkov.wordteacher.android_app.features.book

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.aglushkov.wordteacher.shared.features.articles.views.BookCoverPlaceholder
import com.aglushkov.wordteacher.shared.model.BookAsset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun BookImage(
    assetId: String?,
    alt: String?,
    loadAsset: suspend (String) -> BookAsset?,
    modifier: Modifier = Modifier,
    cover: Boolean = true,
    bookId: Long? = null,
) {
    val loader by rememberUpdatedState(loadAsset)
    val bitmap by produceState<ImageBitmap?>(null, bookId, assetId) {
        value = null
        if (assetId != null) {
            value = try {
                loader(assetId)?.let { asset ->
                    withContext(BOOK_IMAGE_DISPATCHER) { decodeBookImage(asset, if (cover) 256 else 512) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val image = bitmap
        when {
            image != null -> Image(image, alt, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            cover -> BookCoverPlaceholder()
            !alt.isNullOrBlank() -> Text(alt, style = MaterialTheme.typography.caption)
        }
    }
}

private val BOOK_IMAGE_DISPATCHER = Dispatchers.IO.limitedParallelism(2)

private fun decodeBookImage(asset: BookAsset, maxSize: Int): ImageBitmap? {
    if (asset.mimeType.substringBefore(';') == "image/svg+xml") return BookSvg.decode(asset, maxSize)?.asImageBitmap()
    if (!asset.mimeType.startsWith("image/")) return null
    val path = asset.path.toString()
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (minOf(bounds.outWidth, bounds.outHeight) <= 0) return null
    val largest = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (largest.toLong() > sample.toLong() * maxSize) sample *= 2
    return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}
