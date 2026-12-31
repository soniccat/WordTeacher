package com.aglushkov.wordteacher.shared.features.article.views

import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.aglushkov.wordteacher.shared.R
import com.aglushkov.wordteacher.shared.model.ArticleVideo
import com.aglushkov.wordteacher.shared.repository.article.ArticleMediaLoader
import wordteacher.shared.generated.resources.Res
import wordteacher.shared.generated.resources.article_video_play
import wordteacher.shared.generated.resources.library_retry

@Composable
internal actual fun ArticleVideoView(
    source: ArticleVideo,
    loader: ArticleMediaLoader<ImageBitmap>,
    visible: Boolean,
    playing: Boolean,
    onPlay: () -> Unit,
    onClose: () -> Unit,
) {
    if (playing) {
        ArticleVideoPlayer(source, loader, onClose)
    } else {
        ArticleVideoPreview(source, loader, visible, Res.string.article_video_play, onClick = onPlay)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ArticleVideoPlayer(
    source: ArticleVideo,
    loader: ArticleMediaLoader<ImageBitmap>,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val close by rememberUpdatedState(onClose)
    val player = remember(context, lifecycle, source) {
        ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(ProgressiveMediaSource.Factory(DefaultHttpDataSource.Factory()))
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
    var sourceIndex by remember(player) { mutableIntStateOf(0) }
    DisposableEffect(player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                sourceIndex++
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                player.pause()
                close()
            }
        }
        player.addListener(listener)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }

    val url = source.urls.getOrNull(sourceIndex)
    if (url == null) {
        ArticleVideoPreview(source, loader, true, Res.string.library_retry, failed = true) { sourceIndex = 0 }
    } else {
        LaunchedEffect(player, url) {
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.play()
        }
        AndroidView(
            factory = { viewContext ->
                LayoutInflater.from(viewContext).inflate(R.layout.article_video_player, null) as PlayerView
            },
            modifier = articleMediaModifier(source.width, source.height),
            onRelease = { it.player = null },
            update = { it.player = player },
        )
    }
}
