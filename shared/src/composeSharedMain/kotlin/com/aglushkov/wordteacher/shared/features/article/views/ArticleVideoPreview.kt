package com.aglushkov.wordteacher.shared.features.article.views

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.Button
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import com.aglushkov.wordteacher.shared.model.ArticleImage
import com.aglushkov.wordteacher.shared.model.ArticleVideo
import com.aglushkov.wordteacher.shared.repository.article.ArticleMediaLoader
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.article_video_unavailable

@Composable
internal expect fun ArticleVideoView(
    source: ArticleVideo,
    loader: ArticleMediaLoader<ImageBitmap>,
    visible: Boolean,
    playing: Boolean,
    onPlay: () -> Unit,
    onClose: () -> Unit,
)

@Composable
internal fun ArticleVideoPreview(
    source: ArticleVideo,
    loader: ArticleMediaLoader<ImageBitmap>,
    visible: Boolean,
    action: StringResource,
    failed: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = articleMediaModifier(source.width, source.height)
            .background(MaterialTheme.colors.onSurface.copy(alpha = 0.06f)),
        contentAlignment = Alignment.Center,
    ) {
        source.posterUrl?.let { url ->
            ArticleImageView(ArticleImage(url), loader, visible, Modifier.matchParentSize(), showStatus = false)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (failed) {
                Surface { Text(stringResource(Res.string.article_video_unavailable)) }
            }
            Button(onClick = onClick, enabled = visible) { Text(stringResource(action)) }
        }
    }
}
