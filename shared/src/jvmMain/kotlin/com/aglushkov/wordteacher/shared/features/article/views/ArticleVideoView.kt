package com.aglushkov.wordteacher.shared.features.article.views

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import com.aglushkov.wordteacher.shared.model.ArticleVideo
import com.aglushkov.wordteacher.shared.repository.article.ArticleMediaLoader
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.article_video_open

@Composable
internal actual fun ArticleVideoView(
    source: ArticleVideo,
    loader: ArticleMediaLoader<ImageBitmap>,
    visible: Boolean,
    playing: Boolean,
    onPlay: () -> Unit,
    onClose: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    var failed by remember(source) { mutableStateOf(false) }
    ArticleVideoPreview(source, loader, visible, Res.string.article_video_open, failed) {
        failed = runCatching { uriHandler.openUri(source.urls.first()) }.isFailure
    }
}
