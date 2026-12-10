package com.grant.freestreaminghub.ui.player

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

// The TV app's video player: ExoPlayer behind the shared VideoPlayer interface.
// The Windows app (desktop/) has its own copy of this file that uses VLC.

/** A player for [now], already loading and set to play (from [NowPlaying.startMs]). */
@Composable
@OptIn(UnstableApi::class)
fun rememberVideoPlayer(now: NowPlaying): VideoPlayer {
    val context = LocalContext.current
    return remember {
        // Some streams' servers only answer requests that name the player's site (Referer).
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(com.grant.freestreaminghub.data.BROWSER_UA)
            .setAllowCrossProtocolRedirects(true)
            .apply { now.referer?.let { setDefaultRequestProperties(mapOf("Referer" to it)) } }
        val exo = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
            .build()
        ExoVideoPlayer(exo, now)
    }
}

/** Where the picture is drawn: ExoPlayer's own view, with its controls and caption layer off. */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(player: VideoPlayer, modifier: Modifier = Modifier) {
    val exo = (player as ExoVideoPlayer).exo
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = exo
                useController = false // The shared Compose controls instead.
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                keepScreenOn = true
                isFocusable = false
            }
        },
        // PlayerView's own caption layer stays hidden; the player screen draws captions.
        update = { view -> view.subtitleView?.visibility = android.view.View.GONE },
    )
}

private class ExoVideoPlayer(val exo: ExoPlayer, now: NowPlaying) : VideoPlayer {
    override var listener: VideoPlayer.Listener? = null

    private val events = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { listener?.onIsPlayingChanged(isPlaying) }
        override fun onPlayerError(error: PlaybackException) {
            listener?.onError(error.errorCodeName)
        }
        override fun onPlaybackStateChanged(state: Int) {
            listener?.onState(isBuffering = state == Player.STATE_BUFFERING, isEnded = state == Player.STATE_ENDED)
        }
    }

    init {
        val media = MediaItem.Builder()
            .setUri(now.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(now.title).build())
            .build()
        exo.addListener(events)
        exo.setMediaItem(media)
        if (now.startMs > 0) exo.seekTo(now.startMs)
        exo.prepare()
        exo.playWhenReady = true
    }

    override val currentPosition get() = exo.currentPosition
    override val duration get() = exo.duration.coerceAtLeast(0)
    override val isPlaying get() = exo.isPlaying
    override fun play() = exo.play()
    override fun pause() = exo.pause()
    override fun seekTo(positionMs: Long) = exo.seekTo(positionMs)
    override fun setSpeed(speed: Float) = exo.setPlaybackSpeed(speed)
    override fun release() {
        exo.removeListener(events)
        exo.release()
    }
}
