package com.aglushkov.wordteacher.shared.features.article.views

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aglushkov.wordteacher.shared.general.LocalDimensWord
import com.aglushkov.wordteacher.shared.model.ArticleImage
import com.aglushkov.wordteacher.shared.repository.article.ArticleMediaException
import com.aglushkov.wordteacher.shared.repository.article.ArticleMediaLoader
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.article_image_network_unavailable
import wordteacher.shared.generated.resources.article_image_unavailable
import wordteacher.shared.generated.resources.library_retry

@Composable
internal fun ArticleImageView(
    source: ArticleImage,
    loader: ArticleMediaLoader<ImageBitmap>,
    visible: Boolean,
    modifier: Modifier = articleMediaModifier(source.width, source.height),
    showStatus: Boolean = true,
) {
    var image by remember(source.url, loader) { mutableStateOf<ImageBitmap?>(null) }
    var failure by remember(source.url, loader) { mutableStateOf<Exception?>(null) }
    var retry by remember(source.url, loader) { mutableIntStateOf(0) }
    var lastRetry by remember(source.url, loader) { mutableIntStateOf(0) }

    LaunchedEffect(source.url, loader, visible, retry) {
        if (visible && image == null) {
            val forceRetry = retry != lastRetry
            lastRetry = retry
            failure = null
            try {
                image = loader.load(source.url, forceRetry)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failure = error
            }
        }
    }

    Box(
        modifier = modifier.background(MaterialTheme.colors.onSurface.copy(alpha = 0.06f)),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = image
        val error = failure
        if (bitmap != null) {
            Image(bitmap, source.alt, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else if (showStatus) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (error == null && visible) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                source.alt?.let { alt ->
                    Text(alt, style = MaterialTheme.typography.caption, textAlign = TextAlign.Center,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (error != null) {
                    val message = if ((error as? ArticleMediaException)?.networkUnavailable == true) {
                        Res.string.article_image_network_unavailable
                    } else {
                        Res.string.article_image_unavailable
                    }
                    Text(stringResource(message), style = MaterialTheme.typography.caption, textAlign = TextAlign.Center)
                    TextButton(onClick = { retry++ }) { Text(stringResource(Res.string.library_retry)) }
                }
            }
        }
    }
}

@Composable
internal fun articleMediaModifier(width: Int?, height: Int?): Modifier {
    val ratio = if (width != null && height != null && width > 0 && height > 0) {
        (width.toFloat() / height).coerceIn(0.55f, 3f)
    } else {
        16f / 9f
    }
    return Modifier.fillMaxWidth()
        .padding(horizontal = LocalDimensWord.current.articleHorizontalPadding, vertical = 6.dp)
        .aspectRatio(ratio)
}
